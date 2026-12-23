package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;

/**
 * Sees the near layer (F3-128): from where the main camera is, with a field of view of its own, and with all depths
 * pressed into the front of the range, so that hands and weapons are before the world without clearing its depth.
 */
final class NearCamera extends PerspectiveCamera {

    /** The part of the depth range it uses: what the main camera has there is within a centimetre of its near plane. */
    private static final float PART = 0.1f;
    private static final float NEAR = 0.05f;
    private static final float FAR = 5f;

    private final Matrix4 press = new Matrix4();

    NearCamera() {
        near = NEAR;
        far = FAR;
        // z' = PART * z - (1 - PART) * w
        press.val[Matrix4.M22] = PART;
        press.val[Matrix4.M23] = PART - 1f;
    }

    void follow(PerspectiveCamera main, float fieldOfView) {
        position.set(main.position);
        direction.set(main.direction);
        up.set(main.up);
        viewportWidth = main.viewportWidth;
        viewportHeight = main.viewportHeight;
        this.fieldOfView = fieldOfView;
        update();
    }

    @Override
    public void update(boolean updateFrustum) {
        super.update(updateFrustum);
        if (press != null) {
            projection.mulLeft(press);
            combined.mulLeft(press);
        }
    }

    @Override
    public void update() {
        update(true);
    }
}
