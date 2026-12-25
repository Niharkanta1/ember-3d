package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/**
 * Lets a {@link CharacterController} crouch (F3-127): it gets lower and slower, fits under things, and stands up again
 * when there is room. The backend must be able to change its height, as {@code PhysicsCharacters} is.
 *
 * <p>From data: {@code "Crouch": { "height": 1.1 }}. {@link CharacterControls} reads {@link #action}; AI holds
 * {@code Intent.crouch}. A {@code FirstPersonCamera} on the character goes down with it.
 */
@PublicApi
public final class Crouch {

    /** An action in {@code input.json}, which may be missing there; read for {@link CharacterControls}. */
    public String action = "crouch";
    /** Pressed once goes down, once more up; else it is down while the action is held. */
    public boolean toggle;
    /** Its height while it crouches, in metres, at least twice its radius. */
    public float height = 1.1f;
    /** The share of its speed that it has left. */
    public float speedShare = 0.5f;
    /** How long the eyes take, in seconds; the capsule changes at once. */
    public float seconds = 0.15f;

    /** Kept down whatever the controls say, by the game or another part of the kit, such as cover (F3-162). */
    public boolean keepDown;

    /** Written: it is down now. */
    public boolean crouched;
    /** Written: how much lower its eyes are now, in metres. */
    public float lowered;

    /** Wanted by the controls. */
    boolean asked;
    /** Its height when it stands. */
    float stands;
    boolean refused;
}
