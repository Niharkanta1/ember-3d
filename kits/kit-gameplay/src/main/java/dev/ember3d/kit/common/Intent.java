package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * What an actor wants to do this step (F3-030), written by AI or input and read by the kits that act: {@code
 * kit.character} moves, turns and dodges from it, {@code kit.combat} aims and fires from it. It is the hand-over
 * between feature packages, which may not use each other (ADR3-007).
 */
@PublicApi
public final class Intent {
    /** The wanted direction times the fraction of full speed (x, z), length 0-1. */
    public float moveX;
    public float moveZ;
    /** Where to face (x, z); zero faces the direction of motion. */
    public float faceX;
    public float faceZ;
    /** Where to aim (x, z); zero aims along the facing. */
    public float aimX;
    public float aimZ;
    /** How far up it aims for the length of (aimX, aimZ): 0 is level, as on the plane (F3-130). */
    public float aimY;
    /** Fire while true. */
    public boolean firing;
    /** A one-step request to dodge, cleared by whoever acts on it. */
    public boolean dodge;
    /** A one-step request to jump, cleared by whoever acts on it (F3-064). */
    public boolean jump;
    /** The jump is held: a higher one. */
    public boolean jumpHeld;
    /**
     * A one-step request to drop: through the one-way body it stands on, or off the ledge it hangs on; cleared by
     * whoever acts on it (F3-065).
     */
    public boolean drop;
    /** Crouches while true (F3-127). */
    public boolean crouch;
}
