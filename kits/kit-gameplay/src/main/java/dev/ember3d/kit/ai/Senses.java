package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Sight and hearing with a memory (F3-030, F3-085). {@link PerceptionSystem} looks every {@link #interval} for the
 * nearest living entity of another team in range, field of view and line of sight, listens for {@code Noise}, and
 * writes the state fields.
 */
@PublicApi
public final class Senses {
    /** How far it sees, metres. */
    public float range = 12f;
    /** Degrees of the view cone, centred on the entity's facing; 360 sees all around. */
    public float fieldOfView = 360f;
    /** Height of the eyes above the entity's feet, metres: about 1.5 for a person on physics. */
    public float eyeHeight = 1f;
    /** Collision layers that can block sight. */
    public int mask = ~0;
    /** How long a target is remembered after it is lost from sight, seconds. */
    public float memorySeconds = 3f;
    /** It changes to somebody else in sight only when they are so many metres nearer (F3-182); 0: to the nearest. */
    public float steady;
    /** Seconds between looks (lookers are spread over it). */
    public float interval = 0.1f;

    /** How well it hears: the share of a {@code Noise}'s loudness at which it still hears it; 0 is deaf. */
    public float hearing = 1f;

    // ---- state, written by PerceptionSystem ----
    /** The entity seen or remembered, or {@link World#NONE}. */
    public int target = World.NONE;
    /** True while the target is in sight (as of the last look). */
    public boolean seeing;
    /** True while seeing, or within {@link #memorySeconds} of the last sight. */
    public boolean aware;
    /** Where the target was last seen. */
    public float lastX;
    public float lastZ;
    /** Seconds since the target was last seen. */
    public float sinceSeen;
    /**
     * It heard a noise within {@link #memorySeconds} and has not been there yet; a brain that waits for
     * {@link #aware} may wake up for this too.
     */
    public boolean hears;
    /** Where that noise was. */
    public float heardX;
    public float heardY;
    public float heardZ;
    /** Seconds since it was heard. */
    public float sinceHeard;

    float lookLeft = -1f;
}
