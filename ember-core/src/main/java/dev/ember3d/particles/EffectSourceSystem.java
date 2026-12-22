package dev.ember3d.particles;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/** Starts, moves and stops the effects of all {@link EffectSource}s (F3-120), in {@code LATE}. */
@PublicApi
public final class EffectSourceSystem extends EntitySystem {

    private final Particles particles;
    private final Matrix4 matrix = new Matrix4();
    private final Vector3 position = new Vector3();
    private final Quaternion turn = new Quaternion();

    public EffectSourceSystem(World world, Particles particles) {
        super(Phase.LATE, world.family(EffectSource.class, Transform.class));
        this.particles = Objects.requireNonNull(particles, "particles");
    }

    @Override
    protected void process(int entity, float delta) {
        EffectSource s = world().get(entity, EffectSource.class);
        boolean other = s.started != null && !s.started.equals(s.effect);
        if (!s.playing || s.effect == null || other) {
            particles.stop(s.handle);
            s.handle = 0;
            s.started = null;
            if (!other || !s.playing || s.effect == null) {
                return;
            }
        }
        world().transforms().getWorldMatrix(entity, matrix);
        position.set(s.offset).mul(matrix);
        matrix.getRotation(turn, true);
        if (s.started == null) {
            s.started = s.effect;
            s.handle = particles.play(s.effect, position.x, position.y, position.z);
        }
        particles.follow(s.handle, position, turn, s.speed, s.scale);
    }
}
