package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.animation.LimbIk;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/**
 * Turns a character's upper body to where it aims (F3-161), beside a {@link CharacterController} and an
 * {@code Animator}, a component; {@link AimBodySystem} does it. The back turns and bends, the feet step round when the
 * aim is more than {@link #mostTurn} to the side, and the legs go on running where they go. With a {@link #weapon} the
 * arms hold it with both hands: at the shoulder and along the aim while aiming, and before the chest or as the clip has it
 * else.
 *
 * <p>Degrees, metres. {@link #yaw} is as for cameras: 0 is +Z; {@link #pitch} is up when positive.
 */
@PublicApi
public final class AimBody {

    /** Where it aims; by the game each frame, or by a {@code ShoulderCamera} on this character. */
    public float yaw;
    public float pitch;
    /** From 0, as the clips have it, to 1, aiming; by the game, which also eases it. */
    public float aim;
    /** The shoulder that the weapon is held at: 1 right, -1 left; as the camera's over the shoulder. */
    public int side = 1;
    /** How far it leans to its right, in degrees, below 0 to its left: out of cover (F3-162). */
    public float lean;
    /** So far the upper body turns against the feet before they step round. */
    public float mostTurn = 70f;
    /** The bones of the back that share the turn, from the lowest up. */
    public String[] back = {"spine", "chest"};
    /** The share of its speed that it has going sideways and backwards while it aims. */
    public float asideShare = 0.85f;
    public float backwardsShare = 0.6f;

    // ---- the weapon ----
    /** A weapon with a {@code BoneAttachment} on a bone of the right hand, whose front is +Z; null: none. */
    public EntityRef weapon;
    /** In the weapon's own space, where the second hand holds it. */
    public final Vector3 second = new Vector3(0f, 0f, 0.3f);
    /** How that hand is turned against the weapon. */
    public final Quaternion secondTurn = new Quaternion();
    /** Where the weapon's origin is while aiming, from the {@link #eye}: x to the right, y up, z ahead. */
    public final Vector3 hold = new Vector3(0.14f, -0.16f, 0.3f);
    /** The place in the character's own space, above its feet, that {@link #hold} is measured from. */
    public final Vector3 eye = new Vector3(0f, 1.5f, 0f);
    /**
     * Whether both hands keep it before the chest while it does not aim, else it hangs in the clip's right hand and the
     * second hand reaches for it as far as it can.
     */
    public boolean carries;
    /** Where the weapon's origin is then, from the highest bone of {@link #back}: x to the right, y up, z ahead. */
    public final Vector3 carry = new Vector3(0.12f, -0.05f, 0.25f);
    /** How it is turned then, in degrees: up, and to the left. */
    public float carryUp = -30f;
    public float carryLeft = 35f;
    /** From 1 to 0, how firmly the second hand holds it; lower it while a clip reloads. */
    public float grip = 1f;
    /** How far a shot pushes the weapon back, in metres, and turns it up, in degrees; see {@link #kick}. */
    public float kickBack = 0.05f;
    public float kickUp = 3f;
    /** The arms: upper bone, lower bone, hand. */
    public String[] rightArm = {"upperarm.r", "lowerarm.r", "hand.r"};
    public String[] leftArm = {"upperarm.l", "lowerarm.l", "hand.l"};

    // ---- state, written by AimBodySystem ----
    /** How far the upper body is turned against the feet now, to the left when positive. */
    public float turned;
    /** The feet are stepping round. */
    public boolean stepping;

    /** {@link #side} and {@link #lean}, eased. */
    float sideNow = 1f;
    float leanNow;
    LimbIk right;
    LimbIk left;
    float back01;
    float backSpeed;

    /** A shot: pushes the weapon and the arms back. */
    public void kick() {
        backSpeed += 1f;
    }
}
