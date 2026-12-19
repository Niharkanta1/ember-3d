package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.ShotHit;
import dev.ember3d.kit.combat.ShotQueries;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import dev.ember3d.physics.RigidBody;
import java.util.Objects;

/**
 * Lets the projectiles of {@code kit.combat} fly through {@code ember-physics} (F3-084): they meet bodies, ground and
 * characters, and {@code Weapon.push} pushes dynamic bodies.
 *
 * <pre>{@code
 * new ProjectileSystem(world(), time, prefabs, events, new PhysicsShots(physics), health, decals);
 * }</pre>
 *
 * Shots with a radius of 0 are rays and allocate nothing; a ball costs more and makes a little garbage in each step of
 * its flight.
 */
@PublicApi
public final class PhysicsShots implements ShotQueries {

    private final Physics physics;
    private final World world;
    private final CastHit hit = new CastHit();

    public PhysicsShots(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
        world = physics.world();
    }

    @Override
    public boolean raycast(Vector3 from, Vector3 direction, float distance, int mask, IntArray ignore, ShotHit out) {
        return physics.raycast(from, direction, distance, mask, ignore, hit) && write(out);
    }

    @Override
    public boolean sphereCast(Vector3 from, float radius, Vector3 direction, float distance, int mask,
            IntArray ignore, ShotHit out) {
        return physics.sphereCast(from, radius, direction, distance, mask, ignore, hit) && write(out);
    }

    @Override
    public void push(int entity, Vector3 impulse, Vector3 at) {
        if (type(entity) == RigidBody.Type.DYNAMIC && physics.hasBody(entity)) {
            physics.addImpulseAt(entity, impulse.x, impulse.y, impulse.z, at.x, at.y, at.z);
        }
    }

    @Override
    public boolean moves(int entity) {
        return type(entity) != RigidBody.Type.STATIC;
    }

    /** Null for a character's capsule. */
    private RigidBody.Type type(int entity) {
        RigidBody body = world.isAlive(entity) ? world.get(entity, RigidBody.class) : null;
        return body == null ? null : body.type;
    }

    private boolean write(ShotHit out) {
        out.entity = hit.entity;
        out.point.set(hit.point);
        out.normal.set(hit.normal);
        out.distance = hit.distance;
        return true;
    }
}
