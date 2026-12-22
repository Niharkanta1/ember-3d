package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.particles.ParticleCollider;
import java.util.Objects;

/**
 * Lets particles hit the bodies of the physics world (F3-120): {@code context.particles().collideWith("physics", new
 * ParticlePhysics(physics, mask))}.
 */
@PublicApi
public final class ParticlePhysics implements ParticleCollider {

    private final Physics physics;
    private final int mask;
    private final CastHit hit = new CastHit();
    private final Vector3 way = new Vector3();

    /** @param mask the layers that are hit */
    public ParticlePhysics(Physics physics, int mask) {
        this.physics = Objects.requireNonNull(physics, "physics");
        this.mask = mask;
    }

    @Override
    public boolean hit(Vector3 from, Vector3 to, Vector3 point, Vector3 normal) {
        float length = way.set(to).sub(from).len();
        if (length < 1e-5f || !physics.raycast(from, way, length, mask, hit)) {
            return false;
        }
        point.set(hit.point);
        normal.set(hit.normal);
        return true;
    }
}
