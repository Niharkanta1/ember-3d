package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.collision.RayHit;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import java.util.Objects;

/**
 * The senses on {@code ember.collision}'s plane (F3-030): sight is one level ray at eye height. Walls are colliders
 * without {@link Mover} or {@link Health} (not triggers).
 */
final class CollisionSenses implements SenseQueries {

    /** Actors in the way are stepped past at most this many times per sight ray. */
    private static final int MAX_SKIPS = 8;

    private final World world;
    private final Collision collision;
    private final RayHit hit = new RayHit();
    private final Vector3 other = new Vector3();

    CollisionSenses(World world, Collision collision) {
        this.world = world;
        this.collision = Objects.requireNonNull(collision, "collision");
    }

    @Override
    public boolean sees(int looker, Vector3 eye, int target, int mask) {
        world.transforms().getWorldPosition(target, other);
        return lineOfSight(target, eye.x, eye.z, other.x, other.z, eye.y, mask);
    }

    /** On the plane, at the height of {@code from}. */
    @Override
    public boolean clear(Vector3 from, Vector3 to, int mask) {
        return lineOfSight(World.NONE, from.x, from.z, to.x, to.z, from.y, mask);
    }

    /** Whether a ray at height y from (x0, z0) to (x1, z1) meets no wall; actors (and both ends) are stepped past. */
    private boolean lineOfSight(int to, float x0, float z0, float x1, float z1, float y, int mask) {
        float dx = x1 - x0;
        float dz = z1 - z0;
        float length = (float) Math.sqrt(dx * dx + dz * dz);
        if (length <= 1e-4f) {
            return true;
        }
        float ux = dx / length;
        float uz = dz / length;
        float start = 0f;
        for (int skip = 0; skip <= MAX_SKIPS; skip++) {
            float remaining = length - start;
            if (remaining <= 0f || !collision.raycast(x0 + ux * start, z0 + uz * start, ux, uz, remaining, y, mask,
                    hit)) {
                return true;
            }
            int e = hit.entity;
            if (e == to) {
                return true;
            }
            if (isWall(e)) {
                return false;
            }
            start += hit.distance + 2f * radiusOf(e) + 0.01f;   // past the actor in the way (or the looker itself)
        }
        return false;
    }

    private boolean isWall(int e) {
        if (world.has(e, Mover.class) || world.has(e, Health.class)) {
            return false;
        }
        Collider c = world.get(e, Collider.class);
        return c == null || !c.trigger;
    }

    private float radiusOf(int e) {
        Collider c = world.get(e, Collider.class);
        if (c == null) {
            return 0.5f;
        }
        return c.shape == Collider.Shape.CIRCLE ? c.radius : Math.max(c.halfX, c.halfZ) * 1.4143f;
    }
}
