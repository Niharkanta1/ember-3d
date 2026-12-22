package dev.ember3d.scene3d;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.RayHit;
import dev.ember3d.core.PublicApi;
import dev.ember3d.particles.ParticleCollider;
import java.util.Objects;

/**
 * Lets particles hit the scene's collision shapes (F3-120): {@code context.particles().collideWith("shapes", new
 * ParticleWalls(collision, Layers.WALL))}. Shapes have upright sides, so particles bounce off those and not off their
 * tops; the ground is asked for with {@code "with": "ground"}.
 */
@PublicApi
public final class ParticleWalls implements ParticleCollider {

    private final Collision collision;
    private final int mask;
    private final RayHit hit = new RayHit();

    /** @param mask the layers that are hit */
    public ParticleWalls(Collision collision, int mask) {
        this.collision = Objects.requireNonNull(collision, "collision");
        this.mask = mask;
    }

    @Override
    public boolean hit(Vector3 from, Vector3 to, Vector3 point, Vector3 normal) {
        float x = to.x - from.x;
        float z = to.z - from.z;
        float length = (float) Math.sqrt(x * x + z * z);
        if (length < 1e-5f || !collision.raycast(from.x, from.z, x, z, length, (from.y + to.y) / 2f, mask, hit)) {
            return false;
        }
        point.set(hit.x, from.y + (to.y - from.y) * hit.distance / length, hit.z);
        normal.set(hit.normalX, 0f, hit.normalZ);
        return true;
    }
}
