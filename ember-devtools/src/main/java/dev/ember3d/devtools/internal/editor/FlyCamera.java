package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;

/**
 * The editor's camera (F3-055): look, fly, pan, zoom and frame. It reads no input itself. Yaw 0 looks along -Z (away
 * from a top-down game's camera) and grows to the right; pitch is up from the horizon; degrees and metres.
 */
final class FlyCamera {

    static final float MAX_PITCH = 89f;
    static final float MIN_DISTANCE = 0.5f;
    static final float MAX_DISTANCE = 500f;

    final Vector3 position = new Vector3(0f, 12f, 12f);
    float yaw;
    float pitch = -45f;
    /** Distance to the point in view: what zooming moves towards, and how fast panning is. */
    float distance = 17f;

    private final Vector3 forward = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();

    /** Takes over another camera's place and direction. */
    void set(FlyCamera other) {
        position.set(other.position);
        yaw = other.yaw;
        pitch = other.pitch;
        distance = other.distance;
    }

    /** Turns the view. */
    void look(float yawDegrees, float pitchDegrees) {
        yaw = (yaw + yawDegrees) % 360f;
        pitch = MathUtils.clamp(pitch + pitchDegrees, -MAX_PITCH, MAX_PITCH);
    }

    /** Moves by metres: to the right, straight up, and along the view. */
    void fly(float rightMetres, float upMetres, float forwardMetres) {
        axes();
        position.mulAdd(right, rightMetres).add(0f, upMetres, 0f).mulAdd(forward, forwardMetres);
    }

    /** Slides in the picture plane by a fraction of the window's height, so the point in view follows the mouse. */
    void pan(float rightFraction, float upFraction, float fieldOfView) {
        axes();
        float height = 2f * distance * (float) Math.tan(fieldOfView * MathUtils.degreesToRadians / 2f);
        position.mulAdd(right, rightFraction * height).mulAdd(up, upFraction * height);
    }

    /** Moves towards the point in view; each step covers a sixth of the way. Negative steps move away. */
    void zoom(float steps) {
        axes();
        float next = MathUtils.clamp(distance * (float) Math.pow(5.0 / 6.0, steps), MIN_DISTANCE, MAX_DISTANCE);
        position.mulAdd(forward, distance - next);
        distance = next;
    }

    /** Keeps the direction and moves so that the box fills the view. */
    void frame(BoundingBox box, float fieldOfView, float aspect) {
        Vector3 centre = box.getCenter(new Vector3());
        float radius = Math.max(0.5f, box.getDimensions(new Vector3()).len() / 2f);
        double half = Math.toRadians(fieldOfView) / 2.0;
        double narrow = Math.min(half, Math.atan(Math.tan(half) * aspect));
        distance = MathUtils.clamp((float) (radius / Math.sin(narrow)), MIN_DISTANCE, MAX_DISTANCE);
        axes();
        position.set(centre).mulAdd(forward, -distance);
    }

    /** The point in view. */
    Vector3 focus(Vector3 out) {
        axes();
        return out.set(position).mulAdd(forward, distance);
    }

    void applyTo(PerspectiveCamera camera) {
        axes();
        camera.position.set(position);
        camera.direction.set(forward);
        camera.up.set(up);
    }

    private void axes() {
        float cos = MathUtils.cosDeg(pitch);
        forward.set(MathUtils.sinDeg(yaw) * cos, MathUtils.sinDeg(pitch), -MathUtils.cosDeg(yaw) * cos).nor();
        right.set(MathUtils.cosDeg(yaw), 0f, MathUtils.sinDeg(yaw)).nor();
        up.set(right).crs(forward).nor();
    }
}
