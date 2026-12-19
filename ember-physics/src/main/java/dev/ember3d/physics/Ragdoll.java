package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Hands an animated model to physics (F3-089): on a defeated enemy, {@link Ragdolls} makes capsules on its bones,
 * named by {@link #data}, in the pose of that frame and moving as the bones moved, joins them, gives them
 * {@link #push}, and from then on writes their poses to the bones. The entity's own {@code CapsuleBody} and
 * {@code RigidBody} are taken off. It ends when every part is asleep or after {@link #life}, and {@link RagdollEnded}
 * says so. Plain data.
 *
 * <pre>{@code
 * Ragdoll r = world.add(enemy, new Ragdoll());
 * r.data = "ragdoll.kaykit";
 * r.push.set(hit.direction).scl(hit.push);
 * r.pushAt.set(hit.point);
 * }</pre>
 */
@PublicApi
public final class Ragdoll {

    /** The asset ID of the parts, from {@code ragdolls/<id>.ragdoll.json}. */
    public String data;
    /** The whole, in kilograms; each part has its share. */
    public float mass = 70f;
    /** Newton-seconds given at the start: half to the whole body, half to the part nearest {@link #pushAt}. */
    public final Vector3 push = new Vector3();
    /** A point in the world; zero: the root part. */
    public final Vector3 pushAt = new Vector3();
    /** Seconds before it ends even when it still moves. */
    public float life = 4f;
    /** True: when it ends, the model stays in its last pose; false: the entity is destroyed. */
    public boolean freezeWhenAsleep = true;
    /** The parts' layer and mask; layer 30 is the one games leave out of the player's capsule (pillar 2). */
    public int layer = 30;
    public int mask = ~0;

    // ---- runtime, written by Ragdolls ----
    static final int NEW = 0;
    static final int WAITING = 1;
    static final int MEASURING = 2;
    static final int ACTIVE = 3;
    static final int FROZEN = 4;
    static final int FAILED = 5;

    int state = NEW;
    RagdollData spec;
    int[] bones;
    int[] parts;
    /** Each part's bone scale, x y z, and half its length in metres. */
    float[] scale;
    float[] half;
    /** The bones' origins one frame before the start, x y z each. */
    float[] before;
    float age;
    /** The entity's place less the root part's, kept as the ragdoll moves. */
    final Vector3 rootOffset = new Vector3();
    boolean apartDone;
    long started;

    /** Whether its parts move it now. */
    public boolean active() {
        return state == ACTIVE;
    }
}
