package dev.ember3d.camera;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/**
 * A camera looking down at a target at a fixed angle (F3-019): follows it with a dead zone and smoothing, looks ahead
 * where it moves or aims, and keeps its focus inside bounds. Put it on a camera entity and add a
 * {@link TopDownCameraSystem}. Metres, seconds, degrees; yaw 0 looks along +Z.
 */
@PublicApi
public final class TopDownCamera {

    /** Whose view it moves, 0 to 3, when its system was made with {@link SeatCameras} (F3-181). */
    public int seat;
    /** The entity to follow, at its interpolated world position; null leaves {@link #focus} to the game. */
    public EntityRef target;
    /** Added to the target's position (aim at a character's chest with y = 1). */
    public final Vector3 focusOffset = new Vector3();
    /** Distance from the focus to the eye. */
    public float distance = 14f;
    /** Angle of the view above the horizon, 5 to 89 degrees (90 would look straight down). */
    public float pitch = 55f;
    /** Turn around Y; 0 looks along +Z. */
    public float yaw = 0f;
    /** Vertical field of view, in degrees. */
    public float fieldOfView = 50f;
    /** Area around the focus the target moves in without moving the camera: x along world X, y along world Z. */
    public final Vector2 deadZone = new Vector2();
    /** Easing towards the target, per second; 0 follows instantly. */
    public float smoothing = 8f;
    /** How far ahead the camera looks at full speed, in metres; 0 turns look-ahead off. */
    public float lookAhead = 0f;
    /** Target speed, in metres per second, that gives the full look-ahead. */
    public float lookAheadSpeed = 6f;
    /** Easing of the look-ahead, per second; 0 is instant. */
    public float lookAheadSmoothing = 3f;
    /** An XZ direction to look ahead along instead of the movement (a twin-stick aim); zero to follow movement. */
    public final Vector3 aim = new Vector3();
    /** Limits for the focus: {@code x}, {@code y} are world X and Z; null for none. */
    public Rectangle bounds;
    /** Window pixels per snapped pixel (the pixelate effect's {@code pixelSize}); 0 turns snapping off. */
    public float pixelSnap = 0f;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;
    /** The point the camera looks at: written every frame while there is a target; set it to place the camera. */
    public final Vector3 focus = new Vector3();

    // Runtime state of the system (not data).
    final Vector3 base = new Vector3();
    final Vector3 lastTarget = new Vector3();
    final Vector3 velocity = new Vector3();
    final Vector3 lookAheadOffset = new Vector3();
    boolean following;
    boolean warned;
}
