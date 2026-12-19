package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.HitQueries;
import dev.ember3d.kit.common.TriggerQueries;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * Answers {@code kit.common}'s questions about hits and triggers from {@code ember-physics} (F3-084). A hitbox is best
 * a trigger ({@link RigidBody#trigger}), which knows who is in it. Bodies and characters can be one too, for damage by
 * contact: they cannot overlap, so within {@value #TOUCH} m counts.
 *
 * <pre>{@code
 * world().addSystem(new PhysicsSystem(world(), physics));
 * world().addSystem(new HitSystem(world(), health, new PhysicsHits(physics)));   // after it
 * }</pre>
 */
@PublicApi
public final class PhysicsHits implements HitQueries, TriggerQueries {

    /** Solid things this close touch, in metres. */
    public static final float TOUCH = 0.06f;

    private static final Log LOG = Log.get("kit.physics");

    private final Physics physics;
    private final World world;
    private final IntArray found = new IntArray();
    private final Vector3 at = new Vector3();
    private final Vector3 other = new Vector3();
    private final Vector3 size = new Vector3();
    private final Vector3 scale = new Vector3();
    private final Quaternion turn = new Quaternion();
    private final Matrix4 matrix = new Matrix4();
    private final Set<RigidBody.Shape> warned = new HashSet<>();

    public PhysicsHits(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
        world = physics.world();
    }

    @Override
    public boolean overlaps(int a, int b) {
        if (isTrigger(a)) {
            return inside(a, found) > 0 && found.contains(b);
        }
        if (isTrigger(b)) {
            return inside(b, found) > 0 && found.contains(a);
        }
        boolean walksA = world.has(a, CapsuleBody.class);
        boolean walksB = world.has(b, CapsuleBody.class);
        if (walksA && walksB) {
            return capsulesTouch(a, b);
        }
        return walksA || !walksB ? touches(a, b) : touches(b, a);
    }

    @Override
    public int overlapSphere(Vector3 centre, float radius, int mask, IntArray out) {
        return physics.overlapSphere(centre, radius, mask, out);
    }

    @Override
    public int inside(int trigger, IntArray out) {
        return physics.inside(trigger, out);
    }

    private boolean isTrigger(int entity) {
        RigidBody body = world.get(entity, RigidBody.class);
        return body != null && body.trigger;
    }

    /** Two upright capsules: no need to ask the physics. */
    private boolean capsulesTouch(int a, int b) {
        world.transforms().getWorldPosition(a, at);
        world.transforms().getWorldPosition(b, other);
        CapsuleBody ca = world.get(a, CapsuleBody.class);
        CapsuleBody cb = world.get(b, CapsuleBody.class);
        float dx = other.x - at.x;
        float dz = other.z - at.z;
        // The gap between the lines inside them, from the one's upper end to the other's lower end.
        float dy = Math.max(0f, Math.max(other.y + cb.radius - (at.y + ca.height - ca.radius),
                at.y + ca.radius - (other.y + cb.height - cb.radius)));
        float reach = ca.radius + cb.radius + TOUCH;
        return dx * dx + dy * dy + dz * dz <= reach * reach;
    }

    /** Looks around {@code a} for {@code b}. */
    private boolean touches(int a, int b) {
        CapsuleBody capsule = world.get(a, CapsuleBody.class);
        RigidBody body = world.get(a, RigidBody.class);
        if (capsule == null && body == null || !known(b)) {
            return false;
        }
        int mask = 1 << layer(b);
        world.transforms().getWorldPosition(a, at);
        if (capsule != null) {
            at.y += capsule.height * 0.5f;
            physics.overlapCapsule(at, capsule.radius + TOUCH, capsule.height + 2f * TOUCH, null, mask, found);
            return found.contains(b);
        }
        world.transforms().getWorldRotation(a, turn);
        world.transforms().getWorldMatrix(a, matrix).getScale(scale);
        size.set(body.offset).scl(scale);
        at.add(turn.transform(size));
        float round = Math.max(scale.x, Math.max(scale.y, scale.z));
        switch (body.shape) {
            case BOX -> physics.overlapBox(at, size.set(body.halfExtents).scl(scale).add(TOUCH), turn, mask, found);
            case SPHERE -> physics.overlapSphere(at, body.radius * round + TOUCH, mask, found);
            case CAPSULE, CYLINDER -> physics.overlapCapsule(at, body.radius * Math.max(scale.x, scale.z) + TOUCH,
                    body.height * scale.y + 2f * TOUCH, turn, mask, found);
            default -> {
                if (warned.add(body.shape)) {
                    LOG.warn("A " + body.shape + " body cannot be a hitbox: give it a trigger of a simple shape");
                }
                return false;
            }
        }
        return found.contains(b);
    }

    private boolean known(int entity) {
        return world.has(entity, CapsuleBody.class) || world.has(entity, RigidBody.class);
    }

    private int layer(int entity) {
        CapsuleBody capsule = world.get(entity, CapsuleBody.class);
        return capsule != null ? capsule.layer : world.get(entity, RigidBody.class).layer;
    }
}
