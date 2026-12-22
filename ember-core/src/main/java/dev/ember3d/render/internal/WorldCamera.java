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
        float halfHeight = flatHeight / 2f;
        float halfWidth = halfHeight * viewportWidth / viewportHeight;
        // Also what is behind the camera: a view from the front shows the whole level, wherever the camera stands.
        projection.setToOrtho(-halfWidth, halfWidth, -halfHeight, halfHeight, -far, far);
        view.setToLookAt(position, tmp.set(position).add(direction), up);
        combined.set(projection).mul(view);
        if (updateFrustum) {
            invProjectionView.set(combined).inv();
            frustum.update(invProjectionView);
        }
    }
}
