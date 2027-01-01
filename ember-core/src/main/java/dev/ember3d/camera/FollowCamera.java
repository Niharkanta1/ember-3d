package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;

/**
 * A camera behind a character (F3-066). The player turns it with {@link #lookAxis}, the caught mouse or a finger on the
 * right half of the screen; left alone, it swings behind the character by itself. Walls push it closer, so that they
 * never stand between it and the character. Put it on a camera entity and add a {@link FollowCameraSystem}.
 */
@PublicApi
public final class FollowCamera {

    /** Whose view it moves, 0 to 3, when its system was made with {@link SeatCameras} (F3-181). */
    public int seat;
    /** The entity to follow, at its interpolated world position; null keeps the camera where it is. */
    public EntityRef target;
    /**
     * From the target's position to the point looked at, in metres: Y up, Z ahead and X to the left as the camera sees
     * it. A little X looks over a shoulder.
     */
    public final Vector3 focusOffset = new Vector3(0f, 1.4f, 0f);
    /** From the point looked at to the camera, in metres, where nothing is in the way. */
    public float distance = 5f;
    /** {@link #distance}, or a zone's, is never less than this; a wall still brings the camera closer. */
    public float minDistance = 0.8f;
    /** Turn around Y, in degrees; 0 looks along +Z. Changed by the player and by the way back; not wrapped. */
    public float yaw;
    /** Angle of the view above the horizon, in degrees, between {@link #minPitch} and {@link #maxPitch}. */
    public float pitch = 15f;
    public float minPitch = -30f;
    public float maxPitch = 70f;
    /** Vertical field of view, in degrees. */
    public float fieldOfView = 60f;
    /** Easing of the point looked at, per second; 0 is instant. */
    public float smoothing = 12f;
    /** A 2D axis in {@code input.json} that turns the camera; null: only mouse and finger do, or the game. */
    public String lookAxis = "look";
    /** Degrees a second with the stick all the way. */
    public float lookSpeed = 160f;
    /** Degrees a pixel of the caught mouse or the finger; 0 ignores both. */
    public float dragSpeed = 0.2f;
    /** Up and down the other way round, with stick, mouse and finger. */
    public boolean invertPitch;
    /** Seconds without a turn by the player before the camera goes back behind a moving target. */
    public float returnDelay = 1.5f;
    /** Degrees a second at most on that way; 0: never by itself. */
    public float returnSpeed = 90f;
    /** Room around the camera, in metres. */
    public float probeRadius = 0.25f;
    /** The layers that the camera does not go through. */
    public int probeMask = ~0;
    /** Closer than this, in metres, the target's models are hidden instead of being shown from inside; 0: never. */
    public float hideCloser = 0.9f;
    /** Window pixels per snapped pixel (the pixelate effect's {@code pixelSize}); 0 turns snapping off. */
    public float pixelSnap;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;
    /**
     * The speed of what the target stands on, in metres a second, which is not its own: a ride does not turn the camera.
     * Written by the character kit, or the game.
     */
    public final Vector3 targetCarried = new Vector3();

    /** Written: the point looked at. */
    public final Vector3 focus = new Vector3();
    /** Written: metres from there to the camera. */
    public float actualDistance;
    /** Written: the camera keeps behind the target by itself, until the player turns it. */
    public boolean returning;

    // Runtime state of the system (not data).
    final ZoneBlend view = new ZoneBlend();
    final Vector3 lastAt = new Vector3();
    final Vector3 lastWanted = new Vector3();
    /** The models that this rig has hidden. */
    final Array<Model> hidden = new Array<>(false, 4);
    int followed = World.NONE;
    float idle = Float.MAX_VALUE;
    /** Metres that walls take from the distance. */
    float shortened;
    float turnSign = 1f;
    boolean warned;
    boolean noAxis;
}
