package dev.ember3d.particles;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * What particles may hit (F3-120), given with {@link Particles#collideWith}: a scene's walls, or its physics. The
 * engine asks it for a limited number of ways a frame, so a particle may notice a wall a few frames late, but it never
 * gets through.
 */
@PublicApi
@FunctionalInterface
public interface ParticleCollider {

    /**
     * Whether something is in the way.
     *
     * @param point receives the first place that is hit
     * @param normal receives the direction away from what is hit, of length 1
     */
    boolean hit(Vector3 from, Vector3 to, Vector3 point, Vector3 normal);
}
