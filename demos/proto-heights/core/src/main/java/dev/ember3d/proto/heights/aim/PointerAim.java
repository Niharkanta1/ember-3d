package dev.ember3d.proto.heights.aim;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.Physics;
import java.util.Objects;

/**
 * Finds what is under the pointer: a ray from the camera through the pointer into the physics, which stops at the
 * ground, a wall or a target. Written so it could move into {@code kit-physics} unchanged (F3-075).
 */
public final class PointerAim {

    /** How far the ray looks, in metres. */
    private static final float REACH = 200f;

    private final Physics physics;
    private final CastHit hit = new CastHit();

    public PointerAim(Physics physics) {
        this.physics = Objects.requireNonNull(physics, "physics");
    }

    /**
     * Puts the first point the ray meets into {@code out}, past {@code ignore}; returns the entity it belongs to, or
     * {@link World#NONE} when the ray meets nothing (then {@code out} is unchanged).
     */
    public int find(Ray ray, int ignore, Vector3 out) {
        if (!physics.raycast(ray.origin, ray.direction, REACH, ~0, ignore, hit)) {
            return World.NONE;
        }
        out.set(hit.point);
        return hit.entity;
    }
}
