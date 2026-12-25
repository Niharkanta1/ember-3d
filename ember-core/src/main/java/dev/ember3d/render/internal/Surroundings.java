package dev.ember3d.render.internal;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.GL30;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.utils.DefaultTextureBinder;
import com.badlogic.gdx.graphics.g3d.utils.RenderContext;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.GLFrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.BufferUtils;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IdentityMap;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.internal.HdrFile;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.ReflectionProbe;
import dev.ember3d.render.SkyLight;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.List;
import net.mgsx.gltf.scene3d.shaders.PBRCommon;

/**
 * The light and the reflections of what is around things (F3-154): a cube of the sky, made again a side a frame when
 * the sky changes, and one for each {@link ReflectionProbe}, taken once by the world pass or read from a file. Which
 * model uses which is worked out without OpenGL.
 */
final class Surroundings implements Disposable {

    /** Points along a side of a cube, and of a picture's part in a file. */
    static final int SIZE = 256;
    /** Levels 0 to 5 for roughness 0 to 1, the sixth of 4 x 4 points for the light on matt surfaces. */
    static final int LEVELS = 7;
    /** The same for LOW_POLY (F3-167), whose last level has 4 x 4 points too. */
    static final int SMALL_SIZE = 64;
    static final int SMALL_LEVELS = 5;
    /** The world is drawn this much finer than the cube. */
    private static final int FINER = 2;
    /** A change of the sky from one frame to the next that is no slow one: made again at once. */
    private static final float JUMP = 0.05f;
    private static final float CHANGE = 1e-4f;
    private static final int COPY = 0;
    private static final int BLUR = 1;
    private static final int GATHER = 2;
    private static final int DONE = -1;

    private static final Log LOG = Log.get("render");

    private static final Vector3[] DIRECTION = {new Vector3(1f, 0f, 0f), new Vector3(-1f, 0f, 0f),
        new Vector3(0f, 1f, 0f), new Vector3(0f, -1f, 0f), new Vector3(0f, 0f, 1f), new Vector3(0f, 0f, -1f)};
    private static final Vector3[] UP = {new Vector3(0f, -1f, 0f), new Vector3(0f, -1f, 0f), new Vector3(0f, 0f, 1f),
        new Vector3(0f, 0f, -1f), new Vector3(0f, -1f, 0f), new Vector3(0f, -1f, 0f)};

    final SkyLight light;
    private final GlslAssembler.Sources sources;
    private final boolean on;
    private final boolean small;
    private final int size;
    private final int levels;

    // The probes of this frame, the smallest first.
    private final Array<ProbeState> probes = new Array<>(true, 8);
    private final IdentityMap<ReflectionProbe, ProbeState> states = new IdentityMap<>();
    private World familyOf;
    private Family family;
    private int frame;
    private final Matrix4 matrix = new Matrix4();

    // The sky.
    private SurroundingCube sky;
    private SurroundingCube next;
    private final EnvironmentStage.Look making = new EnvironmentStage.Look();
    private final EnvironmentStage.Look before = new EnvironmentStage.Look();
    private int step = DONE;
    private boolean skyMade;
    private float skyLit;
    private boolean unlit;

    // OpenGL.
    private SurroundingCube raw;
    private SurroundingCube black;
    private FrameBuffer picture;
    private int buffer;
    private Mesh triangle;
    private final ShaderProgram[] skies = new ShaderProgram[EnvironmentStage.MAX_PICTURES + 1];
    private final SkyUniforms[] skyUniforms = new SkyUniforms[skies.length];
    private final ShaderProgram[] filters = new ShaderProgram[3];
    private RenderContext context;
    private boolean broken;
    private final IntBuffer kept = BufferUtils.newIntBuffer(16);
    private int keptBuffer;
    private final int[] keptView = new int[4];
    private final Vector3 right = new Vector3();

    /** @param on false where the ambient colours are all there is: then nothing is ever made */
    Surroundings(boolean on, GlslAssembler.Sources sources) {
        this(on, false, sources, new SkyLight());
    }

    /** @param small for LOW_POLY (F3-167): a small cube of the sky and no probes */
    Surroundings(boolean on, boolean small, GlslAssembler.Sources sources, SkyLight light) {
        this.on = on;
        this.small = small;
        this.size = small ? SMALL_SIZE : SIZE;
        this.levels = small ? SMALL_LEVELS : LEVELS;
        this.sources = sources;
        this.light = light;
    }

