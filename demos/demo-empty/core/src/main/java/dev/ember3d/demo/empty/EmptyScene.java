package dev.ember3d.demo.empty;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import dev.ember3d.ecs.Transform;

/**
 * The empty 3D scene (F3-009): a reference grid at the origin, seen by the engine's world camera circling it once
 * every {@link #ORBIT_SECONDS} seconds. In dev mode the average frame time is logged every 5 seconds.
 */
final class EmptyScene extends Scene {

    static final float ORBIT_SECONDS = 30f;
    static final float ORBIT_RADIUS = 12f;
    static final float CAMERA_HEIGHT = 6f;

    private GridRenderSystem gridRenderer;
    private float angle;

    @Override
    protected void enter(EngineContext context) {
        int grid = world().create();
        world().setName(grid, "reference-grid");
        world().add(grid, new Transform());
        world().add(grid, new ReferenceGrid());
        gridRenderer = new GridRenderSystem(world().family(Transform.class, ReferenceGrid.class),
                context.renderer().camera(), context.config().devMode);
        world().addSystem(gridRenderer);
        aimCamera();
    }

    @Override
    protected void update(float delta) {
        angle = (angle + 360f * delta / ORBIT_SECONDS) % 360f;
        aimCamera();
    }

    @Override
    protected void exit() {
        gridRenderer.dispose();
    }

    private void aimCamera() {
        PerspectiveCamera camera = context().renderer().camera();
        camera.position.set(MathUtils.sinDeg(angle) * ORBIT_RADIUS, CAMERA_HEIGHT,
                MathUtils.cosDeg(angle) * ORBIT_RADIUS);
        camera.up.set(Vector3.Y);
        camera.lookAt(0f, 0f, 0f);
    }
}
