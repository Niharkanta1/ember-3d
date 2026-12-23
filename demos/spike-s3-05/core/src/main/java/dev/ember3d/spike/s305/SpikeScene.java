package dev.ember3d.spike.s305;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.animation.Animator;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.assets.MeshData;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/** Spike S3-05 (throwaway): hundreds of animated units, drawn and moved in two ways, one case after the other. */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");
    private static final String[] CLIPS = {"Walking_A", "Idle", "2H_Melee_Attack_Chop"};
    private static final float WARM = 3f;
    private static final int TIME_ELAPSED = 0x88BF;
    private static final int QUERIES = 8;

    private enum Way { NONE, BAKED, BAKED_SNAP, BAKED_WHOLE, ANIMATORS, ENGINE }

    private enum View {
        NEAR(17f, 42f), MIDDLE(36f, 52f), FAR(78f, 60f);

        final float distance;
        final float pitch;

        View(float distance, float pitch) {
            this.distance = distance;
            this.pitch = pitch;
        }
    }

    private record Case(String name, Way way, int units, View view, boolean shadows, boolean jam) {
    }

    private final List<Case> cases = new ArrayList<>();
    private final IntArray entities = new IntArray();
    private final FloatArray frames = new FloatArray();
    private final FloatArray cpu = new FloatArray();
    private final FloatArray gpu = new FloatArray();
    private final FloatArray steps = new FloatArray();
    private final FloatArray stepCpu = new FloatArray();
    private final FloatArray fields = new FloatArray();
    private final FloatArray writes = new FloatArray();
    private final IntBuffer queries = BufferUtils.newIntBuffer(QUERIES);
    private final IntBuffer answer = BufferUtils.newIntBuffer(1);
    private final ModelInstances[] levels = new ModelInstances[3];
    private final int[] written = new int[3];
    private final Vector3 at = new Vector3();
    private Bake bake;
    private Troops troops;
    private float[] x;
    private float[] z;
    private float[] yaw;
    private float owed;
    private Case now;
    private int index = -1;
    private float time;
    private boolean pending;
    private int wait;
    private long last;
    private long begun;
    private long began;
    private int asked;
    private int answered;
    private boolean asking;
    private boolean timer;
    private int calls;
    private int drawn;
    private int shot = -1;
    private Label caption;
    // the shadow map of the baked units, drawn by hand as the engine leaves instanced copies out of it
    private FrameBuffer shadow;
    private ShaderProgram depth;
    private final Mesh[] depthMesh = new Mesh[3];
    private final ByteBuffer[] depthRecords = new ByteBuffer[3];
    private final OrthographicCamera sun = new OrthographicCamera();

    @Override
    protected void enter(EngineContext context) {
        caption = new Label("", ui().skin());
        caption.setPosition(20f, 20f);
        ui().stage().addActor(caption);
        ui().stage().addActor(new Actor() {
            @Override
            public void draw(Batch batch, float alpha) {
                batch.flush();
                drawn();
            }
        });
        boolean desktop = Gdx.app.getType() == ApplicationType.Desktop;
        timer = desktop || Gdx.graphics.supportsExtension("GL_EXT_disjoint_timer_query");
        Gdx.gl30.glGenQueries(QUERIES, queries);
        report("GL " + Gdx.gl.glGetString(GL20.GL_RENDERER) + ", GPU times " + timer + ", level "
                + context.renderer().graphicsLevel() + ", scale " + context.renderer().renderScale());
        SceneAsset dummy = context.assets().get("model.dummy", SceneAsset.class);
        long t = System.nanoTime();
        bake = new Bake(dummy, CLIPS, Bake.RATE);
        float took = (System.nanoTime() - t) / 1e6f;
        bake.into(context.assets().get("texture.poses", Texture.class));
        report(String.format(Locale.ROOT, "BAKE %.0f ms, %d bones, %d rows, %.2f MB, triangles %d / %d / %d, GL error %d",
                took, bake.bones.size(), bake.height, bake.width * bake.height * 16 / 1e6, bake.levels[0].indexCount / 3,
                bake.levels[1].indexCount / 3, bake.levels[2].indexCount / 3, Gdx.gl.glGetError()));
        compare(dummy, bake, 30);
        compare(dummy, new Bake(dummy, CLIPS, 60f), 60);
        for (int i = 0; i < 3; i++) {
            context.assets().createModel("model.unit" + i, bake.levels[i]);
        }
        depthPass();
        ground(context);
        context.renderer().environment().show("env.field");

        String[] wayNames = {"empty", "baked", "baked snap", "baked whole", "animators", "engine"};
        for (int n : new int[] {200, 500}) {
            for (View v : View.values()) {
                for (Way w : Way.values()) {
                    for (boolean s : new boolean[] {false, true}) {
                        boolean variant = w == Way.BAKED_SNAP || w == Way.BAKED_WHOLE;
                        if (w == Way.NONE && n == 500 || variant && (v != View.MIDDLE || n == 500)) {
                            continue;
                        }
                        cases.add(new Case((wayNames[w.ordinal()] + " " + n + " " + v + (s ? " shadows" : ""))
                                .toLowerCase(Locale.ROOT), w, n, v, s, false));
                    }
                }
            }
        }
        cases.add(new Case("jam engine 200", Way.ENGINE, 200, View.NEAR, true, true));
        cases.add(new Case("jam engine 500", Way.ENGINE, 500, View.MIDDLE, true, true));
        cases.add(new Case("jam baked 200", Way.BAKED, 200, View.NEAR, true, true));
        cases.add(new Case("jam baked 500", Way.BAKED, 500, View.MIDDLE, true, true));
        if (!SpikeDemo.only.isEmpty()) {
            String only = "," + SpikeDemo.only + ",";
            cases.removeIf(c -> !only.contains("," + c.name + ",") && !c.name.contains(SpikeDemo.only));
        }
        if (SpikeDemo.only.equals("walk") || SpikeDemo.only.isEmpty() && desktop) {
            walk();
        }
        next();
    }

    private void report(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
    }

    /** How far the baked corners are from those the usual animation gives, at times between the rows too. */
    private void compare(SceneAsset dummy, Bake bake, int rate) {
        ModelInstance body = new ModelInstance(dummy.scene.model);
        Bake other = new Bake(dummy, new String[] {CLIPS[1]}, Bake.RATE);
        Vector3 a = new Vector3();
        Vector3 b = new Vector3();
        for (int c = 0; c < CLIPS.length; c++) {
            float worst = 0f;
            float length = body.getAnimation(CLIPS[c]).duration;
            for (int k = 0; k < 20; k++) {
                float time = length * (k + 0.37f) / 20f;
                other.pose(CLIPS[c], time);
                float row = time / length * bake.frames[c];
                for (int v = 0; v < bake.levels[0].vertexCount; v++) {
                    bake.corner(v, bake.first[c] + (int) row, row % 1f, a);
                    other.corner(v, 0, 0f, b);
                    worst = Math.max(worst, a.dst(b));
                }
            }
            report(String.format(Locale.ROOT, "POSE %s at %d a second: %.2f mm off at most", CLIPS[c], rate, worst * 1000f));
        }
    }

    private void ground(EngineContext context) {
        MeshMaker m = new MeshMaker();
        float[] green = {0.32f, 0.42f, 0.24f};
        float[] grey = {0.45f, 0.45f, 0.48f};
        for (int z = 0; z < 8; z++) {
            for (int x = 0; x < 8; x++) {
                m.box(x * 16 + 8, -0.2f, z * 16 + 8, 15.96f, 0.2f, 15.96f, 0f, green);
            }
        }
        m.box(64f, 0f, 31f, 2f, 2.5f, 62f, 0.1f, grey);
        m.box(64f, 0f, 97f, 2f, 2.5f, 62f, 0.1f, grey);
        context.assets().createModel("model.field", m.data());
        int e = world().create();
        world().add(e, new Transform());
        world().add(e, new Model("model.field")).material = "material.ground";
    }

    /** Whether everybody gets through the gap, from 20 starts, and what a step takes. */
    private void walk() {
        for (int n : new int[] {200, 500}) {
            int all = 0;
            int there = 0;
            float slowest = 0f;
            FloatArray took = new FloatArray();
            for (int seed = 0; seed < 20; seed++) {
                Troops t = new Troops(n, seed);
                int s = 0;
                for (; s < 180 * 60 && t.arrived < n; s++) {
                    long b = System.nanoTime();
                    t.step(1f / 60f);
                    took.add((System.nanoTime() - b) / 1e6f);
                }
                there += t.arrived;
                for (int i = 0; i < n && seed < 3; i++) {
                    if (!t.there[i]) {
                        report("  not there: " + i + " at " + t.x[i] + ", " + t.z[i] + ", " + t.vx[i] + ", " + t.vz[i]
                                + " after " + s);
                    }
                }
                all += t.arrived == n ? 1 : 0;
                slowest = Math.max(slowest, s / 60f);
            }
            report(String.format(Locale.ROOT, "WALK %d units: all there in %d of 20 (%.1f%% of the units), slowest %.0f s, step %.3f ms (99%%: %.3f,"
                    + " worst %.3f)", n, all, there * 5f / n, slowest, of(took, 0.5f), of(took, 0.99f), of(took, 1f)));
        }
    }

    // ---- The shadow map ----

    private void depthPass() {
        String version = Gdx.app.getType() == ApplicationType.Android
                ? "#version 300 es\nprecision highp float;\nprecision highp int;\nprecision highp sampler2D;\n"
                : "#version 330\n";
        String pose = context().assets().get("glsl.pose", String.class);
        String before = ShaderProgram.prependVertexCode;
        String beforeF = ShaderProgram.prependFragmentCode;
        ShaderProgram.prependVertexCode = "";
        ShaderProgram.prependFragmentCode = "";
        depth = new ShaderProgram(version + "in vec3 a_position;\nin vec4 a_color;\nin vec4 a_i_place;\n"
                + "in vec4 a_i_look;\nin vec4 a_i_root;\nuniform mat4 u_view;\nuniform sampler2D u_poses;\n"
                + "const float u_smoothly = 1.0;\n" + pose
                + "void main() {\n mat3x4 m = ember_pose(a_color, int(a_i_place.w), a_i_root.x);\n"
                + " vec3 l = vec4(a_position, 1.0) * m;\n float t = a_i_look.y * (6.2831853 / 256.0);\n"
                + " float c = cos(t); float s = sin(t);\n"
                + " l = vec3(c * l.x + s * l.z, l.y, -s * l.x + c * l.z);\n"
                + " gl_Position = u_view * vec4(l + vec3(a_i_place.x * 0.01, a_i_place.z * 0.001, a_i_place.y * 0.01),"
                + " 1.0);\n}\n",
                version + "out vec4 o;\nvoid main() { o = vec4(gl_FragCoord.z); }\n");
        ShaderProgram.prependVertexCode = before;
        ShaderProgram.prependFragmentCode = beforeF;
        if (!depth.isCompiled()) {
            throw new IllegalStateException(depth.getLog());
        }
        shadow = new FrameBuffer(Pixmap.Format.RGBA8888, 1024, 1024, true);
        for (int i = 0; i < 3; i++) {
            MeshData d = bake.levels[i];
            Mesh m = new Mesh(true, d.vertexCount, d.indexCount, VertexAttribute.Position(),
                    VertexAttribute.ColorUnpacked());
            float[] v = new float[d.vertexCount * 7];
            for (int k = 0; k < d.vertexCount; k++) {
                System.arraycopy(d.positions, k * 3, v, k * 7, 3);
                System.arraycopy(d.colours, k * 4, v, k * 7 + 3, 4);
            }
            m.setVertices(v);
            m.setIndices(d.indices, 0, d.indexCount);
            m.enableInstancedRendering(false, 512,
                    new VertexAttribute(VertexAttributes.Usage.Generic, 4, GL20.GL_SHORT, false, "a_i_place"),
                    new VertexAttribute(VertexAttributes.Usage.Tangent, 4, GL20.GL_UNSIGNED_BYTE, false, "a_i_look"),
                    new VertexAttribute(VertexAttributes.Usage.BiNormal, 4, GL20.GL_UNSIGNED_BYTE, true, "a_i_root"));
            depthMesh[i] = m;
            depthRecords[i] = ByteBuffer.allocateDirect(512 * 16).order(ByteOrder.nativeOrder());
        }
    }

    private void drawShadow() {
        float size = now.view.distance * 1.6f;
        sun.viewportWidth = size;
        sun.viewportHeight = size;
        sun.near = 1f;
        sun.far = 120f;
        sun.position.set(64f - 25f, 50f, 64f + 20f);
        sun.up.set(0f, 1f, 0f);
        sun.lookAt(64f, 0f, 64f);
        sun.update();
        shadow.begin();
        Gdx.gl.glClearColor(1f, 1f, 1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
        Gdx.gl.glEnable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDepthMask(true);
        depth.bind();
        context().assets().get("texture.poses", Texture.class).bind(0);
        depth.setUniformi("u_poses", 0);
        depth.setUniformMatrix("u_view", sun.combined);
        for (int i = 0; i < 3; i++) {
            if (written[i] == 0) {
                continue;
            }
            ByteBuffer from = levels[i].records(written[i]);
            ByteBuffer to = depthRecords[i];
            to.clear();
            for (int k = 0; k < written[i] * 2; k++) {
                to.putLong(k * 8, from.getLong(k * 8));
            }
            to.limit(written[i] * 16);
            depthMesh[i].setInstanceData(to.asFloatBuffer(), written[i] * 4);
            depthMesh[i].render(depth, GL20.GL_TRIANGLES);
        }
        shadow.end();
    }

    // ---- The cases ----

    private void next() {
        for (int i = 0; i < entities.size; i++) {
            world().destroy(entities.get(i));
        }
        entities.clear();
        Arrays.fill(levels, null);
        now = null;
        index++;
        if (index < cases.size()) {
            pending = true;
        } else {
            report("done");
            Gdx.app.exit();
        }
    }

    private void begin() {
        now = cases.get(index);
        System.gc();
        context().renderer().lighting().shadows = now.shadows;
        caption.setText(now.name);
        troops = new Troops(now.units, 1);
        troops.cells = SpikeDemo.burn > 0f ? (int) SpikeDemo.burn : 4000;
        for (int i = 0; i < 700; i++) {
            troops.step(1f / 60f);   // the two groups meet in the gap
        }
        x = new float[now.units];
        z = new float[now.units];
        yaw = new float[now.units];
        if (now.way == Way.ENGINE) {
            for (int i = 0; i < now.units; i++) {
                int e = world().create();
                world().add(e, new Transform());
                Model m = world().add(e, new Model("model.engine"));
                m.material = "material.team";
                m.instanced = true;
                if ((i & 1) == 0) {
                    m.tint.set(1f, 0.45f, 0.4f, 1f);
                } else {
                    m.tint.set(0.45f, 0.6f, 1f, 1f);
                }
                dev.ember3d.animation.BakedAnimator a = world().add(e, new dev.ember3d.animation.BakedAnimator(CLIPS[clip(i)]));
                a.speed = 0.9f + i % 7 * 0.03f;
                a.time = i * 0.37f;
                world().add(e, new dev.ember3d.render.DetailLevels("model.engine-middle", "model.engine-far"));
                entities.add(e);
            }
        } else if (now.way == Way.ANIMATORS) {
            for (int i = 0; i < now.units; i++) {
                int e = world().create();
                world().add(e, new Transform());
                world().add(e, new Model("model.dummy"));
                Animator a = world().add(e, new Animator());
                a.clip = CLIPS[clip(i)];
                a.speed = 0.9f + i % 7 * 0.03f;
                entities.add(e);
            }
        } else if (now.way != Way.NONE) {
            for (int i = 0; i < 3; i++) {
                int e = world().create();
                world().add(e, new Transform());
                levels[i] = world().add(e, new ModelInstances());
                levels[i].model = "model.unit" + i;
                levels[i].material = now.way == Way.BAKED_SNAP ? "material.unit-snap" : "material.unit";
                entities.add(e);
            }
        }
        time = 0f;
        frames.clear();
        cpu.clear();
        gpu.clear();
        steps.clear();
        stepCpu.clear();
        fields.clear();
        writes.clear();
        calls = 0;
        drawn = 0;
        began = 0;
    }

    /** Most walk, some stand, some fight. */
    private static int clip(int unit) {
        return unit % 10 < 6 ? 0 : unit % 10 < 8 ? 1 : 2;
    }

    @Override
    protected void update(float delta) {
        long t = System.nanoTime();
        float interval = (t - last) / 1e6f;
        last = t;
        if (pending) {
            if (++wait > 3) {
                wait = 0;
                pending = false;
                begin();
            }
            return;
        }
        if (now == null) {
            return;
        }
        time += delta;
        boolean measuring = time > WARM;
        if (measuring) {
            if (began == 0) {
                began = t;
            } else {
                frames.add(interval);
            }
            calls = Math.max(calls, context().renderer().renderCallsLastFrame());
        }
        if (time > WARM + SpikeDemo.seconds) {
            summary();
            next();
            return;
        }
        begun = SpikeDemo.cpuNanos.getAsLong();
        if (timer) {
            while (answered < asked) {
                Gdx.gl30.glGetQueryObjectuiv(queries.get(answered % QUERIES), 0x8867, answer);
                if (answer.get(0) == 0) {
                    break;
                }
                Gdx.gl30.glGetQueryObjectuiv(queries.get(answered % QUERIES), 0x8866, answer);
                answered++;
                if (measuring) {
                    gpu.add((answer.get(0) & 0xffffffffL) / 1e6f);
                }
            }
            if (asked - answered < QUERIES) {
                Gdx.gl30.glBeginQuery(TIME_ELAPSED, queries.get(asked % QUERIES));
                asking = true;
            }
        }
        PerspectiveCamera c = context().renderer().camera();
        float round = 20f + (time - WARM) * 60f / SpikeDemo.seconds;
        double p = Math.toRadians(now.view.pitch);
        float flat = (float) (Math.cos(p) * now.view.distance);
        c.fieldOfView = 45f;
        c.near = 1f;
        c.far = 200f;
        c.position.set(64f + flat * (float) Math.sin(Math.toRadians(round)), (float) Math.sin(p) * now.view.distance,
                64f + flat * (float) Math.cos(Math.toRadians(round)));
        c.up.set(Vector3.Y);
        c.lookAt(64f, 0f, 64f);
        c.update();

        for (owed = Math.min(owed + delta, 0.05f); owed >= 1f / 60f - 0.0005f; owed -= 1f / 60f) {
            long wall = System.nanoTime();
            long own = SpikeDemo.cpuNanos.getAsLong();
            troops.step(1f / 60f);
            if (measuring) {
                stepCpu.add((SpikeDemo.cpuNanos.getAsLong() - own) / 1e6f);
                steps.add((System.nanoTime() - wall) / 1e6f);
                fields.add(troops.fieldNanos / 1e6f);
            }
        }
        if (troops.arrived > troops.count * 0.6f) {
            troops.back();
        }
        long w = System.nanoTime();
        spread();
        if (now.way == Way.ANIMATORS || now.way == Way.ENGINE) {
            for (int i = 0; i < now.units; i++) {
                Transform place = world().get(entities.get(i), Transform.class);
                place.position.set(x[i], 0f, z[i]);
                place.rotation.set(Vector3.Y, yaw[i]);
            }
            drawn = Math.max(drawn, now.units - context().renderer().culledLastFrame());
        } else if (now.way != Way.NONE) {
            write(c);
            if (now.shadows) {
                drawShadow();
            }
        }
        if (measuring) {
            writes.add((System.nanoTime() - w) / 1e6f);
        }
    }

    /** Units on a loose grid 4.8 m apart that walk in small rings, or where the troops are. */
    private void spread() {
        if (now.jam) {
            System.arraycopy(troops.x, 0, x, 0, now.units);
            System.arraycopy(troops.z, 0, z, 0, now.units);
            System.arraycopy(troops.yaw, 0, yaw, 0, now.units);
            return;
        }
        int across = (int) Math.ceil(Math.sqrt(now.units));
        for (int i = 0; i < now.units; i++) {
            float turn = time * 50f + i * 77f;
            x[i] = 64f + (i % across - across / 2f + 0.5f) * 4.8f + MathUtils.cosDeg(turn);
            z[i] = 64f + (i / across - across / 2f + 0.5f) * 4.8f + MathUtils.sinDeg(turn);
            yaw[i] = -turn;
        }
    }

    /** The copies of those in view, each in the level that its distance asks for. */
    private void write(PerspectiveCamera c) {
        Arrays.fill(written, 0);
        for (int l = 0; l < 3; l++) {
            levels[l].records(now.units);
        }
        for (int i = 0; i < now.units; i++) {
            at.set(x[i], 1f, z[i]);
            if (!c.frustum.sphereInFrustum(at, now.shadows ? 2.5f : 1.3f)) {
                continue;
            }
            float far = at.dst(c.position);
            int l = now.way == Way.BAKED_WHOLE || far < 22f ? 0 : far < 60f ? 1 : 2;
            int k = clip(i);
            float row = (time * Bake.RATE * (0.9f + i % 7 * 0.03f) + i * 7.3f) % bake.frames[k];
            ByteBuffer to = levels[l].records(now.units);
            int n = written[l]++;
            InstanceRecord.put(to, n, at.x, 0f, at.z, 1f, yaw[i], i & 1, 0f);
            to.putShort(n * 16 + 6, (short) (bake.first[k] + (int) row));
            to.put(n * 16 + 12, (byte) Math.round(row % 1f * 255f));
        }
        for (int l = 0; l < 3; l++) {
            levels[l].records(written[l]);
            levels[l].visible = written[l] > 0;
            levels[l].changed();
        }
        drawn = Math.max(drawn, written[0] + written[1] + written[2]);
    }

    /** After everything was drawn. */
    private void drawn() {
        if (asking) {
            Gdx.gl30.glEndQuery(TIME_ELAPSED);
            asking = false;
            asked++;
        }
        if (now == null || pending) {
            return;
        }
        if (time > WARM && begun != 0) {
            cpu.add((SpikeDemo.cpuNanos.getAsLong() - begun) / 1e6f);
        }
        begun = 0;
        if (!SpikeDemo.shots.isEmpty() && shot != index && time > 1f) {
            shot = index;
            Pixmap p = Pixmap.createFromFrameBuffer(0, 0, Gdx.graphics.getBackBufferWidth(),
                    Gdx.graphics.getBackBufferHeight());
            PixmapIO.writePNG(Gdx.files.absolute(SpikeDemo.shots + "/" + now.name.replace(' ', '-') + ".png"), p, 6,
                    true);
            p.dispose();
        }
    }

    private void summary() {
        int late = 0;
        for (int i = 0; i < frames.size; i++) {
            late += frames.get(i) > 20f ? 1 : 0;
        }
        String name = now.name.replace(' ', '-');
        report("window " + name + " " + began + " " + System.nanoTime());
        report(String.format(Locale.ROOT, "%s: median %.2f ms, over 20 ms %.2f%%, cpu %.2f / %.2f, gpu %.2f / %.2f,"
                + " calls %d, drawn %d, step %.2f / %.2f / %.2f, its cpu %.2f / %.2f / %.2f,"
                + " its fields %.2f / %.2f / %.2f, turned %d, writing %.2f", name, of(frames, 0.5f),
                late * 100f / Math.max(1, frames.size), of(cpu, 0.5f), of(cpu, 0.95f), of(gpu, 0.5f), of(gpu, 0.95f),
                calls, drawn, of(steps, 0.5f), of(steps, 0.99f), of(steps, 1f), of(stepCpu, 0.5f), of(stepCpu, 0.99f),
                of(stepCpu, 1f), of(fields, 0.5f), of(fields, 0.99f), of(fields, 1f), troops.turns, of(writes, 0.5f)));
    }

    private static float of(FloatArray values, float share) {
        if (values.size == 0) {
            return -1f;
        }
        float[] v = values.toArray();
        Arrays.sort(v);
        return v[Math.min(v.length - 1, (int) (v.length * share))];
    }
}
