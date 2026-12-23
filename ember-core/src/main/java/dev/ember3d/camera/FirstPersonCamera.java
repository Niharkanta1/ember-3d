package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;

/**
 * Looks through a character's eyes (F3-127). The player turns it with {@link #lookAxis}, the caught mouse or a finger
 * on the right half of the screen. Put it on a camera entity and add a {@link FirstPersonCameraSystem}; a character
 * with {@code CharacterControls} then walks where it looks and faces that way.
 *
 * <p>Degrees, metres, seconds. {@link #pitch} is <b>up</b> when positive, unlike {@link FollowCamera#pitch}, which is
 * how high that camera stands.
 */
@PublicApi
public final class FirstPersonCamera {

    /** Whose eyes; null keeps the camera where it is. */
    public EntityRef target;
    /** The eyes above the target's feet. */
    public float eyeHeight = 1.6f;
    /** Turn around Y; 0 looks along +Z. Not wrapped. */
    public float yaw;
    /** Up is positive. */
    public float pitch;
    public float minPitch = -85f;
    public float maxPitch = 85f;
    /** Vertical field of view. */
    public float fieldOfView = 70f;
    /** The same at {@link #zoom} 1. */
    public float zoomFieldOfView = 45f;
    /** From 0 to 1, by the game: aiming. Looking gets slower with it, so that it feels the same on the screen. */
    public float zoom;
    /** A 2D axis in {@code input.json}; null: only mouse and finger turn it, or the game. */
    public String lookAxis = "look";
    /** Degrees a second with the stick all the way. */
    public float lookSpeed = 200f;
    /** Degrees a pixel of the caught mouse or the finger; 0 ignores both. */
    public float dragSpeed = 0.12f;
    public boolean invertPitch;
    /** How fast the eyes come after a step of a stair, per second; 0 is at once. */
    public float stepSmoothing = 12f;
    /** How fast a {@link #kick} comes back, per second. */
    public float kickReturn = 8f;
    /** The share of a kick that comes back by itself, 0 to 1; the rest is the player's to pull down. */
    public float kickReturnShare = 0.7f;
    /** The character kit turns the target where the camera looks. */
    public boolean faceTarget = true;
    /**
     * The render layer that the target's models are put into, so that the main view leaves them out; their shadows and
     * other views keep them. -1 leaves them in the picture. The system takes the layer from the view's mask.
     */
    public int hiddenLayer = 31;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;

    /** How much lower the eyes are now, in metres, by crouching. Written by the character kit, or the game. */
    public float lowered;
    /** Whether the target stands on ground: only then steps are eased. Written by the character kit, or the game. */
    public boolean targetGrounded;
    /** The speed of what the target stands on, m/s. Written by the character kit, or the game. */
    public final Vector3 targetCarried = new Vector3();

    /** Written: where the eyes are. */
    public final Vector3 eye = new Vector3();

    // Runtime state of the system (not data).
    final Vector3 lastAt = new Vector3();
    int followed = World.NONE;
    /** Metres that the picture is still behind after steps; below 0 when it went up. */
    float behind;
    float behindSpeed;
    /** What of the kicks is still to come back. */
    float kickPitch;
    float kickYaw;
    /** The target's models and the layers they had. */
    final Array<Model> hidden = new Array<>(false, 4);
    final IntArray layers = new IntArray();
    boolean warned;
    boolean noAxis;

    /** Turns the view by so many degrees, up and to the right: a shot. {@link #kickReturnShare} of it comes back. */
    public void kick(float up, float right) {
        pitch += up;
        yaw -= right;   // yaw 0 looks along +Z: right is -X
        kickPitch += up * kickReturnShare;
        kickYaw -= right * kickReturnShare;
    }

    /** From the eyes along the view as they are now, kicks included; both are written. */
    public void aim(Vector3 outEye, Vector3 outDirection) {
        outEye.set(eye);
        CameraPose.direction(yaw, -pitch, outDirection);
    }
}
