package dev.ember3d.spike.s309;

import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.animation.Animator;
import dev.ember3d.animation.internal.AnimationPlayer;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import dev.ember3d.render.internal.GdxRenderer;
import java.util.Arrays;
import jolt.enums.EBodyType;
import jolt.enums.EMotionType;
import jolt.geometry.TriangleList;
import jolt.physics.collision.GroupFilterTable;
import jolt.physics.collision.shape.BoxShape;
import jolt.physics.collision.shape.CapsuleShape;
import jolt.physics.collision.shape.MeshShapeSettings;
import jolt.physics.collision.shape.Shape;
import jolt.physics.collision.shape.SphereShape;

/**
 * Spike S3-09 (throwaway): six running dummies beside 150 props on uneven ground. Measured runs with and without
 * ragdolls, a memory loop, then a show that drops them again and again.
 */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");
    private static final int PROPS = 150;
    private static final int DUMMIES = 6;
    private static final float HANDOVER = 0.5f;
    /** Label, ragdolls, seconds; the first is a warm-up and not reported. */
    private static final Object[][] RUNS = {
        {"warm-up", 6, 4f}, {"props only", 0, 10f}, {"props and 6 ragdolls", 6, 10f},
        {"props and 3 ragdolls", 3, 10f}, {"props only", 0, 10f}, {"props and 6 ragdolls", 6, 10f},
        {"props and 3 ragdolls", 3, 10f}};
    private static final float SHOW_CYCLE = 9f;
    private static final float RAMP_ANGLE = 20f;

    private final StringBuilder results = new StringBuilder();
    private final int[] props = new int[PROPS + 2];
    private final int[] dummies = new int[DUMMIES];
    private final float[] poses = new float[(PROPS + 2) * 7];
    private final long[] steps = new long[60 * 12];
    private final RandomXS128 random = new RandomXS128(309L);
    private RagdollAnimator animator;
    private GroupFilterTable table;
    private Label caption;
    private JoltWorld world;
    private ModelInstance anyInstance;
    private int run;
    private int step;
    private float clock;
    private boolean show;
    private boolean memoryDone;
    // per run
    private float worstJump;
    private float lowestClearance;
    private float worstGap;
    private String deepest = "";

    @Override
    protected void enter(EngineContext context) {
        context.renderer().lighting().ambientIntensity = 0.45f;
        int sun = world().create();
        Transform t = new Transform();
        t.position.set(8f, 16f, 10f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, t);
        world().add(sun, new DirectionalLight()).intensity = 3f;
        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.distance = 16f;
        orbit.pitch = 32f;
        orbit.yaw = 200f;
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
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

        animator = new RagdollAnimator(new AnimationPlayer(context.events(), context.assets()));
        ((GdxRenderer) context.renderer()).setModelAnimator(animator);
        report(String.format("Natives loaded in %.1f ms, %d cores", JoltWorld.load() / 1e6,
                Runtime.getRuntime().availableProcessors()));
        table = Ragdoll.table();
        String[] models = {"model.box", "model.sphere", "model.capsule"};
        float[] sizes = {0.6f, 0.6f, 0.5f};
        for (int i = 0; i < props.length; i++) {
            props[i] = world().create();
            Transform pt = world().add(props[i], new Transform());
            Model model = new Model();
            if (i == 0) {
                model.asset = "model.ground";
            } else if (i == 1) {
                model.asset = "model.box";
                pt.scale.set(6f, 0.5f, 8f);
            } else {
                model.asset = models[(i - 2) % 3];
                float s = sizes[(i - 2) % 3];
                pt.scale.set(s, s, s);
            }
            world().add(props[i], model);
        }
        for (int i = 0; i < DUMMIES; i++) {
            dummies[i] = world().create();
            Transform dt = world().add(dummies[i], new Transform());
            dt.scale.set(0.75f, 0.75f, 0.75f);
            float x = (i - 2.5f) * 1.8f;
            dt.teleport(x, height(x, -4f), -4f);
            world().add(dummies[i], new Model("model.dummy"));
            world().add(dummies[i], new Animator("Running_A"));
        }
        startRun();
    }

    private void report(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
        results.append(line).append('\n');
        caption.setText(results);
    }

    // ---- the world -----------------------------------------------------------------------------------------------

    /** The same ground as models/ground.gltf (spike S3-02). */
    private static float height(float x, float z) {
        return 0.35f * (float) StrictMath.sin(x * 0.6f) * (float) StrictMath.cos(z * 0.5f);
    }

    private static float[] ground() {
        float[] out = new float[24 * 24 * 18];
        int n = 0;
        for (int i = 0; i < 24; i++) {
            for (int j = 0; j < 24; j++) {
                float x = i - 12f;
                float z = j - 12f;
                float[][] c = {{x, z}, {x, z + 1f}, {x + 1f, z + 1f}, {x, z}, {x + 1f, z + 1f}, {x + 1f, z}};
                for (float[] p : c) {
                    out[n++] = p[0];
                    out[n++] = height(p[0], p[1]);
                    out[n++] = p[1];
                }
            }
        }
        return out;
    }

    /** Body 0 is the ground, 1 a ramp, then the props: boxes (0.6 m), balls (r 0.3), barrels (capsules, 1 m). */
    private JoltWorld heap() {
        JoltWorld w = new JoltWorld(0);
        TriangleList triangles = JoltWorld.triangles(ground());
        MeshShapeSettings mesh = new MeshShapeSettings(triangles);
        Shape ground = Shape.native_new();
        ground.native_copy(mesh.Create().Get());
        w.shape(ground);
        mesh.dispose();
        triangles.dispose();
        w.body(ground, 0f, 0f, 0f, EMotionType.Static, false);
        w.v.Set(3f, 0.25f, 4f);
        Shape ramp = w.shape(new BoxShape(w.v));
        w.q.Set(0f, 0f, MathUtils.sinDeg(RAMP_ANGLE / 2f), MathUtils.cosDeg(RAMP_ANGLE / 2f));
        w.body(ramp, 7f, 0.9f, 2f, EMotionType.Static, false);
        w.noRotation();
        w.v.Set(0.3f, 0.3f, 0.3f);
        Shape[] kinds = {w.shape(new BoxShape(w.v)), w.shape(new SphereShape(0.3f)),
                w.shape(new CapsuleShape(0.25f, 0.25f))};
        RandomXS128 r = new RandomXS128(9L);
        for (int i = 0; i < PROPS; i++) {
            float x = -7f + (i % 10) * 1.6f + r.nextFloat() * 0.2f;
            float z = -1f + (i / 10 % 5) * 1.3f + r.nextFloat() * 0.2f;
            w.body(kinds[i % 3], x, 2.5f + (i / 50) * 1.2f, z, EMotionType.Dynamic, false);
        }
        w.system.OptimizeBroadPhase();
        return w;
    }

    // ---- the runs ------------------------------------------------------------------------------------------------

    private void startRun() {
        releaseRagdolls();
        if (world != null) {
            world.close();
        }
        world = heap();
        step = 0;
        clock = 0f;
        worstJump = 0f;
        lowestClearance = Float.MAX_VALUE;
        worstGap = 0f;
        animator.poseNanos = 0L;
        animator.posed = 0;
    }

    private void releaseRagdolls() {
        for (int dummy : dummies) {
            Ragdoll r = animator.release(dummy);
            if (r != null) {
                r.close();
            }
        }
    }

    private int ragdollsWanted() {
        return show ? DUMMIES : (Integer) RUNS[run][1];
    }

    private void handOver(int count) {
        for (int i = 0; i < count; i++) {
            float side = random.nextFloat() * 2f - 1f;
            float way = show ? -1f : 1f;   // the show throws them onto open ground, the runs into the props
            Vector3 velocity = new Vector3(side, 1.5f + random.nextFloat(), way * (2f + random.nextFloat() * 2f));
            Vector3 push = new Vector3(side * 20f, 10f, way * (40f + random.nextFloat() * 40f));
            int group = i;
            animator.ragdoll(dummies[i], (entity, instance) -> {
                anyInstance = instance;
                Vector3[] before = bones(instance);
                Ragdoll r = new Ragdoll(world, instance, table, group, velocity, push);
                r.pose(instance);
                Vector3[] after = bones(instance);
                for (int b = 0; b < before.length; b++) {
                    worstJump = Math.max(worstJump, before[b].dst(after[b]));
                }
                return r;
            });
        }
    }

    /** Where every bone of the model is now, in the world. */
    private static Vector3[] bones(ModelInstance instance) {
        java.util.List<Vector3> out = new java.util.ArrayList<>();
        Matrix4 m = new Matrix4();
        for (Node root : instance.nodes) {
            collect(root, instance.transform, m, out);
        }
        return out.toArray(new Vector3[0]);
    }

    private static void collect(Node node, Matrix4 transform, Matrix4 m, java.util.List<Vector3> out) {
        out.add(m.set(transform).mul(node.globalTransform).getTranslation(new Vector3()));
        for (Node child : node.getChildren()) {
            collect(child, transform, m, out);
        }
    }

    @Override
    protected void update(float delta) {
        if (world == null) {
            return;
        }
        clock += Math.min(delta, 0.1f);
        while (clock >= JoltWorld.STEP) {
            clock -= JoltWorld.STEP;
            fixedStep();
            if (world == null) {
                return;
            }
        }
        world.poses(poses);
        for (int i = 2; i < props.length; i++) {
            Transform t = world().get(props[i], Transform.class);
            int o = i * 7;
            t.position.set(poses[o], poses[o + 1], poses[o + 2]);
            t.rotation.set(poses[o + 3], poses[o + 4], poses[o + 5], poses[o + 6]);
        }
        Transform ramp = world().get(props[1], Transform.class);
        ramp.position.set(poses[7], poses[8], poses[9]);
        ramp.rotation.set(poses[10], poses[11], poses[12], poses[13]);
    }

    private void fixedStep() {
        if (step == (int) (HANDOVER / JoltWorld.STEP) && ragdollsWanted() > 0) {
            handOver(ragdollsWanted());
        }
        long t0 = System.nanoTime();
        world.step();
        long took = System.nanoTime() - t0;
        if (step < steps.length) {
            steps[step] = took;
        }
        step++;
        if (step % 10 == 0 && animator.ragdolls.size > 0) {
            for (Ragdoll r : animator.ragdolls.values()) {
                worstGap = Math.max(worstGap, r.gap());
                float clear = r.lowest(SpikeScene::height);
                if (clear < lowestClearance) {
                    lowestClearance = clear;
                    deepest = r.deepest;
                }
            }
        }
        if (show) {
            if (step * JoltWorld.STEP >= SHOW_CYCLE) {
                startRun();
            }
            return;
        }
        float seconds = (Float) RUNS[run][2];
        if (step * JoltWorld.STEP >= seconds) {
            if (run > 0) {
                report(summary());
            }
            run++;
            if (run == RUNS.length) {
                memory();
                show = true;
                report("DONE");
            }
            startRun();
        }
    }

    private String summary() {
        int n = Math.min(step, steps.length);
        long[] first = Arrays.copyOf(steps, Math.min(n, 180));
        long[] all = Arrays.copyOf(steps, n);
        Arrays.sort(first);
        Arrays.sort(all);
        int awake = world.system.GetNumActiveBodies(EBodyType.RigidBody);
        String line = String.format("%s: step median/p95/worst %.2f/%.2f/%.2f ms in the first 3 s, %.2f/%.2f/%.2f ms in"
                        + " %d s; %d bodies awake at the end",
                RUNS[run][0], ms(first[first.length / 2]), ms(first[first.length * 95 / 100]),
                ms(first[first.length - 1]), ms(all[all.length / 2]), ms(all[all.length * 95 / 100]),
                ms(all[all.length - 1]), Math.round((Float) RUNS[run][2]), awake);
        if ((Integer) RUNS[run][1] > 0) {
            line += String.format("; bones %.3f ms a frame for all; hand-over jump %.4f m; joints open up to %.3f m; "
                            + "deepest %.2f m below the ground (%s)", animator.posed == 0 ? 0.0
                            : ms(animator.poseNanos / (double) animator.posed) * (Integer) RUNS[run][1], worstJump, worstGap,
                    -lowestClearance, deepest);
        }
        return line;
    }

    private void memory() {
        releaseRagdolls();
        world.close();
        world = heap();
        long[] at = new long[3];
        Vector3 zero = new Vector3();
        int[] counts = {100, 500, 500};
        long t0 = System.nanoTime();
        int made = 0;
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < counts[round]; i++) {
                try (Ragdoll r = new Ragdoll(world, anyInstance, table, 0, zero, zero)) {
                    for (int s = 0; s < 5; s++) {
                        world.step();
                    }
                }
                made++;
            }
            System.gc();
            at[round] = SpikeDemo.nativeBytes.getAsLong();
        }
        report(String.format("Memory after 100, 600, 1100 ragdolls made, stepped 5 times and removed: %.1f, %.1f, %.1f"
                        + " MB (%.1f KB per ragdoll); %.2f ms per ragdoll with its steps", at[0] / 1048576d,
                at[1] / 1048576d, at[2] / 1048576d, (at[2] - at[0]) / 1024d / 1000d,
                ms((System.nanoTime() - t0) / (double) made)));
    }

    private static double ms(double nanos) {
        return nanos / 1e6;
    }

    @Override
    protected void exit() {
        releaseRagdolls();
        if (world != null) {
            world.close();
            world = null;
        }
        if (table != null) {
            table.Release();
            table = null;
        }
    }
}
