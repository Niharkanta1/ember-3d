package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/**
 * Swarm steering towards what the entity's {@link Senses} are aware of or hear (F3-030): {@link SwarmSystem}
 * follows a flow field shared by every swarmer hunting the same target, keeps apart from other swarmers and writes the
 * entity's {@code Intent} move and face.
 */
@PublicApi
public final class Swarm {
    /** Steers while true; brains switch it. */
    public boolean active = true;
    /** Stops moving when this close to the target, metres (a shooter keeps its distance with it). */
    public float stopDistance = 0.8f;
    /** Radius to keep from other swarmers, metres. */
    public float separation = 1f;
    /** How strongly separation pushes against the way to the target. */
    public float separationWeight = 1.5f;
    /** Closer than this and in sight, it goes straight at the target instead of following the field, metres. */
    public float directDistance = 3f;
    /** The highest edge it steps off, metres, where the system knows the ground (F3-085). */
    public float maxDrop = 1.5f;
    /**
     * The highest edge it jumps onto, metres, where the system knows the ground (F3-085); its {@code Jump} must get a
     * little higher. 0 never jumps.
     */
    public float jumpHeight;

    /** The way back onto the grid as last looked for, and in which step; (0, 0) for none. */
    float backX;
    float backZ;
    long backStep = Long.MIN_VALUE / 2;
}
