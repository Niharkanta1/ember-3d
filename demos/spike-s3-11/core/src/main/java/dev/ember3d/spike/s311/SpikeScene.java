package dev.ember3d.spike.s311;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.profiling.GLProfiler;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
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
import dev.ember3d.render.Material;
import dev.ember3d.render.Model;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/**
 * Spike S3-11 (throwaway): S3-10's generated ground with grass, jungle trees and water. First the same three areas are
 * drawn standing still with one layer after another, counting frames and draw calls; then props are dropped into
 * deep water and the capsule walks at it; then the capsule runs along the path while areas are made one step a frame.
 */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");
    private static final int SEED = 310;
    private static final int AREAS = 20;
    private static final int RUN = 8;
    private static final float VIEW = 3f;
    private static final float VIEW_SKIP = 0.5f;
    private static final float SETTLE = 3f;
    private static final float FLOAT_TIME = 6f;
    private static final float WALK_TIME = 3f;
    private static final float SPEED = 8f;
    /** The share of a floating body's speed and spin water takes per second, fully under. */
    private static final float DRAG = 4f;
    /** name, then caption, ground, props, grass kinds (0 none, 1 short only, 3 all), trees, water, props instanced. */
    private static final Object[][] VIEWS = {
            {"nothing drawn, no caption", false, false, false, 0, false, false, false},
            {"ground only, no caption", false, true, false, 0, false, false, false},
            {"ground only", true, true, false, 0, false, false, false},
            {"+ props (S3-10)", true, true, true, 0, false, false, false},
            {"+ short grass only", true, true, true, 1, false, false, false},
            {"+ grass", true, true, true, 3, false, false, false},
            {"+ trees", true, true, true, 3, true, false, false},
            {"+ water (all)", true, true, true, 3, true, true, false},
            {"all, props instanced", true, true, true, 3, true, true, true},
            {"grass, trees and water, no props", true, true, false, 3, true, true, false}};

    private final StringBuilder results = new StringBuilder();
    private final Area[] slots = new Area[4];
    private final Map<String, FloatArray> stages = new LinkedHashMap<>();
    private final FloatArray frames = new FloatArray();
    private final FloatArray buildFrames = new FloatArray();
    private final FloatArray viewFrames = new FloatArray();
    private final FloatArray viewCalls = new FloatArray();
    private final FloatArray asleep = new FloatArray();
    private final FloatArray moved = new FloatArray();
    private final IntArray floaters = new IntArray();
    private final FloatArray floatStart = new FloatArray();
    private final FloatArray walks = new FloatArray();
    private final int[] cell = new int[3];
    private GroundHeights heights;
    private Physics physics;
    private GLProfiler profiler;
    private Label caption;
    private int player;
    private long last;
    private int frame;
    /** 0 views, 1 run, 2 floating, 3 walking at deep water, 4 done, 5 window test; views, window test, floating,
     * walking, then the run. */
    private int phase;
    private int view;
    private float clock;
    private int walk;
    private float deepest;
    private float shallowDistance;
    private float shallowTime;
    private boolean everDeep;
    /** Whether the last frame's step was refused at deep water. */
    private boolean blocked;
    /** The tree materials, whose see-through window follows the player. */
    private final Material[] treeMaterials = new Material[5];
    private boolean windowOn = true;
    /** The window test: name, style (-1 off, 0 smooth, 1 dithered, 2 cut), mask texture. */
    private static final Object[][] WINDOWS = {
            {"off", -1f, "texture.window-soft"},
            {"smooth, soft circle", 0f, "texture.window-soft"},
            {"dithered, soft circle", 1f, "texture.window-soft"},
            {"cut, leafy edge", 2f, "texture.window-leaves"},
            {"dithered, leafy edge", 1f, "texture.window-leaves"}};
    private static final float WINDOW_TIME = 2f;
    private int window;
    private int totalFrames;
    private Camera camera;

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
        caption.setFontScale(0.5f);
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
            Mesh[] grass = new Mesh[Area.GRASS_KINDS];
            for (int k = 0; k < grass.length; k++) {
                grass[k] = context.assets().get("model.grass-" + s + "-" + k, SceneAsset.class).scene.model.meshes
                        .first();
            }
            slots[s] = new Area(world(), s, mesh, grass, heights);
        }
        same();
        long t0 = System.nanoTime();
        for (int a = 0; a < 3; a++) {
            slots[a].start(world(), a);
            while (slots[a].building()) {
                slots[a].next(world(), physics::makeBodies);
            }
        }
        report(String.format("Start: 3 areas with grass, trees, water and 300 props made in %.0f ms",
                (System.nanoTime() - t0) / 1e6));
        layers();

        player = world().create();
        Transform pt = world().add(player, new Transform());
        pt.teleport(40f, heights.height(40_000, GroundHeights.PATH_Z) / 1000f + 1.2f, GroundHeights.PATH_Z / 1000f);
        pt.scale.set(0.7f, 0.85f, 0.7f);
        world().add(player, new Model("model.capsule"));
        world().add(player, new CapsuleBody());
        world().add(player, new CharacterController()).speed = SPEED;
        physics.makeBodies();
        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.target = world().ref(player);
        orbit.distance = 24f;
        orbit.pitch = 55f;
        orbit.yaw = 180f;
        camera = context.renderer().camera();
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
        String[] trees = {"material.leaves-broadleaf", "material.leaves-palm", "material.leaves-canopy",
                "material.leaves-bush", "material.bark"};
        for (int i = 0; i < trees.length; i++) {
            treeMaterials[i] = context.renderer().materials().get(trees[i]);
        }
        profiler = new GLProfiler(Gdx.graphics);
        profiler.enable();
        startView();
    }

    private void report(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
        results.append(line).append('\n');
        caption.setText(results);
    }

    /** Hashes of every height and of every tuft and tree of the 20 areas: the same on every device? */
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
        float heightMs = (System.nanoTime() - t0) / 1e6f / AREAS;
        long t1 = System.nanoTime();
        long s = 0xcbf29ce484222325L;
        int tufts = 0;
        int trees = 0;
        for (int a = 0; a < AREAS; a++) {
            for (int j = 0; j < Scatter.GRASS_CELLS; j++) {
                for (int i = 0; i < Scatter.GRASS_CELLS; i++) {
                    int kind = Scatter.grass(heights, a, i, j, cell);
                    if (kind >= 0) {
                        s = mix(mix(mix(mix(s, kind), cell[0]), cell[1]), cell[2]);
                        tufts++;
                    }
                }
            }
            for (int j = 0; j < Scatter.TREE_CELLS; j++) {
                for (int i = 0; i < Scatter.TREE_CELLS; i++) {
                    int kind = Scatter.tree(heights, a, i, j, cell);
                    if (kind >= 0) {
                        s = mix(mix(mix(mix(s, kind + 16), cell[0]), cell[1]), cell[2]);
                        trees++;
                    }
                }
            }
        }
        report(String.format("Heights of %d areas: hash %016x, %.2f ms an area. Grass and trees: hash %016x,"
                        + " %.1f ms an area to place; %d tufts and %d trees an area on average", AREAS, h, heightMs,
                s, (System.nanoTime() - t1) / 1e6f / AREAS, tufts / AREAS, trees / AREAS));
    }

    private static long mix(long h, int v) {
        return (h ^ v) * 0x100000001b3L;
    }

    /** What the three start areas hold. */
    private void layers() {
        int[] tufts = new int[Area.GRASS_KINDS];
        int[] trees = new int[4];
        int wet = 0;
        int deep = 0;
        for (int s = 0; s < 3; s++) {
            for (int k = 0; k < tufts.length; k++) {
                tufts[k] += slots[s].tufts[k];
            }
            for (int k = 0; k < trees.length; k++) {
                trees[k] += slots[s].treeKinds[k];
            }
            wet += slots[s].wetCells;
            deep += slots[s].deepCells;
        }
        int cells = 3 * (Area.N - 1) * (Area.N - 1);
        report(String.format("Start areas: grass tufts short %d, tall %d, flowering %d (%d blades); trees broadleaf"
                        + " %d, palm %d, canopy %d, bush %d; under water %.1f%%, deep %.1f%%", tufts[0], tufts[1],
                tufts[2], (tufts[0] + tufts[1] + tufts[2]) * Area.BLADES, trees[0], trees[1], trees[2], trees[3],
                100f * wet / cells, 100f * deep / cells));
    }

    @Override
    protected void update(float delta) {
        long now = System.nanoTime();
        float interval = last == 0L ? 0f : (now - last) / 1e6f;
        last = now;
        frame++;
        totalFrames++;
        CharacterController c = world().get(player, CharacterController.class);
        c.moveX = 0f;
        c.moveZ = 0f;
        buoyancy(delta);
        if (phase == 0) {
            views(delta, interval);
        } else if (phase == 1) {
            run(delta, interval);
        } else if (phase == 2) {
            floating(delta);
        } else if (phase == 3) {
            walking(delta);
        } else if (phase == 5) {
            windows(delta, interval);
        }
        water(c);
        Transform pt = world().get(player, Transform.class);
        for (Material m : treeMaterials) {
            m.set("focus", pt.position.x, windowOn ? pt.position.y + 1f : -1000f, pt.position.z);
        }
    }

    // ----- views: the same three areas, one layer after another -----

    private void startView() {
        Object[] v = VIEWS[view];
        caption.getParent().setVisible((Boolean) v[1]);
        windowOn = !((String) v[0]).contains("window off");
        for (int s = 0; s < 3; s++) {
            slots[s].show(world(), (Boolean) v[2], (Boolean) v[3], (Integer) v[4], (Boolean) v[5], (Boolean) v[6]);
            slots[s].instanceProps(world(), (Boolean) v[7]);
        }
        clock = 0f;
        viewFrames.clear();
        viewCalls.clear();
        profiler.reset();
    }

    private void views(float delta, float interval) {
        clock += delta;
        int calls = profiler.getDrawCalls();
        profiler.reset();
        if (clock > VIEW_SKIP) {
            viewFrames.add(interval);
            viewCalls.add(calls);
        }
        if (clock < VIEW) {
            return;
        }
        float[] f = sorted(viewFrames);
        float[] k = sorted(viewCalls);
        report(String.format("View %s: frame median %.1f ms, 90%% %.1f, %d of %d over 20 ms; draw calls %.0f",
                VIEWS[view][0], f[f.length / 2], f[f.length * 9 / 10], over(f, 20f), f.length, k[k.length / 2]));
        view++;
        if (view < VIEWS.length) {
            startView();
            return;
        }
        profiler.disable();
        caption.getParent().setVisible(true);
        windowOn = true;
        for (int s = 0; s < 3; s++) {
            slots[s].show(world(), true, true, Area.GRASS_KINDS, true, true);
            slots[s].instanceProps(world(), false);
        }
        startWindows();
    }

    // ----- the window test: the player just behind a tall tree, each style of see-through window in turn -----

    /** Puts the player 3.5 m behind a canopy tree as the camera sees it, on dry, gentle ground. */
    private void startWindows() {
        Transform pt = world().get(player, Transform.class);
        float cx = camera.position.x - pt.position.x;
        float cz = camera.position.z - pt.position.z;
        float len = (float) Math.sqrt(cx * cx + cz * cz);
        cx /= len;
        cz /= len;
        for (int s = 0; s < 3; s++) {
            Area slot = slots[s];
            for (int i = 0; i < slot.trees.size; i++) {
                int tree = slot.trees.get(i);
                if (!"model.tree-canopy".equals(world().get(tree, Model.class).asset)) {
                    continue;
                }
                Vector3 p = world().get(tree, Transform.class).position;
                float x = p.x - cx * 3.5f;
                float z = p.z - cz * 3.5f;
                float y = ground(x, z);
                boolean flat = Math.abs(ground(x + 0.5f, z) - y) < 0.3f && Math.abs(ground(x, z + 0.5f) - y) < 0.3f;
                if (y > level() + 0.3f && flat && z > 2f && z < Area.SIZE_MM / 1000f - 2f) {
                    pt.teleport(x, y + 0.05f, z);
                    world().get(player, CharacterController.class).velocity.setZero();
                    physics.refresh(player);
                    report(String.format("Window test: the player at %.1f, %.1f behind a canopy tree", x, z));
                    window = 0;
                    startWindow();
                    phase = 5;
                    return;
                }
            }
        }
        report("Window test: no canopy tree with dry ground behind it");
        startFloating();
    }

    private void startWindow() {
        Object[] w = WINDOWS[window];
        float style = (Float) w[1];
        windowOn = style >= 0f;
        for (Material m : treeMaterials) {
            m.set("windowStyle", Math.max(0f, style));
            m.setTexture("windowMask", (String) w[2]);
            // smooth needs "blend": "alpha" in the tree materials' files (Material.setBlend while playing did not
            // reach the instanced trees); blending every tree cost the phone 20 ms a frame, so they stay opaque and
            // smooth shows only the cut centre here
        }
        clock = 0f;
        viewFrames.clear();
    }

    private void windows(float delta, float interval) {
        clock += delta;
        if (clock > VIEW_SKIP) {
            viewFrames.add(interval);
        }
        if (clock < WINDOW_TIME) {
            return;
        }
        float[] f = sorted(viewFrames);
        report(String.format("Window %s: frame median %.1f ms, 90%% %.1f (until frame %d)", WINDOWS[window][0],
                f[f.length / 2], f[f.length * 9 / 10], totalFrames));
        window++;
        if (window < WINDOWS.length) {
            startWindow();
            return;
        }
        window = 2;   // the dithered soft circle for the rest
        startWindow();
        startFloating();
    }

    // ----- the run: areas made ahead one step a frame -----

    private void run(float delta, float interval) {
        Transform pt = world().get(player, Transform.class);
        CharacterController c = world().get(player, CharacterController.class);
        c.moveX = 1f;
        c.moveZ = MathUtils.clamp((GroundHeights.PATH_Z / 1000f - pt.position.z) * 0.5f, -1f, 1f);
        boolean built = stream();
        settle(delta);
        if (frame > 30) {
            (built ? buildFrames : frames).add(interval);
        }
        if (pt.position.x >= RUN * Area.SIZE_MM / 1000f) {
            summary();
            report("ALL DONE");
            phase = 4;
        }
    }

    /** One step of one area a frame; returns whether there was one. */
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
                return true;
            }
        }
        return false;
    }

    /** Props of each new area: asleep and still where they were put, 3 s after the area was made? */
    private void settle(float delta) {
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
                int e = slot.props.get(i);
                if (!physics.isAwake(e)) {
                    sleeping++;
                }
                far = Math.max(far, world().get(e, Transform.class).position.dst(slot.placed[i * 3],
                        slot.placed[i * 3 + 1], slot.placed[i * 3 + 2]));
            }
            asleep.add(slot.props.size == 0 ? 1f : sleeping / (float) slot.props.size);
            moved.add(far);
        }
    }

    private void summary() {
        StringBuilder s = new StringBuilder("Steps, median/worst ms:");
        for (Map.Entry<String, FloatArray> e : stages.entrySet()) {
            float[] v = sorted(e.getValue());
            s.append(String.format(" %s %.2f/%.2f (%d);", e.getKey(), v[v.length / 2], v[v.length - 1], v.length));
        }
        report(s.toString());
        float[] f = sorted(frames);
        float[] b = sorted(buildFrames);
        report(String.format("Run frames without a step: median %.1f ms, %d of %d over 20 ms, worst %.1f; with a step:"
                        + " median %.1f ms, %d of %d over 20 ms, worst %.1f", f[f.length / 2], over(f, 20f),
                f.length, f[f.length - 1], b[b.length / 2], over(b, 20f), b.length, b[b.length - 1]));
        float[] a = sorted(asleep);
        float[] m = sorted(moved);
        report(String.format("Props 3 s after their area: asleep median %.0f%%, lowest %.0f%%; moved at most median"
                + " %.2f m, worst %.2f m (%d areas)", a[a.length / 2] * 100f, a[0] * 100f, m[m.length / 2],
                m[m.length - 1], a.length));
        report("RUN DONE");
    }

    // ----- water: floating props, and a walker kept out of deep water -----

    /** The ground's height at x, z in metres, from the heights rule (as the meshes have it). */
    private float ground(float x, float z) {
        float gx = x * 1000f / Area.STEP_MM;
        float gz = z * 1000f / Area.STEP_MM;
        int i = (int) Math.floor(gx);
        int j = (int) Math.floor(gz);
        float u = gx - i;
        float v = gz - j;
        float a = heights.height(i * Area.STEP_MM, j * Area.STEP_MM);
        float b = heights.height((i + 1) * Area.STEP_MM, j * Area.STEP_MM);
        float c = heights.height(i * Area.STEP_MM, (j + 1) * Area.STEP_MM);
        float d = heights.height((i + 1) * Area.STEP_MM, (j + 1) * Area.STEP_MM);
        float mm = u + v <= 1f ? a + (b - a) * u + (c - a) * v : d + (c - d) * (1f - u) + (b - d) * (1f - v);
        return mm / 1000f;
    }

    private static float level() {
        return GroundHeights.WATER_LEVEL / 1000f;
    }

    /**
     * The walker in water: slower the deeper it wades, and a step that would end in deep water is not taken, as a
     * cliff stops it. What an engine water area would do for characters.
     */
    private void water(CharacterController c) {
        Transform pt = world().get(player, Transform.class);
        float depth = level() - ground(pt.position.x, pt.position.z);
        c.speed = SPEED * (1f - 0.5f * MathUtils.clamp(depth / 0.6f, 0f, 1f));
        float len = (float) Math.sqrt(c.moveX * c.moveX + c.moveZ * c.moveZ);
        if (len > 0f) {
            float ax = pt.position.x + c.moveX / len * 0.6f;
            float az = pt.position.z + c.moveZ / len * 0.6f;
            blocked = level() - ground(ax, az) > GroundHeights.DEEP / 1000f;
            if (blocked) {
                c.moveX = 0f;
                c.moveZ = 0f;
            }
        }
    }

    /** Lift by the water a body displaces (props are wood, half as dense as water) and drag while in it. */
    private void buoyancy(float delta) {
        Vector3 v = new Vector3();
        for (int i = 0; i < floaters.size; i++) {
            int e = floaters.get(i);
            Transform t = world().get(e, Transform.class);
            float half = i % 2 == 0 ? 0.3f : 0.5f;
            float wet = MathUtils.clamp((level() - (t.position.y - half)) / (2f * half), 0f, 1f);
            if (wet <= 0f) {
                continue;
            }
            float mass = physics.getMass(e);
            physics.addImpulse(e, 0f, mass * 9.81f * 2f * wet * delta, 0f);
            float keep = Math.max(0f, 1f - DRAG * wet * delta);
            physics.getVelocity(e, v);
            physics.setVelocity(e, v.x * keep, v.y * keep, v.z * keep);
            physics.getSpin(e, v);
            physics.setSpin(e, v.x * keep, v.y * keep, v.z * keep);
        }
    }

    /** Spots of deep water in the areas now made: x, z of each, at most {@code max}, at least 4 m apart. */
    private FloatArray deepSpots(int max) {
        FloatArray out = new FloatArray();
        for (Area slot : slots) {
            if (slot.index < 0 || slot.building()) {
                continue;
            }
            for (int j = 2; j < Area.N - 2; j += 2) {
                for (int i = 2; i < Area.N - 2; i += 2) {
                    float x = slot.index * Area.SIZE_MM / 1000f + i * Area.STEP_MM / 1000f;
                    float z = j * Area.STEP_MM / 1000f;
                    if (level() - ground(x, z) < GroundHeights.DEEP / 1000f + 0.4f || out.size >= max * 2) {
                        continue;
                    }
                    boolean apart = true;
                    for (int k = 0; k < out.size && apart; k += 2) {
                        apart = Math.abs(out.get(k) - x) + Math.abs(out.get(k + 1) - z) > 4f;
                    }
                    if (apart) {
                        out.add(x);
                        out.add(z);
                    }
                }
            }
        }
        return out;
    }

    private void startFloating() {
        FloatArray spots = deepSpots(8);
        for (int k = 0; k < spots.size; k += 2) {
            int e = world().create();
            Transform t = world().add(e, new Transform());
            t.teleport(spots.get(k), level() + 1.5f, spots.get(k + 1));
            t.setRotation(k * 20f, 10f, 5f);
            world().add(e, Area.prop(t, (k / 2) % 2 == 0 ? 0 : 2, world(), e));
            floaters.add(e);
        }
        physics.makeBodies();
        report(String.format("Floating: %d props dropped 1.5 m above deep water", floaters.size));
        clock = 0f;
        phase = 2;
    }

    private void floating(float delta) {
        float before = clock;
        clock += delta;
        if (before < FLOAT_TIME - 1f && clock >= FLOAT_TIME - 1f) {
            floatStart.clear();
            for (int i = 0; i < floaters.size; i++) {
                Vector3 p = world().get(floaters.get(i), Transform.class).position;
                floatStart.addAll(p.x, p.y, p.z);
            }
        }
        if (clock < FLOAT_TIME) {
            return;
        }
        float worstOff = 0f;
        float fastest = 0f;
        int resting = 0;
        float[] off = new float[floaters.size];
        for (int i = 0; i < floaters.size; i++) {
            int e = floaters.get(i);
            float half = i % 2 == 0 ? 0.3f : 0.5f;
            float y = world().get(e, Transform.class).position.y;
            off[i] = y - level();   // a wooden prop floats with its centre about at the surface
            worstOff = Math.max(worstOff, Math.abs(off[i]));
            float speed = world().get(e, Transform.class).position.dst(floatStart.get(i * 3), floatStart.get(i * 3 + 1),
                    floatStart.get(i * 3 + 2)) / (clock - FLOAT_TIME + 1f);   // over the last second
            fastest = Math.max(fastest, speed);
            if (speed < 0.15f && Math.abs(off[i]) < half) {
                resting++;
            }
        }
        Arrays.sort(off);
        report(String.format("After %.0f s: %d of %d float at rest (moved less than 0.15 m in the last second, centre"
                        + " within half its size of the surface); centre above the surface median %.2f m, furthest %.2f m;"
                        + " fastest over the last second %.2f m/s",
                FLOAT_TIME, resting, floaters.size, off.length == 0 ? 0f : off[off.length / 2], worstOff, fastest));
        walks.addAll(deepSpots(5));
        walk = 0;
        phase = 3;
        startWalk();
    }

    /** Puts the walker on dry ground 6 m from a deep spot, to walk straight at it. */
    private void startWalk() {
        while (walk * 2 < walks.size) {
            float x = walks.get(walk * 2);
            float z = walks.get(walk * 2 + 1);
            for (int a = 0; a < 16; a++) {
                float sx = x + 6f * MathUtils.cosDeg(a * 22.5f);
                float sz = z + 6f * MathUtils.sinDeg(a * 22.5f);
                if (ground(sx, sz) > level() + 0.2f && sz > 1f && sz < Area.SIZE_MM / 1000f - 1f) {
                    world().get(player, Transform.class).teleport(sx, ground(sx, sz) + 0.05f, sz);
                    world().get(player, CharacterController.class).velocity.setZero();
                    physics.refresh(player);
                    clock = 0f;
                    return;
                }
            }
            walk++;
        }
        report(String.format("Walking at deep water: %d walks, feet in deep water: %s; deepest the feet stood %.2f m"
                + " (deep is %.2f m); speed wading deeper than 0.15 m %.1f m/s (speed %.0f on dry ground)", walk, everDeep ? "YES" : "never",
                deepest, GroundHeights.DEEP / 1000f, shallowTime > 0f ? shallowDistance / shallowTime : 0f, SPEED));
        startRun();
    }

    /** Back on the path at the start, to run. */
    private void startRun() {
        world().get(player, Transform.class).teleport(40f, ground(40f, GroundHeights.PATH_Z / 1000f) + 0.05f,
                GroundHeights.PATH_Z / 1000f);
        world().get(player, CharacterController.class).velocity.setZero();
        physics.refresh(player);
        phase = 1;
        frame = 0;
    }

    private final Vector3 lastFeet = new Vector3();

    private void walking(float delta) {
        Transform pt = world().get(player, Transform.class);
        CharacterController c = world().get(player, CharacterController.class);
        float dx = walks.get(walk * 2) - pt.position.x;
        float dz = walks.get(walk * 2 + 1) - pt.position.z;
        float len = (float) Math.sqrt(dx * dx + dz * dz);
        c.moveX = dx / len;
        c.moveZ = dz / len;
        float depth = level() - ground(pt.position.x, pt.position.z);
        if (clock > 0.2f) {
            deepest = Math.max(deepest, depth);
            if (depth > GroundHeights.DEEP / 1000f) {
                everDeep = true;
            }
            if (depth > 0.15f && !blocked) {
                shallowDistance += Vector3.dst(pt.position.x, 0f, pt.position.z, lastFeet.x, 0f, lastFeet.z);
                shallowTime += delta;
            }
        }
        lastFeet.set(pt.position);
        clock += delta;
        if (clock >= WALK_TIME) {
            walk++;
            startWalk();
        }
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
        if (profiler != null) {
            profiler.disable();
        }
        physics.dispose();
    }
}
