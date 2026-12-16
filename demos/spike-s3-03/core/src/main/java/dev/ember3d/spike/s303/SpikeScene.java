package dev.ember3d.spike.s303;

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
import dev.ember3d.render.Outline;
import dev.ember3d.render.internal.GdxRenderer;

/** Spike S3-03 (throwaway): one dummy for the tests, 30 for the cost, then 6 that show the results. */
final class SpikeScene extends Scene {

    private static final Log LOG = Log.get("spike");

    private final StringBuilder results = new StringBuilder();
    private final int[] dummies = new int[SpikeAnimator.CROWD];
    private SpikeAnimator animator;
    private OrbitCamera orbit;
    private Label caption;
    private int made;
    private boolean shown;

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
        orbit = world().add(world().create(), new OrbitCamera());
        orbit.distance = 15f;
        orbit.pitch = 35f;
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
        animator = new SpikeAnimator(this::report);
        ((GdxRenderer) context.renderer()).setModelAnimator(animator);
        dummy();
    }

    private void report(String line) {
        LOG.info(line);
        SpikeDemo.out.accept(line);
        results.append(line).append('\n');
    }

    private void dummy() {
        int e = world().create();
        dummies[made] = e;
        Transform t = new Transform();
        t.scale.set(0.75f, 0.75f, 0.75f);
        t.teleport((made % 6 - 2.5f) * 1.6f, 0f, (made / 6 - 2f) * 1.6f);
        world().add(e, t);
        world().add(e, new Model("model.dummy"));
        world().add(e, new Outline()).width = 2.5f;
        made++;
    }

    @Override
    protected void update(float delta) {
        if (animator.tested) {
            while (made < dummies.length) {
                dummy();
            }
        }
        if (animator.showing && !shown) {
            shown = true;
            SpikeDemo.out.accept("DONE");
            for (int i = 0; i < dummies.length; i++) {
                world().get(dummies[i], Model.class).visible = i < SpikeAnimator.SHOW;
                if (i < SpikeAnimator.SHOW) {
                    world().get(dummies[i], Transform.class).teleport((i - 2.5f) * 1.5f, 0f, 0f);
                }
            }
            orbit.distance = 8f;
            orbit.pitch = 12f;
            orbit.yaw = 200f;
            results.setLength(0);
            results.append("walk | half walk, half run | run | run + shoot | the same by libGDX | dodge by its root");
        }
        caption.setText(results);
    }
}
