package dev.ember3d.camera;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * A camera that moves freely over a map (F3-144), for strategy games and builders. It looks at {@link #focus} on the
 * ground; {@link #zoom} decides distance and pitch together: flat when near, steep when far. Put it on a camera entity
 * and add a {@link StrategyCameraSystem}. The game writes {@link #move} and {@link #turn} from its keys; the wheel, two
 * fingers and the screen's edge work by themselves.
 */
@PublicApi
public final class StrategyCamera {

    /** The point on the ground in the middle of the picture. */
    public final Vector3 focus = new Vector3();
    /** 0 is near, 1 is far; the camera eases towards it. */
    public float zoom = 0.5f;
    /** Turn around Y, in degrees; 0 looks along +Z. The camera eases towards it. */
    public float yaw;
    /** Metres from the focus to the eye at zoom 0. */
    public float nearDistance = 10f;
    /** Metres from the focus to the eye at zoom 1. */
    public float farDistance = 45f;
    /** Degrees above the horizon at zoom 0. */
    public float nearPitch = 40f;
    /** Degrees above the horizon at zoom 1. */
    public float farPitch = 65f;
    /** Vertical field of view, in degrees. */
    public float fieldOfView = 45f;
    /** Where the focus may be: x and z of a corner, width along X, height along Z; null for everywhere. */
    public Rectangle bounds;
    /** Wanted movement, -1 to 1 each: x to the right, y into the picture. The game writes it each frame. */
    public final Vector2 move = new Vector2();
    /** Wanted turning, -1 to 1, 1 to the left. The game writes it each frame. */
    public float turn;
    /** Metres a second at full {@link #move}, for each metre of distance: far away it moves faster. */
    public float moveSpeed = 0.9f;
    /** Degrees a second at full {@link #turn}. */
    public float turnSpeed = 110f;
    /** Easing of movement, zoom and turning, per second; 0 is instant. */
    public float smoothing = 12f;
    /** Zoom for each step of the mouse wheel. */
    public float wheelZoom = 0.08f;
    /** Whether wheel and two fingers move this camera. */
    public boolean pointerInput = true;
    /** Whether {@link #turn} and two fingers may turn it. */
    public boolean turnable = true;
    /** Whether one finger, or the left mouse button, drags the ground too. */
    public boolean fingerDrag;
    /** An input action that drags the ground with the mouse while it is held, such as one on the middle button. */
    public String dragAction;
    /** Whether the mouse at the screen's edge moves the camera; never on Android. */
    public boolean screenEdge = true;
    /** Width of that edge, in window pixels. */
    public float edgePixels = 8f;
    /** The eye stays this many metres above the ground below it. */
    public float clearance = 1.5f;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;

    // Runtime state of the system (not data).
    final Vector2 velocity = new Vector2();
    float currentZoom;
    float currentYaw;
    boolean started;
    boolean jumped;
    final Vector2 glideFrom = new Vector2();
    final Vector2 glideTo = new Vector2();
    float glideTime;
    float glideLength;
    /** The ground point {@code grab} is kept under the window point {@code grabX}, {@code grabY}. */
    int grabbing;
    final Vector3 grab = new Vector3();
    float grabX;
    float grabY;

    /** Looks at another place at once. */
    public void jumpTo(float x, float z) {
        focus.x = x;
        focus.z = z;
        glideLength = 0f;
        velocity.setZero();
        grabbing = 0;
        jumped = true;
    }

    /** Moves there in {@code seconds} of real time; the player's own movement ends it. */
    public void glideTo(float x, float z, float seconds) {
        if (!(seconds > 0f)) {
            jumpTo(x, z);
            return;
        }
        glideFrom.set(focus.x, focus.z);
        glideTo.set(x, z);
        glideTime = 0f;
        glideLength = seconds;
        velocity.setZero();
        grabbing = 0;
    }

    /** Whether a {@link #glideTo} is under way. */
    public boolean gliding() {
        return glideLength > 0f;
    }
}
