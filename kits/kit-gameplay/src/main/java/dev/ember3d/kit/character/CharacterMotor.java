package dev.ember3d.kit.character;

import dev.ember3d.core.PublicApi;

/**
 * Moves an entity on the ground plane at the fixed step (F3-028): walks towards {@code move × speed}, turns towards
 * {@code face} (or its motion), dodges and takes knockback, through {@code Collision.move} when the entity has a
 * {@code Mover}. Gameplay, AI or {@link TwinStickControl} write the control fields; {@link CharacterSystem} writes the
 * state. Starting values are GD3-001's. {@link CharacterController} is the other one: for uneven ground, steps and
 * platforms on a physics library.
 */
@PublicApi
public final class CharacterMotor {

    /** Pending knockback pushes kept apart; more are merged into the last. */
    static final int MAX_PUSHES = 4;

    /** Walking speed at full {@code move}, metres per second. */
    public float speed = 6f;
    /** How fast the velocity changes, metres per second squared; 0 changes it at once. */
    public float acceleration = 60f;
    /** How fast the yaw turns, degrees per second; 0 turns at once. */
    public float turnSpeed = 720f;
    /** How far a dodge goes, metres. */
    public float dodgeDistance = 4f;
    /** How long a dodge takes, seconds. */
    public float dodgeSeconds = 0.25f;
    /** Invulnerability from the start of a dodge, seconds (with {@code Health}). */
    public float dodgeInvulnerableSeconds = 0.15f;
    /** Seconds from the start of a dodge before the next one is taken. */
    public float dodgeCooldown = 0.6f;
    /** How long a knockback push takes, seconds. */
    public float knockbackSeconds = 0.15f;
    /** Whether {@code Damaged} events push this entity by their knockback (metres). */
    public boolean takesKnockback = true;
    /** The share of that knockback taken, for heavy characters (F3-053); {@link #knockback} is not scaled. */
    public float knockbackScale = 1f;

    // ---- control, read every fixed step ----
    /** The wanted direction times the fraction of {@link #speed}, x and z; longer than 1 is shortened to 1. */
    public float moveX;
    public float moveZ;
    /** Where to face, x and z; zero faces the direction of motion. */
    public float faceX;
    public float faceZ;

    // ---- state, written by CharacterSystem ----
    /** The walking velocity (the dodge's during a dodge), metres per second; knockback is not included. */
    public float velocityX;
    public float velocityZ;
    /** Facing in degrees, 0 = +Z, 90 = +X; also the Transform's rotation. */
    public float yaw;
    /** True during a dodge. */
    public boolean dodging;
    /** Seconds of the current dodge left. */
    public float dodgeLeft;
    /** Seconds before a dodge is taken again. */
    public float cooldownLeft;
    /** Dodges started so far (animation and sound can notice a new one). */
    public int dodges;

    boolean dodgeRequested;
    boolean started;
    float dodgeX;
    float dodgeZ;
    final float[] pushX = new float[MAX_PUSHES];
    final float[] pushZ = new float[MAX_PUSHES];
    final float[] pushLeft = new float[MAX_PUSHES];
    int pushes;

    /** Asks for a dodge at the next fixed step; dropped during a dodge or its cooldown. */
    public void dodge() {
        dodgeRequested = true;
    }

    /** Pushes the entity by (x, z) metres over {@link #knockbackSeconds}, on top of walking. Pushes add up. */
    public void knockback(float x, float z) {
        if (x == 0f && z == 0f) {
            return;
        }
        float seconds = Math.max(knockbackSeconds, 1e-4f);
        if (pushes == MAX_PUSHES) {   // merge into the last: its remaining push plus the new one, over a full time
            int last = MAX_PUSHES - 1;
            float rest = Math.max(0f, pushLeft[last]);
            pushX[last] = (pushX[last] * rest + x) / seconds;
            pushZ[last] = (pushZ[last] * rest + z) / seconds;
            pushLeft[last] = seconds;
            return;
        }
        pushX[pushes] = x / seconds;   // stored as a velocity
        pushZ[pushes] = z / seconds;
        pushLeft[pushes] = seconds;
        pushes++;
    }
}
