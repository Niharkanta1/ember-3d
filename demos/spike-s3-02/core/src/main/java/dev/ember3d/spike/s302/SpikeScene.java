package dev.ember3d.spike.s302;

import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.camera.OrbitCamera;
import dev.ember3d.camera.OrbitCameraSystem;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.render.DirectionalLight;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Spike S3-02 (throwaway): runs the tests one at a time, then shows the heap of bodies. */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");

    private final List<Supplier<String>> tests = new ArrayList<>();
    private final StringBuilder results = new StringBuilder();
    private final float[] poses = new float[(SpikeTests.BODIES + 1) * 7];
    private final int[] entities = new int[SpikeTests.BODIES + 1];
    private Label caption;
    private JoltWorld heap;
    private int next;
    private int frames;
    private int steps;

    @Override
    protected void enter(EngineContext context) {
        context.renderer().lighting().ambientIntensity = 0.45f;
        int sun = world().create();
        Transform t = new Transform();
        t.position.set(8f, 16f, 10f);
        t.lookAt(0f, 0f, 0f);
        world().add(sun, t);
        DirectionalLight light = new DirectionalLight();
        light.intensity = 3f;
        world().add(sun, light);
        OrbitCamera orbit = world().add(world().create(), new OrbitCamera());
        orbit.distance = 18f;
        orbit.pitch = 35f;
        orbit.autoRotate = 8f;
        world().addSystem(new OrbitCameraSystem(world(), context.renderer().camera(), context.time(),
                context.input()));
        caption = new Label("", ui().skin());
        caption.setAlignment(Align.left);
        caption.setWrap(true);
        caption.setFontScale(0.7f);
        Table panel = new Table(ui().skin());
        panel.setBackground("panel");
        panel.add(caption).growX().pad(ui().dp(4f));
        Table root = new Table();
        root.setFillParent(true);
        root.bottom().add(panel).growX().pad(ui().dp(4f));
        root.setTouchable(Touchable.disabled);
        ui().stage().addActor(root);

        tests.add(SpikeTests::load);
        if (SpikeDemo.threadedContacts) {
            tests.add(() -> SpikeTests.contacts(-1));
            return;
        }
        tests.add(() -> "Warm-up done " + SpikeTests.bodies(0).length());
        tests.add(() -> SpikeTests.bodies(0));
        tests.add(() -> SpikeTests.bodies(0));
        tests.add(() -> SpikeTests.bodies(2));
        tests.add(() -> SpikeTests.bodies(-1));
        tests.add(SpikeTests::queries);
        tests.add(SpikeTests::character);
        tests.add(SpikeTests::triggerAndJoint);
        tests.add(() -> SpikeTests.contacts(0));
        tests.add(() -> SpikeTests.memory(SpikeDemo.nativeBytes));
    }

    @Override
    protected void update(float delta) {
        if (next < tests.size()) {
            if (++frames % 3 == 0) {   // draws the results in between
                runNext();
            }
            return;
        }
        if (heap == null) {
            showHeap();
        }
        heap.step();
        if (++steps == 900) {
            heap.close();
            heap = SpikeTests.heap(0);
            steps = 0;
        }
        heap.poses(poses);
        for (int i = 1; i <= SpikeTests.BODIES; i++) {
            Transform t = world().get(entities[i], Transform.class);
            int o = i * 7;
            t.position.set(poses[o], poses[o + 1], poses[o + 2]);
            t.rotation.set(poses[o + 3], poses[o + 4], poses[o + 5], poses[o + 6]);
        }
    }

    private void runNext() {
        String line;
        try {
            line = tests.get(next).get();
        } catch (RuntimeException | LinkageError e) {
            LOG.error("Test " + next + " failed", e);
            line = "Test " + next + " FAILED: " + e;
        }
        LOG.info(line);
        SpikeDemo.out.accept(line);
        results.append(line).append('\n');
        next++;
        if (next == tests.size()) {
            SpikeDemo.out.accept("DONE");
        }
        caption.setText(results + (next < tests.size() ? "..." : "DONE"));
    }

    private void showHeap() {
        heap = SpikeTests.heap(0);
        String[] models = {"model.box", "model.sphere", "model.capsule"};
        float[] scales = {0.6f, 0.6f, 0.5f};
        for (int i = 0; i <= SpikeTests.BODIES; i++) {
            float size = i == 0 ? 1f : scales[(i - 1) % 3];
            entities[i] = world().create();
            Transform t = world().add(entities[i], new Transform());
            t.scale.set(size, size, size);
            Model model = new Model();
            model.asset = i == 0 ? "model.ground" : models[(i - 1) % 3];
            world().add(entities[i], model);
        }
    }

    @Override
    protected void exit() {
        if (heap != null) {
            heap.close();
            heap = null;
        }
    }
}
