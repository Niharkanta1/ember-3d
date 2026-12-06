package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/**
 * A camera circling a target or a point (F3-019), for viewers, editors and showcases. With {@link #pointerInput} a
 * one-finger or mouse drag turns it, a two-finger pinch or the mouse wheel zooms, and {@link #autoRotate} turns it
 * while nobody touches it. Put it on a camera entity and add an {@link OrbitCameraSystem}. {@link #yaw},
 * {@link #pitch} and {@link #distance} are the desired values; the camera eases towards them.
 */
@PublicApi
public final class OrbitCamera {

    /** The entity to circle, at its interpolated world position; null circles {@link #focus}. */
    public EntityRef target;
    /** Added to the target's position. */
    public final Vector3 focusOffset = new Vector3();
    /** The point circled: written every frame while there is a target; set it when there is none. */
    public final Vector3 focus = new Vector3();
    /** Turn around Y, in degrees; 0 looks along +Z. Not wrapped. */
    public float yaw = 0f;
    /** Angle of the view above the horizon, in degrees, kept inside {@link #minPitch}..{@link #maxPitch}. */
    public float pitch = 30f;
    /** Distance from the focus to the eye, in metres, kept inside {@link #minDistance}..{@link #maxDistance}. */
    public float distance = 12f;
    public float minPitch = 5f;
    public float maxPitch = 85f;
    public float minDistance = 2f;
    public float maxDistance = 60f;
    /** Vertical field of view, in degrees. */
    public float fieldOfView = 50f;
    /** Easing towards the desired yaw, pitch and distance, per second; 0 is instant. */
    public float smoothing = 12f;
    /** Whether drag, pinch and wheel move this camera. */
    public boolean pointerInput = true;
    /** Degrees turned per window pixel dragged. */
    public float dragDegreesPerPixel = 0.3f;
    /** Distance factor per mouse-wheel step. */
    public float wheelZoom = 1.15f;
    /** Turn speed while nobody touches the camera, in degrees per second; 0 for none. */
    public float autoRotate = 0f;
    /** Seconds after the last input before auto-rotation resumes. */
    public float autoRotatePause = 3f;
    /** Window pixels per snapped pixel (the pixelate effect's {@code pixelSize}); 0 turns snapping off. */
    public float pixelSnap = 0f;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;

    // Runtime state of the system (not data).
    float currentYaw;
    float currentPitch;
    float currentDistance;
    float idle = Float.MAX_VALUE;
    float lastPinch;
    boolean started;
}
