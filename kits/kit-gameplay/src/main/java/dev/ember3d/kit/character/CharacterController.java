package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * A character that walks on uneven ground, up slopes and steps, falls and rides platforms, for any camera (F3-064). It
 * moves through a {@link CharacterBackend}, so it also needs that backend's component: a {@code CapsuleBody} with
 * {@code PhysicsCharacters} (kit-physics), which also says how steep and how high it can walk. {@link CharacterMotor}
 * is the other one: for games on a flat plane without physics.
 *
 * <p>From data: {@code "CharacterController": { "speed": 5 }}. Input ({@link CharacterControls}), AI (through
 * {@code Intent}) or the game write where it wants to go; {@link CharacterControllerSystem} writes the state. A game's
 * own ability is a system before that one which reads the state and writes {@link #velocity}, or calls
 * {@link #takeMotion}; {@link Jump}, {@link WallMoves} and {@link LedgeGrab} are there already (F3-065). Metres, seconds, degrees; the entity's position is at the feet, +Z is its front.
 */
@PublicApi
public final class CharacterController {

    /** Metres per second along the ground at full {@code move}, also up and down slopes. */
    public float speed = 5f;
    /** On the ground, in m/s²; 0 changes the speed at once. */
    public float acceleration = 40f;
    /** When it wants to be slower, in m/s²; 0 stops at once. */
    public float deceleration = 50f;
    /** Steering while it falls, in m/s². */
    public float airAcceleration = 18f;
    /** The part of its speed it has left in water 0.6 m deep and deeper; in shallower water it is in between (F3-082). */
    public float wadeSlowdown = 0.5f;
    /** Degrees per second towards its way; 0 turns at once. */
    public float turnSpeed = 720f;
    /** In m/s². Games feel better with more than the 9.81 of the earth. */
    public float gravity = 25f;
    /** The fastest fall, in metres per second. */
    public float maxFall = 25f;
    /** Whether it keeps a platform's speed when it leaves it. */
    public boolean keepPlatformSpeed = true;

    /** Whether {@code Damaged} events push it by their knockback, in metres over the ground (F3-084). */
    public boolean takesKnockback = true;
    /** The share of that knockback taken, for heavy characters. */
    public float knockbackScale = 1f;
    /** How long such a push takes, in seconds. */
    public float knockbackSeconds = 0.15f;

    // ---- control, read every fixed step; an Intent on the entity writes them ----
    /** The wanted direction times the part of {@link #speed}, x and z; longer than 1 is shortened to 1. */
    public float moveX;
    public float moveZ;
    /** Where to face, x and z; zero faces the way it goes. */
    public float faceX;
    public float faceZ;

    // ---- state, written by CharacterControllerSystem ----
    /**
     * Metres per second, without what a platform adds. On the ground x and z are the speed along it and y is 0;
     * writing y above 0 leaves the ground.
     */
    public final Vector3 velocity = new Vector3();
    /** It stands on ground that is not too steep. */
    public boolean grounded;
    /** Seconds since it left the ground. */
    public float airTime;
    /** The entity it stands on or slides down, or {@link World#NONE}. */
    public int ground = World.NONE;
    public final Vector3 groundNormal = new Vector3(0f, 1f, 0f);
    /** The speed of the platform it stands on, or the part it kept when it left one; m/s. */
    public final Vector3 platformVelocity = new Vector3();
    /** The entity of a wall it touches, or {@link World#NONE}. */
    public int wall = World.NONE;
    /** Out of the wall; zero without one. */
    public final Vector3 wallNormal = new Vector3();
    /** Degrees around Y, 0 = +Z, 90 = +X; also the Transform's rotation. */
    public float yaw;

    final Vector3 added = new Vector3();
    /** Knockback that goes on, in m/s, and its seconds left. */
    float pushX;
    float pushZ;
    float pushLeft;
    final Vector3 taken = new Vector3();
    float takenTurn;
    boolean takes;
    boolean started;
    boolean crushed;
    boolean refused;

    // ---- for the abilities (F3-065) ----
    /** Asked for since the last step, by {@link CharacterControlsSystem}, when there is no {@code Intent}. */
    boolean jumpAsked;
    boolean jumpHeld;
    boolean dropAsked;
    /** The stick in a side view, up or down. */
    float stickY;
    /** Seconds since jump was last asked for and not used. */
    float sincePress = Float.MAX_VALUE;
    /** It walked off the ground, or let go of a ledge, and has not jumped since. */
    boolean coyote;
    boolean leftLedge;
    /** {@link #moveX} and {@link #moveZ} as the step uses them. */
    float wantX;
    float wantZ;
    /** Gravity on the way down, and the fastest fall, in this step. */
    float fallGravity = 1f;
    float slowest = Float.MAX_VALUE;
    /** Held by a ledge in this step: the way to go in the world instead of walking. */
    boolean held;
    final Vector3 heldMotion = new Vector3();
    float heldYaw;
    int heldBy = World.NONE;
    /** Where up on the stick goes, and where the stick pointed, while the camera swings by itself (F3-066). */
    boolean keepsWay;
    float wayX;
    float wayZ;
    float stickAtX;
    float stickAtY;
    /** It stands on top of a ledge after this step. */
    boolean climbed;

    /**
     * Moves the character by this many metres in the world in the next step, on top of walking; walls and ground still
     * count. For wind and knockback: call it every step as long as it lasts.
     */
    public void addMotion(float x, float y, float z) {
        added.add(x, y, z);
    }

    /** Pushes the character by so many metres over {@link #knockbackSeconds}, on top of walking. Pushes add up. */
    public void knockback(float x, float z) {
        if (x == 0f && z == 0f) {
            return;
        }
        float seconds = Math.max(knockbackSeconds, 1e-3f);
        pushX = (pushX * pushLeft + x) / seconds;
        pushZ = (pushZ * pushLeft + z) / seconds;
        pushLeft = seconds;
    }

    /**
     * Moves the character in the next step by this many metres in its own space (+Z is forward) and turns it by so many
     * degrees, instead of walking and falling: root motion, climbing. Walls and ground still count. Several calls in a
     * step add up.
     */
    public void takeMotion(float x, float y, float z, float turn) {
        takes = true;
        taken.add(x, y, z);
        takenTurn += turn;
    }
}
