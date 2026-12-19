package dev.ember3d.kit.common;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.collision.Collision;
import java.util.Objects;

/** {@link HitQueries} on the plane of {@code ember.collision}; a ball is a circle at its centre's height. */
final class CollisionHits implements HitQueries {

    private final Collision collision;

    CollisionHits(Collision collision) {
        this.collision = Objects.requireNonNull(collision, "collision");
    }

    @Override
    public boolean overlaps(int a, int b) {
        return collision.overlaps(a, b);
    }

    @Override
    public int overlapSphere(Vector3 centre, float radius, int mask, IntArray out) {
        return collision.overlapCircle(centre.x, centre.z, radius, centre.y, mask, out);
    }
}
