package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.input.TwinStick;

/**
 * Steers an entity's {@link CharacterMotor} from twin-stick input (F3-028, through {@link TwinStick}, F3-027):
 * {@link TwinStickControlSystem} sets the motor's move, faces the aim while aiming or firing, dodges on the dodge
 * action and snaps stick aim towards other teams. The aim and fire state are written here for gameplay to give to a
 * weapon.
 */
@PublicApi
public final class TwinStickControl {

    /** Whose input it hears, 0 to 3, when its system was made with {@code PlayerInputs} (F3-180). */
    public int seat;
    /** A 2D axis in {@code input.json}. */
    public String moveAxis = "move";
    /** A 2D axis in {@code input.json}. */
    public String aimAxis = "aim";
    /** An action in {@code input.json}. */
    public String fireAction = "fire";
    /** An action in {@code input.json}. */
    public String dodgeAction = "dodge";
    /** The camera's yaw in degrees ({@code TopDownCamera.yaw}), set by the game. */
    public float viewYaw;
    /** The mouse aims on the plane this high above the entity, metres (where its shots fly). */
    public float aimHeight = 1f;
    /** Aim snapping (sticks only): the cone in degrees, the range in metres and the pull, 0 (off) to 1. */
    public float snapCone = 30f;
    public float snapRange = 12f;
    public float snapStrength = 0.5f;

    // ---- written by TwinStickControlSystem every frame ----
    /** The aim direction on the ground, unit length. */
    public float aimX;
    public float aimZ = 1f;
    /** The point aimed at (the mouse's point, or ahead of the entity for sticks). */
    public final Vector3 aimPoint = new Vector3();
    /** A stick is pushed or the mouse aims. */
    public boolean aiming;
    /** The fire action is held. */
    public boolean firing;
    /** The device the aim came from last. */
    public TwinStick.AimSource aimSource = TwinStick.AimSource.NONE;
}
