package dev.ember3d.spike.s310;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.character.CharacterControllerSystem;
import dev.ember3d.kit.physics.PhysicsCharacters;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.PhysicsSystem;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import jolt.JoltNew;
import jolt.math.ArrayFloat;
import jolt.math.Vec3;
import jolt.physics.collision.shape.HeightFieldShapeSettings;
import jolt.physics.collision.shape.ShapeResult;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/**
 * Spike S3-10 (throwaway): a capsule runs along the path through 20 generated areas; four slots of areas are made
 * ahead and dropped behind, one stage a frame. Then the numbers.
 */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");
    private static final int SEED = 310;
    private static final int AREAS = 20;
    private static final int RUN = 10;
    private static final float TRIAL = 2f;
    private static final float SETTLE = 3f;

    private final StringBuilder results = new StringBuilder();
    private final Area[] slots = new Area[4];
    private final Map<String, FloatArray> stages = new LinkedHashMap<>();
    private final FloatArray frames = new FloatArray();
    private final FloatArray buildFrames = new FloatArray();
    private final FloatArray asleep = new FloatArray();
    private final FloatArray moved = new FloatArray();
    private final FloatArray windows = new FloatArray();
    private final int[] slopes = new int[4];
    private final float[] movedKind = new float[3];
    private GroundHeights heights;
    private Physics physics;
    private Label caption;
    private int player;
    private long last;
    private float window;
    private float windowStart;
    private boolean done;
    private int frame;
    private final FloatArray trials = new FloatArray();
    private final int[] walked = new int[4];
    private final int[] tried = new int[4];
    private int trial = -1;
    private float trialTime;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().lighting().ambientIntensity = 0.5f;
        int sun = world().create();
        Transform t = new Transform();
        t.position.set(8f, 20f, 6f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, t);
        world().add(sun, new DirectionalLight()).intensity = 3f;
        caption = new Label("", ui().skin());
        caption.setAlignment(Align.left);
        caption.setWrap(true);
        caption.setFontScale(0.6f);
        Table panel = new Table(ui().skin());
        panel.setBackground("panel");
        panel.add(caption).growX().pad(ui().dp(4f));
        Table root = new Table();
        root.setFillParent(true);
        root.bottom().add(panel).growX().pad(ui().dp(4f));
        root.setTouchable(Touchable.disabled);
        ui().stage().addActor(root);

        heights = new GroundHeights(SEED);
        physics = new Physics(world(), context.assets(), context.events());
        world().addSystem(new CharacterControllerSystem(world(), context.events(), new PhysicsCharacters(physics)));
        world().addSystem(new PhysicsSystem(world(), physics));
        for (int s = 0; s < slots.length; s++) {
            Mesh mesh = context.assets().get("model.area-" + s, SceneAsset.class).scene.model.meshes.first();
            slots[s] = new Area(world(), s, mesh, heights);
        }
        same();
        long t0 = System.nanoTime();
        for (int a = 0; a < 3; a++) {
            slots[a].start(world(), a);
            while (slots[a].building()) {
                slots[a].next(world(), physics::makeBodies);
            }
        }
        report(String.format("Start: 3 areas with 300 props made in %.0f ms", (System.nanoTime() - t0) / 1e6));
        heightField();

        player = world().create();
        Transform pt = world().add(player, new Transform());
        pt.teleport(2f, heights.height(2_000, GroundHeights.PATH_Z) / 1000f + 1.2f, GroundHeights.PATH_Z / 1000f);
        pt.scale.set(0.7f, 0.85f, 0.7f);
        world().add(player, new Model("model.capsule"));
        world().add(player, new CapsuleBody());
        world().add(player, new CharacterController()).speed = 8f;
        physics.makeBodies();
        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.target = world().ref(player);
        orbit.distance = 24f;
        orbit.pitch = 55f;
        orbit.yaw = 180f;
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
    }

    private void report(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
        results.append(line).append('\n');
        caption.setText(results);
    }

    /** A hash of every height of the 20 areas: the same on every device? */
    private void same() {
        long t0 = System.nanoTime();
        long h = 0xcbf29ce484222325L;
        for (int a = 0; a < AREAS; a++) {
            for (int j = 0; j < Area.N; j++) {
                for (int i = 0; i < Area.N; i++) {
                    h = (h ^ heights.height(a * Area.SIZE_MM + i * Area.STEP_MM, j * Area.STEP_MM)) * 0x100000001b3L;
                }
            }
        }
        report(String.format("Heights of %d areas: hash %016x, %.2f ms an area", AREAS, h,
                (System.nanoTime() - t0) / 1e6 / AREAS));
    }

    /** The same ground as Jolt's height field instead of a mesh: how long it takes to make. */
    private void heightField() {
        float[] took = new float[5];
        Vec3 scale = JoltNew.Vec3(Area.STEP_MM / 1000f, 1f, Area.STEP_MM / 1000f);
        for (int r = 0; r < took.length; r++) {
            long t0 = System.nanoTime();
            HeightFieldShapeSettings settings = new HeightFieldShapeSettings();
            settings.set_mSampleCount(Area.N + 1);   // a multiple of the block size; the last row twice
            settings.set_mScale(scale);
            ArrayFloat samples = settings.get_mHeightSamples();
            samples.reserve((Area.N + 1) * (Area.N + 1));
            for (int j = 0; j <= Area.N; j++) {
                for (int i = 0; i <= Area.N; i++) {
                    int k = Math.min(j, Area.N - 1) * Area.N + Math.min(i, Area.N - 1);
                    samples.push_back(slots[0].heights[k] / 1000f);
                }
            }
            ShapeResult result = settings.Create();
            boolean ok = !result.HasError();
            settings.dispose();
            took[r] = (System.nanoTime() - t0) / 1e6f;
            if (!ok) {
                report("Height field FAILED");
                return;
            }
        }
        scale.dispose();
        Arrays.sort(took);
        report(String.format("Jolt height field of one area, made alone: median %.2f ms, worst %.2f ms", took[2],
                took[4]));
    }

    @Override
    protected void update(float delta) {
        long now = System.nanoTime();
        float interval = last == 0L ? 0f : (now - last) / 1e6f;
        last = now;
        frame++;
        Transform pt = world().get(player, Transform.class);
        CharacterController c = world().get(player, CharacterController.class);
        c.moveX = 1f;
        c.moveZ = MathUtils.clamp((GroundHeights.PATH_Z / 1000f - pt.position.z) * 0.5f, -1f, 1f);
        if (trial >= 0 || done) {
            if (trial >= 0) {
                slopeTrial(delta);
            }
            return;
        }
        boolean built = stream();
        settle(delta);
        if (frame > 30 && !done) {
            (built ? buildFrames : frames).add(interval);
            window += delta;
            if (window >= 1f) {
                windows.add((pt.position.x - windowStart) / window);
                windowStart = pt.position.x;
                window = 0f;
            }
            if (frame == 31) {
                windowStart = pt.position.x;
            }
        }
        if (!done && pt.position.x >= (RUN - 1) * Area.SIZE_MM / 1000f) {
            done = true;
            summary();
            findSlopes((RUN - 2) * Area.SIZE_MM);
            trial = 0;
            startTrial();
        }
    }

    /** The drawn ground's height at x, z in millimetres: the grid's triangles, as the mesh and the collision have them. */
    private float ground(float x, float z) {
        float gx = x / Area.STEP_MM;
        float gz = z / Area.STEP_MM;
        int i = (int) Math.floor(gx);
        int j = (int) Math.floor(gz);
        float u = gx - i;
        float v = gz - j;
        float a = heights.height(i * Area.STEP_MM, j * Area.STEP_MM);
        float b = heights.height((i + 1) * Area.STEP_MM, j * Area.STEP_MM);
        float c = heights.height(i * Area.STEP_MM, (j + 1) * Area.STEP_MM);
        float d = heights.height((i + 1) * Area.STEP_MM, (j + 1) * Area.STEP_MM);
        return u + v <= 1f ? a + (b - a) * u + (c - a) * v : d + (c - d) * (1f - u) + (b - d) * (1f - v);
    }

    /**
     * Slopes of the area at {@code x0}: from cells on a grid of 2 m, up the steepest way until the ground is flat again,
     * kept with their steepest angle. Each trial is bottom x, z, top x, z, top height (mm) and the angle.
     */
    private void findSlopes(int x0) {
        for (int j = 2_000; j < Area.SIZE_MM - 2_000; j += 1_000) {
            for (int i = 1_000; i < Area.SIZE_MM - 1_000; i += 1_000) {
                float x = x0 + i;
                float z = j;
                if (Math.abs(z - GroundHeights.PATH_Z) < 3_000) {
                    continue;
                }
                float dx = ground(x + 250f, z) - ground(x - 250f, z);
                float dz = ground(x, z + 250f) - ground(x, z - 250f);
                float len = (float) Math.sqrt(dx * dx + dz * dz);
                float angle = MathUtils.atan2(len / 500f, 1f) * MathUtils.radDeg;
                if (angle < 20f) {
                    continue;
                }
                dx /= len;
                dz /= len;
                float bx = x;
                float bz = z;
                for (int k = 0; k < 24 && slope(bx - dx * 250f, bz - dz * 250f, dx, dz) > 12f; k++) {
                    bx -= dx * 250f;
                    bz -= dz * 250f;
                }
                float tx = x;
                float tz = z;
                float steepest = 0f;
                for (int k = 0; k < 24 && slope(tx, tz, dx, dz) > 12f; k++) {
                    steepest = Math.max(steepest, slope(tx, tz, dx, dz));
                    tx += dx * 250f;
                    tz += dz * 250f;
                }
                int kind = steepest <= 30f ? 0 : steepest <= 45f ? 1 : steepest <= 60f ? 2 : 3;
                boolean inside = Math.min(bz, tz) > 2_000f && Math.max(bz, tz) < Area.SIZE_MM - 2_000f;
                if (!inside || tried[kind] >= 6 || ground(tx, tz) - ground(bx, bz) < 600f) {
                    continue;
                }
                tried[kind]++;
                trials.addAll(bx - dx * 800f, bz - dz * 800f, tx + dx * 500f, tz + dz * 500f,
                        ground(tx + dx * 500f, tz + dz * 500f), steepest);
            }
        }
    }

    /** The angle of the drawn ground over the next 0.25 m in direction dx, dz. */
    private float slope(float x, float z, float dx, float dz) {
        float rise = ground(x + dx * 250f, z + dz * 250f) - ground(x, z);
        return MathUtils.atan2(rise / 250f, 1f) * MathUtils.radDeg;
    }

    private void startTrial() {
        if (trial * 6 >= trials.size) {
            report(String.format("Up the slopes (walked/tried): up to 30 degrees %d/%d, 30 to 45 %d/%d, 45 to 60 %d/%d,"
                    + " steeper %d/%d", walked[0], tried[0], walked[1], tried[1], walked[2], tried[2], walked[3],
                    tried[3]));
            report("SLOPES DONE");
            trial = -1;
            return;
        }
        float bx = trials.get(trial * 6);
        float bz = trials.get(trial * 6 + 1);
        world().get(player, Transform.class).teleport(bx / 1000f, ground(bx, bz) / 1000f + 1.2f, bz / 1000f);
        world().get(player, CharacterController.class).velocity.setZero();
        physics.refresh(player);
        trialTime = 0f;
    }

    /** Walks toward the top at 5 m/s; climbed if it stands there, at the top's height, within {@link #TRIAL}. */
    private void slopeTrial(float delta) {
        int o = trial * 6;
        Transform pt = world().get(player, Transform.class);
        CharacterController c = world().get(player, CharacterController.class);
        c.speed = 5f;
        float dx = trials.get(o + 2) / 1000f - pt.position.x;
        float dz = trials.get(o + 3) / 1000f - pt.position.z;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        trialTime += delta;
        float foot = pt.position.y;   // a character stands on its position
        boolean there = len < 0.4f && c.grounded && foot > trials.get(o + 4) / 1000f - 0.3f;
        if (!there && trialTime < TRIAL) {
            c.moveX = dx / len;
            c.moveZ = dz / len;
            return;
        }
        float angle = trials.get(o + 5);
        int kind = angle <= 30f ? 0 : angle <= 45f ? 1 : angle <= 60f ? 2 : 3;
        if (there) {
            walked[kind]++;
        }
        c.moveX = 0f;
        c.moveZ = 0f;
        trial++;
        startTrial();
    }

    /** One stage of one area a frame; returns whether there was one. */
    private boolean stream() {
        int a = Math.floorDiv((int) (world().get(player, Transform.class).position.x * 1000f), Area.SIZE_MM);
        for (int ahead = a; ahead <= a + 2; ahead++) {
            Area slot = slots[Math.floorMod(ahead, slots.length)];
            if (slot.index != ahead) {
                slot.start(world(), ahead);
            }
        }
        for (Area slot : slots) {
            if (slot.building()) {
                long t0 = System.nanoTime();
                String stage = slot.next(world(), physics::makeBodies);
                stages.computeIfAbsent(stage, k -> new FloatArray()).add((System.nanoTime() - t0) / 1e6f);
                if (!slot.building()) {
                    slopes[0] += slot.slopeGentle;
                    slopes[1] += slot.slopeSteep;
                    slopes[2] += slot.slopeBetween;
                    slopes[3] += slot.slopeCliff;
                }
                return true;
            }
        }
        return false;
    }

    /** Props of each new area: asleep and still where they were put, 3 s after the area was made? */
    private void settle(float delta) {
        Vector3 p = new Vector3();
        for (Area slot : slots) {
            if (slot.stage < 0 || slot.building() || slot.age > SETTLE) {
                continue;
            }
            slot.age += delta;
            if (slot.age <= SETTLE) {
                continue;
            }
            int sleeping = 0;
            float far = 0f;
            for (int i = 0; i < slot.props.size; i++) {
                float d = world().get(slot.props.get(i), Transform.class).position.dst(slot.placed[i * 3],
                        slot.placed[i * 3 + 1], slot.placed[i * 3 + 2]);
                movedKind[i % 3] = Math.max(movedKind[i % 3], d);
                int e = slot.props.get(i);
                if (!physics.isAwake(e)) {
                    sleeping++;
                }
                p.set(world().get(e, Transform.class).position);
                far = Math.max(far, p.dst(slot.placed[i * 3], slot.placed[i * 3 + 1], slot.placed[i * 3 + 2]));
            }
            asleep.add(slot.props.size == 0 ? 1f : sleeping / (float) slot.props.size);
            moved.add(far);
        }
    }

    private void summary() {
        StringBuilder s = new StringBuilder("Stages, median/worst ms:");
        for (Map.Entry<String, FloatArray> e : stages.entrySet()) {
            float[] v = sorted(e.getValue());
            s.append(String.format(" %s %.2f/%.2f (%d);", e.getKey(), v[v.length / 2], v[v.length - 1], v.length));
        }
        report(s.toString());
        float[] f = sorted(frames);
        float[] b = sorted(buildFrames);
        report(String.format("Frames without building: median %.1f ms, %d of %d over 20 ms, worst %.1f; with a stage:"
                        + " median %.1f ms, %d of %d over 20 ms, worst %.1f", f[f.length / 2], over(f, 20f),
                f.length, f[f.length - 1], b[b.length / 2], over(b, 20f), b.length, b[b.length - 1]));
        float[] a = sorted(asleep);
        float[] m = sorted(moved);
        report(String.format("Props 3 s after their area: asleep median %.0f%%, lowest %.0f%%; moved at most median"
                        + " %.2f m, worst %.2f m (%d areas)", a[a.length / 2] * 100f, a[0] * 100f,
                m[m.length / 2], m[m.length - 1], a.length));
        report(String.format("Moved at most by kind: boxes %.2f m, balls %.2f m, barrels %.2f m", movedKind[0],
                movedKind[1], movedKind[2]));
        int cells = slopes[0] + slopes[1] + slopes[2] + slopes[3];
        report(String.format("Ground cells: %.1f%% up to 30 degrees, %.1f%% 30 to 45, %.1f%% 45 to 60, %.1f%% steeper",
                100f * slopes[0] / cells, 100f * slopes[1] / cells, 100f * slopes[2] / cells,
                100f * slopes[3] / cells));
        float[] w = sorted(windows);
        report(String.format("The runner along the path: %.1f m/s at the slowest second, median %.1f (speed 8)",
                w[0], w[w.length / 2]));
        report("DONE");
    }

    private static float[] sorted(FloatArray values) {
        float[] out = values.size == 0 ? new float[] {0f} : values.toArray();
        Arrays.sort(out);
        return out;
    }

    private static int over(float[] values, float limit) {
        int n = 0;
        for (float v : values) {
            if (v > limit) {
                n++;
            }
        }
        return n;
    }

    @Override
    protected void exit() {
        physics.dispose();
    }
}
