package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * A {@link CharacterController} that catches a ledge when it falls past it while moving towards it, hangs there and
 * climbs up (F3-065). From data: {@code "LedgeGrab": { }}. Pushing forward again, or jump, climbs; pulling back, or
 * drop, lets go, and a jump together with or right after that jumps off ({@link Jump}). The ledge may move and turn.
 * Sends {@link LedgeGrabbed}.
 */
@PublicApi
public final class LedgeGrab {

    /** How far in front of its side a wall may be, in metres. */
    public float reach = 0.45f;
    /** The edge is this far above the feet while it hangs, in metres; at most the character's height. */
    public float hang = 1.45f;
    /** Seconds from hanging to standing on top. */
    public float climbSeconds = 0.5f;
    /** The layers whose bodies have ledges for it (bit {@code 1 << layer}). */
    public int mask = ~0;

    // ---- written by the system ----
    public boolean hanging;
    public boolean climbing;
    /** Of the climb, 0 to 1. */
    public float progress;

    int ledge = World.NONE;
    /** On the ledge's body: the feet while it hangs, and when it stands on top. */
    final Vector3 hangs = new Vector3();
    final Vector3 stands = new Vector3();
    /** How far it still is from its place after it caught the ledge. */
    final Vector3 away = new Vector3();
    /** The place of the last step, to know how fast the ledge moves. */
    final Vector3 place = new Vector3();
    /** The stick was let go since it caught the ledge, so pushing forward climbs. */
    boolean released;
    /** Seconds until it can catch a ledge again. */
    float wait;
    boolean checked;
}
