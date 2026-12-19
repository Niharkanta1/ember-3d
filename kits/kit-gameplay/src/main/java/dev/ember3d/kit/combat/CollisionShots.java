package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.collision.RayHit;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import java.util.Objects;

/**
 * {@link ShotQueries} on the plane of {@code ember.collision}, as projectiles have worked since F3-029: the way is gone
 * in pieces of at most {@link ProjectileSystem#MAX_PIECE}, and at the end of each a circle at the shot's height looks
 * for colliders. What has {@link Health} comes before the walls of the same piece; movers without it are passed.
 */
final class CollisionShots implements ShotQueries {

    private final World world;
    private final Collision collision;
    private final IntArray found = new IntArray();
    private final RayHit rayHit = new RayHit();

    CollisionShots(World world, Collision collision) {
        this.world = world;
        this.collision = Objects.requireNonNull(collision, "collision");
    }

    @Override
    public boolean raycast(Vector3 from, Vector3 direction, float distance, int mask, IntArray ignore, ShotHit out) {
        return sphereCast(from, 0f, direction, distance, mask, ignore, out);
    }

    @Override
    public boolean sphereCast(Vector3 from, float radius, Vector3 direction, float distance, int mask,
            IntArray ignore, ShotHit out) {
        float length = direction.len();
        if (!(length > 0f)) {
            return false;
        }
        int pieces = Math.max(1, (int) Math.ceil(distance / ProjectileSystem.MAX_PIECE));
        float piece = distance / pieces;
        float ux = direction.x / length;
        float uy = direction.y / length;
        float uz = direction.z / length;
        float x = from.x;
        float y = from.y;
        float z = from.z;
        for (int p = 1; p <= pieces; p++) {
            float nx = x + ux * piece;
            float ny = y + uy * piece;
            float nz = z + uz * piece;
            collision.overlapCircle(nx, nz, radius, ny, mask, found);
            int wall = World.NONE;
            for (int k = 0; k < found.size; k++) {
                int e = found.get(k);
                if (ignore.contains(e)) {
                    continue;
                }
                if (world.get(e, Health.class) != null) {
                    out.entity = e;
                    out.point.set(nx, ny, nz);
                    out.normal.set(-ux, -uy, -uz);
                    out.distance = p * piece;
                    return true;
                }
                if (wall == World.NONE && !world.has(e, Mover.class) && !isTrigger(e)) {
                    wall = e;
                }
            }
            if (wall != World.NONE) {
                surface(wall, x, z, ux, uz, piece, radius, ny, mask, out);
                out.distance += (p - 1) * piece;
                return true;
            }
            x = nx;
            y = ny;
            z = nz;
        }
        return false;
    }

    /** Where a wall is met within the next {@code piece} metres from (x, z). */
    private void surface(int wall, float x, float z, float ux, float uz, float piece, float r, float y, int mask,
            ShotHit out) {
        float cx;
        float cz;
        if (collision.circleCast(x, z, ux, uz, piece + r, r, y, mask, rayHit) && rayHit.entity == wall) {
            cx = rayHit.x;
            cz = rayHit.z;
            out.normal.set(rayHit.normalX, 0f, rayHit.normalZ);
            out.distance = rayHit.distance;
        } else {
            cx = x + ux * piece;
            cz = z + uz * piece;
            out.normal.set(-ux, 0f, -uz);
            if (out.normal.isZero()) {
                out.normal.set(0f, 1f, 0f);   // from straight above
            }
            out.normal.nor();
            out.distance = piece;
        }
        out.entity = wall;
        out.point.set(cx - out.normal.x * r, y, cz - out.normal.z * r);   // one radius from the circle's centre
    }

    private boolean isTrigger(int e) {
        Collider c = world.get(e, Collider.class);
        return c != null && c.trigger;
    }
}