    boolean on() {
        return on;
    }

    // ---- which model has which ----

    /** Finds this frame's probes and where they are. */
    void gather(World world) {
        probes.clear();
        frame++;
        if (!on || small) {
            return;
        }
        if (world != familyOf) {
            familyOf = world;
            family = world.family(Transform.class, ReflectionProbe.class);
        }
        IntArray entities = family.entities();
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            ReflectionProbe probe = world.get(entity, ReflectionProbe.class);
            ProbeState state = states.get(probe);
            if (state == null) {
                state = new ProbeState(probe, freeNumber());
                states.put(probe, state);
            }
            state.seen = frame;
            world.transforms().getWorldMatrix(entity, matrix);
            state.place(matrix);
            if (state.usable) {
                int at = probes.size;
                while (at > 0 && probes.get(at - 1).volume() > state.volume()) {
                    at--;
                }
                probes.insert(at, state);
            }
        }
        if (states.size > entities.size) {
            for (IdentityMap.Entries<ReflectionProbe, ProbeState> all = states.iterator(); all.hasNext();) {
                ProbeState state = all.next().value;
                if (state.seen != frame) {
                    if (state.cube != null) {
                        state.cube.dispose();
                    }
                    all.remove();
                }
            }
        }
    }

    /** The lowest that no probe has: what is kept for a number is used again by a later probe. */
    private int freeNumber() {
        for (int n = 0;; n++) {
            boolean free = true;
            for (ProbeState state : states.values()) {
                free &= state.number != n;
            }
            if (free) {
                return n;
            }
        }
    }

    /** The state of a probe that {@link #gather} found; null when it has no size. */
    ProbeState of(ReflectionProbe probe) {
        ProbeState state = states.get(probe);
        return state == null || !state.usable ? null : state;
    }

    /**
     * Which probes something at a place has its surroundings from: the smallest boxes first, and the sky for what no
     * box takes. Of more than two the strongest two are left.
     */
    void choose(float x, float y, float z, ProbeChoice out) {
        out.a = null;
        out.b = null;
        out.share = 0f;
        if (probes.size == 0) {
            return;
        }
        float left = 1f;
        float first = 0f;
        float second = 0f;
        for (int i = 0; i <= probes.size && left > 0f; i++) {
            boolean last = i == probes.size;
            ProbeState state = last ? null : probes.get(i);
            float weight = last ? left : Math.min(left, state.weight(x, y, z));
            left -= weight;
            if (weight <= 0f) {
                continue;
            }
            if (weight > first) {
                out.b = out.a;
                second = first;
                out.a = state;
                first = weight;
            } else if (weight > second) {
                out.b = state;
                second = weight;
            }
        }
        out.share = second / (first + second);
    }

    int probeCount() {
        return probes.size;
    }

    /** The one with the largest share, for models that are drawn together; null for the sky. */
    ProbeState main(float x, float y, float z) {
        if (probes.size == 0) {
            return null;
        }
        choose(x, y, z, scratch);
        return scratch.a;
    }

    private final ProbeChoice scratch = new ProbeChoice();

    // ---- what the shaders get ----

    /** Where a program has the uniforms of {@code ember/surroundings.glsl}. */
    static final class Places {
        final int[] cube = new int[2];
        final int[] share = new int[2];
        final int[] box = new int[2];
        final int[] middle = new int[2];

        Places(ShaderProgram program) {
            for (int i = 0; i < 2; i++) {
                String which = i == 0 ? "A" : "B";
                cube[i] = program.fetchUniformLocation("u_emberCube" + which, false);
                share[i] = program.fetchUniformLocation("u_emberShare" + which, false);
                box[i] = program.fetchUniformLocation("u_emberBox" + which, false);
                middle[i] = program.fetchUniformLocation("u_emberMiddle" + which, false);
            }
        }

        boolean used() {
            return cube[0] >= 0;
        }
    }

    /** For a view that shows the materials' own colours (F3-123): white from all sides, which the ambient light is. */
    void setUnlit(boolean unlit) {
        this.unlit = unlit;
    }

    void set(ShaderProgram program, Places places, ProbeChoice choice, RenderContext context) {
        for (int i = 0; i < 2; i++) {
            ProbeState state = choice == null ? null : i == 0 ? choice.a : choice.b;
            float weight = choice == null ? 1f - i : i == 0 ? 1f - choice.share : choice.share;
            boolean box = state != null && !unlit && !broken;
            float flat = unlit || broken ? 1f : box ? 0f : 1f - skyLit;
            float bright = unlit || broken ? 0f : box ? Math.max(0f, state.probe.intensity)
                    : skyMade ? skyLit * Math.max(0f, light.intensity) : 0f;
            SurroundingCube cube = box ? state.cube : skyMade ? sky : null;
            program.setUniformi(places.cube[i], context.textureBinder.bind(cube == null ? black : cube));
            program.setUniformf(places.share[i], weight, bright, bright * Math.max(0f, light.reflections), flat);
            if (places.middle[i] >= 0) {
                if (box) {
                    program.setUniformf(places.middle[i], state.middle.x, state.middle.y, state.middle.z, 1f);
                } else {
                    program.setUniformf(places.middle[i], 0f, 0f, 0f, 0f);
                }
            }
            if (places.box[i] >= 0 && box) {
                program.setUniformMatrix(places.box[i], state.toBox);
            }
        }
    }

    // ---- making the cubes ----

    /**
     * Follows the sky: at once the first time and after a jump, else a side a frame.
     *
     * @param now whatever there is to do is done in this frame
     */
    void sky(EnvironmentStage.Look look, boolean now) {
        if (!on || broken) {
            return;
        }
        if (black == null) {   // what the shaders read where there is no cube
            begin();
            end();
        }
        skyLit = look.sky ? look.v[EnvironmentStage.SKY_LIGHT] : 0f;
        if (!look.sky) {
            return;
        }
        boolean jump = !skyMade || differs(look, before, JUMP);
        before.set(look);
        if (step == DONE && (!skyMade || differs(look, making, CHANGE)) || jump) {
            making.set(look);
            step = 0;
        }
        if (step == DONE) {
            return;
        }
        begin();
        do {
            step();
        } while (step != DONE && (jump || now));
        end();
        skyLit = broken ? 0f : skyLit;
    }

    private void step() {
        if (step < 6) {
            skySide(step);
        } else {
            if (step == 6) {
                smaller();
            }
            if (next == null) {
                next = new SurroundingCube(size, levels, small);
            }
            blurSide(next, step - 6);
        }
        step++;
        if (step == 12) {
            SurroundingCube old = sky;
            sky = next;
            next = old;
            skyMade = true;
            step = DONE;
        }
    }

    /** Whether the sky or the sun's glow is another one. */
    static boolean differs(EnvironmentStage.Look a, EnvironmentStage.Look b, float by) {
        for (int i = EnvironmentStage.SKY_TOP; i < EnvironmentStage.SUN_COLOR; i++) {
            if (Math.abs(a.v[i] - b.v[i]) > by) {
                return true;
            }
        }
        float glow = Math.max(a.v[EnvironmentStage.SUN_GLOW], b.v[EnvironmentStage.SUN_GLOW]);
        if (Math.abs(a.v[EnvironmentStage.SUN_GLOW] - b.v[EnvironmentStage.SUN_GLOW]) > by) {
            return true;
        }
        for (int i = 0; i < 3 && glow > 0f; i++) {
            if (Math.abs(a.v[EnvironmentStage.SUN_COLOR + i] - b.v[EnvironmentStage.SUN_COLOR + i]) > by
                    || Math.abs(a.v[EnvironmentStage.SUN_DIRECTION + i] - b.v[EnvironmentStage.SUN_DIRECTION + i])
                    > by) {
                return true;
            }
        }
        if (a.pictureCount != b.pictureCount) {
            return true;
        }
        for (int i = 0; i < a.pictureCount; i++) {
            if (a.pictures[i] != b.pictures[i] || Math.abs(a.weights[i] - b.weights[i]) > by
                    || a.pictures[i].version != b.versions[i]) {
                return true;
            }
        }
        return false;
    }

    /** The probes of this frame whose picture has to be taken now; those with a file are read here. */
    void pending(Assets assets, Array<ProbeState> out) {
        out.clear();
        if (!on || broken) {
            return;
        }
        int refresh = RenderAccess.hooks().refreshes(light);
        for (int i = 0; i < probes.size; i++) {
            ProbeState state = probes.get(i);
            String id = state.probe.picture;
            if (id != null && !id.isBlank()) {
                if (id.equals(state.from) && state.generation == assets.generation() && state.refresh >= 0) {
                    continue;
                }
                boolean known = id.equals(state.from) && state.cube != null && !assets.contains(id);
                if (known || read(state, id, assets)) {
                    state.from = id;
                    state.generation = assets.generation();
                    state.refresh = refresh;
                    continue;
                }
                state.from = id;   // said once; taken here instead
                state.generation = assets.generation();
                state.refresh = refresh;
                out.add(state);
                continue;
            }
            if (state.cube == null || state.from != null || state.refresh != refresh) {
                state.from = null;
                state.refresh = refresh;
                out.add(state);
            }
        }
    }

    private boolean read(ProbeState state, String id, Assets assets) {
        String wrong;
        if (!assets.contains(id)) {
            wrong = "is not in the manifest";
        } else if (!"binary".equals(assets.type(id))) {
            wrong = "is no picture of a probe but a " + assets.type(id);
        } else if (!assets.isLoaded(id)) {
            wrong = "is not loaded";
        } else {
            try {
                HdrFile file = HdrFile.read(assets.get(id, byte[].class));
                if (file.height != 6 * file.width || file.width % SIZE != 0) {
                    wrong = "is " + file.width + " x " + file.height + " and must be " + SIZE + " x " + 6 * SIZE;
                } else {
                    begin();
                    try {
                        upload(file);
                        finish(state);
                    } finally {
                        end();
                    }
                    return true;
                }
            } catch (HdrFile.Damaged e) {
                wrong = "cannot be used: " + e.getMessage();
            }
        }
        LOG.error("ReflectionProbe: its picture '" + id + "' " + wrong + "; one is taken in its place");
        return false;
    }

    private void upload(HdrFile file) {
        FloatBuffer light = BufferUtils.newFloatBuffer(file.width * file.height * 3);
        for (int y = 0; y < file.height; y++) {
            for (int x = 0; x < file.width; x++) {
                light.put(file.value(x, y, 0)).put(file.value(x, y, 1)).put(file.value(x, y, 2));
            }
        }
        light.flip();
        int texture = Gdx.gl.glGenTexture();
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, texture);
        Gdx.gl.glPixelStorei(GL20.GL_UNPACK_ALIGNMENT, 4);
        Gdx.gl.glTexImage2D(GL20.GL_TEXTURE_2D, 0, GL30.GL_RGB16F, file.width, file.height, 0, GL20.GL_RGB,
                GL20.GL_FLOAT, light);
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MIN_FILTER, GL20.GL_NEAREST);
        Gdx.gl.glTexParameteri(GL20.GL_TEXTURE_2D, GL20.GL_TEXTURE_MAG_FILTER, GL20.GL_NEAREST);
        for (int side = 0; side < 6; side++) {
            Gdx.gl.glBindTexture(GL20.GL_TEXTURE_2D, texture);
            copy(side, side * file.width, file.width, 1f);
        }
        Gdx.gl.glDeleteTexture(texture);
    }

    /** Points a camera at a side of a probe's cube. */
    static void aim(PerspectiveCamera camera, Vector3 middle, int side) {
        camera.position.set(middle);
        camera.direction.set(DIRECTION[side]);
        camera.up.set(UP[side]);
        camera.fieldOfView = 90f;
        camera.viewportWidth = SIZE * FINER;
        camera.viewportHeight = SIZE * FINER;
        camera.update();
    }

    /** Binds and clears the picture that the world is drawn into for one side. */
    void beginPicture(com.badlogic.gdx.graphics.Color clear) {
        begin();
        if (picture == null) {
            GLFrameBuffer.FrameBufferBuilder b = new GLFrameBuffer.FrameBufferBuilder(SIZE * FINER, SIZE * FINER);
            b.addColorTextureAttachment(GL30.GL_RGBA16F, GL20.GL_RGBA, GL20.GL_FLOAT);
            b.addDepthRenderBuffer(GL30.GL_DEPTH_COMPONENT24);
            picture = b.build();
        }
        picture.bind();
        Gdx.gl.glViewport(0, 0, SIZE * FINER, SIZE * FINER);
        Gdx.gl.glDepthMask(true);
        Gdx.gl.glClearColor(clear.r, clear.g, clear.b, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT | GL20.GL_DEPTH_BUFFER_BIT);
    }

    /** Takes over the picture of one side. */
    void endPicture(int side) {
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        picture.getColorBufferTexture().bind();
        copy(side, 0, SIZE * FINER, 2.2f);
        end();
    }

    /** All six sides are there: makes the probe's cube of them. */
    void finish(ProbeState state) {
        begin();
        smaller();
        if (state.cube == null) {
            state.cube = new SurroundingCube(SIZE, LEVELS, true);
        }
        for (int side = 0; side < 6; side++) {
            blurSide(state.cube, side);
        }
        end();
    }

    /** The picture that was taken last as a file; right after {@link #finish}. */
    byte[] file() {
        begin();
        float[] light = new float[SIZE * SIZE * 6 * 3];
        FloatBuffer pixels = BufferUtils.newFloatBuffer(SIZE * SIZE * 4);
        for (int side = 0; side < 6; side++) {
            attach(raw, side, 0);
            pixels.clear();
            Gdx.gl.glPixelStorei(GL20.GL_PACK_ALIGNMENT, 4);
            Gdx.gl.glReadPixels(0, 0, SIZE, SIZE, GL20.GL_RGBA, GL20.GL_FLOAT, pixels);
            for (int i = 0; i < SIZE * SIZE; i++) {
                int to = (side * SIZE * SIZE + i) * 3;
                light[to] = pixels.get(i * 4);
                light[to + 1] = pixels.get(i * 4 + 1);
                light[to + 2] = pixels.get(i * 4 + 2);
            }
        }
        end();
        return HdrFile.write(SIZE, SIZE * 6, light);
    }

    private void skySide(int side) {
        int pictures = SkyUniforms.loaded(making);
        ShaderProgram program = skies[pictures];
        if (program == null) {
            program = program(SkyDraw.prefix(pictures), "ember/surroundings_sky.frag");
            skies[pictures] = program;
            skyUniforms[pictures] = new SkyUniforms(program);
        }
        attach(raw, side, 0);
        program.bind();
        turn(program, side);
        program.setUniformf(program.fetchUniformLocation("u_emberPoint", false), 1f / size);
        context.begin();
        skyUniforms[pictures].set(program, making, context);
        draw(program);
        context.end();
    }

    /** One side of the raw cube from the texture that is bound to unit 0. */
    private void copy(int side, int from, int size, float gamma) {
        ShaderProgram program = filter(COPY);
        attach(raw, side, 0);
        program.bind();
        program.setUniformi("u_emberPicture", 0);
        program.setUniformf("u_emberPart", from, SIZE, size);
        program.setUniformf("u_emberGamma", gamma);
        turn(program, side);
        draw(program);
    }

    private void smaller() {
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        raw.bind();
        Gdx.gl.glGenerateMipmap(GL20.GL_TEXTURE_CUBE_MAP);
    }

    private void blurSide(SurroundingCube to, int side) {
        Gdx.gl.glActiveTexture(GL20.GL_TEXTURE0);
        for (int level = 0; level < levels; level++) {
            boolean soft = level == levels - 1;
            ShaderProgram program = filter(soft ? GATHER : BLUR);
            attach(to, side, level);
            raw.bind();
            program.bind();
            program.setUniformi("u_emberSource", 0);
            if (soft) {
                program.setUniformf("u_emberLevel", Integer.numberOfTrailingZeros(size / 16));
            } else {
                program.setUniformf("u_emberRoughness", level / (levels - 2f));
                program.setUniformf("u_emberSize", size);
                program.setUniformi("u_emberSamples", Math.min(256, 32 << level));   // the small levels cost next to nothing
            }
            turn(program, side);
            draw(program);
        }
    }

    private void turn(ShaderProgram program, int side) {
        Vector3 d = DIRECTION[side];
        Vector3 up = UP[side];
        right.set(d).crs(up);
        program.setUniformf(program.fetchUniformLocation("u_emberSkyRight", false), right);
        program.setUniformf(program.fetchUniformLocation("u_emberSkyUp", false), up);
        program.setUniformf(program.fetchUniformLocation("u_emberSkyForward", false), d);
    }

    private void draw(ShaderProgram program) {
        Gdx.gl.glDisable(GL20.GL_DEPTH_TEST);
        Gdx.gl.glDisable(GL20.GL_BLEND);
        Gdx.gl.glDisable(GL20.GL_CULL_FACE);
        triangle.render(program, GL20.GL_TRIANGLES);
    }

    private void attach(SurroundingCube cube, int side, int level) {
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, buffer);
        Gdx.gl.glFramebufferTexture2D(GL20.GL_FRAMEBUFFER, GL20.GL_COLOR_ATTACHMENT0,
                GL20.GL_TEXTURE_CUBE_MAP_POSITIVE_X + side, cube.getTextureObjectHandle(), level);
        Gdx.gl.glViewport(0, 0, cube.size >> level, cube.size >> level);
    }

    private ShaderProgram filter(int kind) {
        if (filters[kind] == null) {
            filters[kind] = program(Glsl.versionPrefix() + "#define EMBER_FILTER " + kind + "\n",
                    "ember/surroundings_filter.frag");
        }
        return filters[kind];
    }

    private ShaderProgram program(String prefix, String fragment) {
        ShaderProgram p = new ShaderProgram(prefix + SkyDraw.source(true, sources),
                prefix + GlslAssembler.assemble(GlslAssembler.header(false, List.of()), fragment, sources).text);
        if (!p.isCompiled()) {
            broken = true;
            LOG.error("The surroundings' shader " + fragment + " does not compile; there is no light from the sky and "
                    + "no reflections:\n" + p.getLog());
        }
        return p;
    }

    private int depth;

    /** Remembers what is bound; makes what is always needed. */
    private void begin() {
        if (depth++ > 0) {
            return;
        }
        kept.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_FRAMEBUFFER_BINDING, kept);
        keptBuffer = kept.get(0);
        kept.clear();
        Gdx.gl.glGetIntegerv(GL20.GL_VIEWPORT, kept);
        for (int i = 0; i < 4; i++) {
            keptView[i] = kept.get(i);
        }
        PBRCommon.enableSeamlessCubemaps();
        if (buffer != 0) {
            return;
        }
        buffer = Gdx.gl.glGenFramebuffer();
        triangle = new Mesh(true, 3, 0, new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"));
        triangle.setVertices(new float[] {-1f, -1f, 3f, -1f, -1f, 3f});
        context = new RenderContext(new DefaultTextureBinder(DefaultTextureBinder.LRU, 1));
        raw = new SurroundingCube(size, Integer.numberOfTrailingZeros(size) + 1, small);
        black = new SurroundingCube(1, 1, true);
        Gdx.gl.glClearColor(0f, 0f, 0f, 1f);
        for (int side = 0; side < 6; side++) {
            attach(black, side, 0);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        }
    }

    private void end() {
        if (--depth > 0) {
            return;
        }
        Gdx.gl.glBindFramebuffer(GL20.GL_FRAMEBUFFER, keptBuffer);
        Gdx.gl.glViewport(keptView[0], keptView[1], keptView[2], keptView[3]);
        Gdx.gl.glDepthMask(true);
    }

    @Override
    public void dispose() {
        for (ProbeState state : states.values()) {
            if (state.cube != null) {
                state.cube.dispose();
            }
        }
        states.clear();
        probes.clear();
        familyOf = null;
        family = null;
        if (buffer == 0) {
            return;
        }
        Gdx.gl.glDeleteFramebuffer(buffer);
        buffer = 0;
        triangle.dispose();
        raw.dispose();
        black.dispose();
        for (SurroundingCube cube : new SurroundingCube[] {sky, next}) {
            if (cube != null) {
                cube.dispose();
            }
        }
        sky = null;
        next = null;
        skyMade = false;
        step = DONE;
        if (picture != null) {
            picture.dispose();
            picture = null;
        }
        for (int i = 0; i < skies.length; i++) {
            if (skies[i] != null) {
                skies[i].dispose();
                skies[i] = null;
            }
        }
        for (int i = 0; i < filters.length; i++) {
            if (filters[i] != null) {
                filters[i].dispose();
                filters[i] = null;
            }
        }
    }
}
