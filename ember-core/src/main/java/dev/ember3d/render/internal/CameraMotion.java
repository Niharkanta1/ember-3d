package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;

/** How the camera moved since the last frame, for motion blur (F3-158). */
final class CameraMotion {

    /** Faster than this (metres a second), or a turn beyond this cosine in one frame, is a cut. */
    private static final float FASTEST = 250f;
    private static final float WIDEST_TURN = 0.85f;
    /** The most sixtieths of a second a frame's movement is stretched to. */
    private static final float LONGEST = 4f;

    /** From places in this frame's picture to those in the last one's, both from -1 to 1. */
    final Matrix4 back = new Matrix4();
    /** A sixtieth of a second divided by the frame's length; 0 for no blur. */
    float shutter;

    private final Matrix4 last = new Matrix4();
    private final Vector3 lastPlace = new Vector3();
    private final Vector3 lastWay = new Vector3();
    private boolean seen;
    private final Matrix4 now = new Matrix4();
    private final Matrix4 moved = new Matrix4();

    void follow(Camera camera, float delta) {
        // Without the camera's place: far from the middle of the world the numbers would be too coarse.
        now.set(camera.view);
        now.val[Matrix4.M03] = 0f;
        now.val[Matrix4.M13] = 0f;
        now.val[Matrix4.M23] = 0f;
        now.mulLeft(camera.projection);
        shutter = 0f;
        if (seen && delta > 0f && camera.position.dst(lastPlace) <= FASTEST * delta
                && camera.direction.dot(lastWay) >= WIDEST_TURN) {
            moved.setToTranslation(camera.position.x - lastPlace.x, camera.position.y - lastPlace.y,
                    camera.position.z - lastPlace.z);
            back.set(now).inv();
            back.mulLeft(moved).mulLeft(last);
            shutter = Math.min(LONGEST, 1f / 60f / delta);
        }
        last.set(now);
        lastPlace.set(camera.position);
        lastWay.set(camera.direction);
        seen = true;
    }
}
