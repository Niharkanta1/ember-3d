package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;

/** The world camera, which can also draw without perspective (F3-107): {@code Renderer.setFlatView}. */
final class WorldCamera extends PerspectiveCamera {

    /** Metres from the lower to the upper edge of the view; 0 for perspective. */
    float flatHeight;
    private final Vector3 tmp = new Vector3();

    WorldCamera(float fieldOfView) {
        super(fieldOfView, 1f, 1f);
    }

    @Override
    public void update(boolean updateFrustum) {
        if (!(flatHeight > 0f)) {
            super.update(updateFrustum);
            return;
        }
        flatten(this, flatHeight, tmp);
    }

    /** Works out a camera's matrices without perspective, {@code flatHeight} metres high. */
    static void flatten(PerspectiveCamera camera, float flatHeight, Vector3 tmp) {
        float halfHeight = flatHeight / 2f;
        float halfWidth = halfHeight * camera.viewportWidth / camera.viewportHeight;
        // Also what is behind the camera: a view from the front shows the whole level, wherever the camera stands.
        camera.projection.setToOrtho(-halfWidth, halfWidth, -halfHeight, halfHeight, -camera.far, camera.far);
        camera.view.setToLookAt(camera.position, tmp.set(camera.position).add(camera.direction), camera.up);
        camera.combined.set(camera.projection).mul(camera.view);
        camera.invProjectionView.set(camera.combined).inv();
        camera.frustum.update(camera.invProjectionView);
    }
}
