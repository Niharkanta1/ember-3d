package dev.ember3d.particles;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Emits the particles of every active {@link ParticleEmitter} (F3-031), in {@code UPDATE} with the scaled frame delta:
 * {@code rate × delta} particles a frame, the fraction carried over, at the entity's world position plus the offset.
 * An unknown effect name is logged once by the pool.
 */
@PublicApi
public final class ParticleEmitterSystem extends EntitySystem {

    private final Particles particles;
    private final Vector3 position = new Vector3();

    public ParticleEmitterSystem(World world, Particles particles) {
        super(Phase.UPDATE, world.family(ParticleEmitter.class, Transform.class));
        this.particles = Objects.requireNonNull(particles, "particles");
    }

    @Override
    protected void process(int entity, float delta) {
        ParticleEmitter e = world().get(entity, ParticleEmitter.class);
        if (!e.active || e.effect == null || !(e.rate > 0f)) {
            e.carry = 0f;
            return;
        }
        e.carry += e.rate * delta;
        int n = (int) e.carry;
        if (n <= 0) {
            return;
        }
        e.carry -= n;
        world().transforms().getWorldPosition(entity, position);
        particles.emit(e.effect, position.x + e.offsetX, position.y + e.offsetY, position.z + e.offsetZ,
                e.directionX, e.directionY, e.directionZ, n);
    }
}
