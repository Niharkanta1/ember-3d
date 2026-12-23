package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;

/**
 * Writes a rig's pose into a {@link PerspectiveCamera} (F3-019): the eye {@code distance} metres from the focus,
 * {@code pitch} degrees above the horizon and turned {@code yaw} degrees around Y (yaw 0 looks along +Z); then the pixel
 * snap and the shake. One per system; holds the scratch vectors so placing allocates nothing.
 */
final class CameraPose {

    static final float MIN_PITCH = -89f;
    static final float MAX_PITCH = 89f;
    static final float MIN_DISTANCE = 0.01f;
    static final float MIN_FOV = 1f;
    static final float MAX_FOV = 170f;

    private final Vector3 direction = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 eye = new Vector3();

    /**
     * Aims {@code camera}. {@code focus} is moved by the pixel snap when {@code pixelSnap > 0} (pass a copy).
     * {@code shake} may be null.
     */
    void place(PerspectiveCamera camera, Vector3 focus, float yaw, float pitch, float distance, float fieldOfView,
            float pixelSnap, CameraShake shake) {
        direction(yaw, pitch, direction);
        right.set(direction).crs(Vector3.Y).nor();     // yaw 0 looks along +Z: right is -X
        up.set(right).crs(direction).nor();
        if (pixelSnap > 0f && camera.viewportHeight > 0f) {
            float step = 2f * distance * (float) Math.tan(Math.toRadians(fieldOfView) / 2.0) * pixelSnap
                    / camera.viewportHeight;
            if (step > 0f) {
                float r = focus.dot(right);
                float u = focus.dot(up);
                float dr = Math.round(r / step) * step - r;
                float du = Math.round(u / step) * step - u;
                focus.mulAdd(right, dr).mulAdd(up, du);
            }
        }
        eye.set(focus).mulAdd(direction, -distance);
        camera.up.set(up);
        if (shake != null && shake.strength() > 0f) {
            float s = shake.strength();
            eye.mulAdd(right, shake.maxOffset * s * shake.noiseX()).mulAdd(up, shake.maxOffset * s * shake.noiseY());
            camera.up.rotate(direction, shake.maxRoll * s * shake.noiseRoll());
        }
        camera.position.set(eye);
        camera.direction.set(direction);
        camera.fieldOfView = fieldOfView;
        camera.update();
    }

    /** The way that a camera looks: {@code pitch} below 0 is up. */
    static Vector3 direction(float yaw, float pitch, Vector3 out) {
        float cosPitch = MathUtils.cosDeg(pitch);
        return out.set(MathUtils.sinDeg(yaw) * cosPitch, -MathUtils.sinDeg(pitch), MathUtils.cosDeg(yaw) * cosPitch)
                .nor();
    }

    /** The view direction of the last {@link #place} call. */
    Vector3 direction() {
        return direction;
    }

    /** The camera's right axis of the last {@link #place} call. */
    Vector3 right() {
        return right;
    }

    /** The camera's up axis (before roll) of the last {@link #place} call. */
    Vector3 up() {
        return up;
    }

    /**
     * Moves {@code value} after a target that went from {@code before} to {@code now} in this frame, easing with a rate
     * per second. Unlike {@link #blend} alone, uneven frames do not shake a target that moves steadily.
     */
    static void follow(Vector3 value, Vector3 before, Vector3 now, float rate, float delta) {
        if (rate <= 0f || !(delta > 0f)) {
            value.set(now);
            return;
        }
        float keep = (float) Math.exp(-rate * delta);
        float lag = 1f / (rate * delta);
        value.set(follow(value.x, before.x, now.x, keep, lag), follow(value.y, before.y, now.y, keep, lag),
                follow(value.z, before.z, now.z, keep, lag));
    }

    private static float follow(float value, float before, float now, float keep, float lag) {
        float behind = (now - before) * lag;   // how far it stays behind a target of this speed
        return now - behind + (value - before + behind) * keep;
    }

    /** An angle in degrees as -180 to 180. */
    static float wrap(float degrees) {
        float turned = degrees % 360f;
        return turned > 180f ? turned - 360f : turned <= -180f ? turned + 360f : turned;
    }

    /** Exponential easing factor for a rate per second: frame-rate independent; rate 0 means instant. */
    static float blend(float rate, float delta) {
        if (rate <= 0f) {
            return 1f;
        }
        return 1f - (float) Math.exp(-rate * delta);
    }
}
