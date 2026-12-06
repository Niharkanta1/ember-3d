package dev.ember3d.demo.spike;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.ecs.Transform;

/** Spike S3-01: the test scene, seen by the world camera circling it once every {@link #ORBIT_SECONDS} seconds. */
final class SpikeScene extends Scene {

    static final float ORBIT_SECONDS = 40f;
    static final float ORBIT_RADIUS = 16f;
    static final float CAMERA_HEIGHT = 9f;

    private SpikeRenderSystem renderer;
    private float angle;

    @Override
    protected void enter(EngineContext context) {
        int entity = world().create();
        world().setName(entity, "spike-scene");
        world().add(entity, new Transform());
        renderer = new SpikeRenderSystem(world().family(Transform.class), context.renderer().camera());
        world().addSystem(renderer);
        aimCamera();
    }

    @Override
    protected void update(float delta) {
        angle = (angle + 360f * delta / ORBIT_SECONDS) % 360f;
        aimCamera();
    }

    @Override
    protected void exit() {
        renderer.dispose();
    }

    private void aimCamera() {
        PerspectiveCamera camera = context().renderer().camera();
        camera.position.set(MathUtils.sinDeg(angle) * ORBIT_RADIUS, CAMERA_HEIGHT,
                MathUtils.cosDeg(angle) * ORBIT_RADIUS);
        camera.up.set(Vector3.Y);
        camera.lookAt(0f, 0.5f, 0f);
    }
}
