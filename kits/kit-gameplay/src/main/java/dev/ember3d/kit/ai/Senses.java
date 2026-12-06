package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Sight on the ground plane with a memory (F3-030). {@link PerceptionSystem} looks every {@link #interval} for the
 * nearest living entity of another team in range, field of view and line of sight, and writes the state fields.
 */
@PublicApi
public final class Senses {
    /** How far it sees, metres. */
    public float range = 12f;
    /** Degrees of the view cone, centred on the entity's facing; 360 sees all around. */
    public float fieldOfView = 360f;
    /** Height of the eyes and of the sight ray above the entity, metres. */
    public float eyeHeight = 1f;
    /** Collision layers that can block sight. */
    public int mask = ~0;
    /** How long a target is remembered after it is lost from sight, seconds. */
    public float memorySeconds = 3f;
    /** Seconds between looks (lookers are spread over it). */
    public float interval = 0.1f;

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

    float lookLeft = -1f;
}
