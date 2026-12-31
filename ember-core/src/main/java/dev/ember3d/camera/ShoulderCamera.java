package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;

/**
 * Looks over a character's shoulder (F3-161), farther away while it runs and nearer while it aims. The middle of the
 * picture is the cross: {@link #point} says what it points at. The player turns the camera as a
 * {@link FirstPersonCamera}. Walls push it closer, and the character fades when it is too close. Put it on a camera entity
 * and add a {@link ShoulderCameraSystem}.
 *
 * <p>Degrees, metres, seconds. {@link #pitch} is <b>up</b> when positive.
 */
@PublicApi
public final class ShoulderCamera {

    /** Whose view it moves, 0 to 3, when its system was made with {@link SeatCameras} (F3-181). */
    public int seat;
    /** Whose shoulder; null keeps the camera where it is. */
    public EntityRef target;
    /** Where the camera is beside the target's feet, not aiming: x to the {@link #side}, y up, z behind. */
    public final Vector3 free = new Vector3(0.5f, 1.6f, 3.2f);
    /** The same while it aims. */
    public final Vector3 aiming = new Vector3(0.6f, 1.55f, 1.5f);
    /** From 0, free, to 1, aiming; by the game, which also eases it. */
    public float aim;
    /** The shoulder that is looked over: 1 right, -1 left. */
    public int side = 1;
    /** Seconds to change the shoulder. */
    public float sideSeconds = 0.25f;
    /** Turn around Y; 0 looks along +Z. Not wrapped. */
    public float yaw;
    /** Up is positive. */
    public float pitch;
    public float minPitch = -70f;
    public float maxPitch = 60f;
    /** Vertical field of view, not aiming. */
    public float fieldOfView = 60f;
    public float aimFieldOfView = 45f;
    /** A 2D axis in {@code input.json}; null: only mouse and finger turn it, or the game. */
    public String lookAxis = "look";
    /** Degrees a second with the stick all the way. Less with a narrower view, so that it feels the same. */
    public float lookSpeed = 170f;
    /** The share of {@link #lookSpeed} that is left: aim help for the stick; by the game. The mouse does not have it. */
    public float lookShare = 1f;
    /** Degrees a pixel of the caught mouse or the finger; 0 ignores both. */
    public float dragSpeed = 0.12f;
    public boolean invertPitch;
    /** How fast the camera comes after a step of a stair, per second; 0 is at once. */
    public float stepSmoothing = 12f;
    /** How fast a {@link #kick} comes back, per second. */
    public float kickReturn = 8f;
    /** The share of a kick that comes back by itself, 0 to 1. */
    public float kickReturnShare = 0.7f;
    /** Room around the camera, in metres. */
    public float probeRadius = 0.2f;
    /** The layers that the camera does not go through. */
    public int probeMask = ~0;
    /** The layers that the cross can point at. */
    public int pointMask = ~0;
    /** How far the cross reaches; without anything in the way it points at the place so far away. */
    public float reach = 200f;
    /** The camera is so near to the target's middle, in metres, when the target begins to fade, and when it is gone. */
    public float fadeFrom = 1.1f;
    public float fadeTo = 0.6f;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;

    /** How much lower the target is now, in metres, by crouching. Written by the character kit, or the game. */
    public float lowered;

    /** Written: the place beside the target that the camera looks past. */
    public final Vector3 shoulder = new Vector3();
    /** Written: where the camera is, and the way it looks. */
    public final Vector3 eye = new Vector3();
    public final Vector3 ahead = new Vector3(0f, 0f, 1f);
    /** Written: the share of the target that is drawn. */
    public float shown = 1f;

    // Runtime state of the system (not data).
    final Vector3 pointed = new Vector3();
    boolean pointsAt;
    final Vector3 lastAt = new Vector3();
    int followed = World.NONE;
    float behind;
    /** -1 to 1, on the way from shoulder to shoulder. */
    float sideNow = 1f;
    boolean started;
    /** Metres that walls take from the way to the side and from the way back. */
    float sideShort;
    float backShort;
    float kickPitch;
    float kickYaw;
    /** The models that this rig fades. */
    final Array<Model> faded = new Array<>(false, 4);
    boolean warned;
    boolean noAxis;

    /** Turns the view by so many degrees, up and to the right: a shot. {@link #kickReturnShare} of it comes back. */
    public void kick(float up, float right) {
        pitch += up;
        yaw -= right;   // yaw 0 looks along +Z: right is -X
        kickPitch += up * kickReturnShare;
        kickYaw -= right * kickReturnShare;
    }

    /**
     * Writes the place in the world that the cross points at, as of the last frame.
     *
     * @return false if there is nothing within {@link #reach}
     */
    public boolean point(Vector3 out) {
        out.set(pointed);
        return pointsAt;
    }
}
