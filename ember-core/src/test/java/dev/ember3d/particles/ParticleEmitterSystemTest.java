package dev.ember3d.particles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.internal.ParticlePool;
import org.junit.jupiter.api.Test;

/** Emitters (F3-031), criterion 4, at 60 frames a second. */
class ParticleEmitterSystemTest {

    final World world = new World(false);
    final TimeState time = new TimeState(1f / 60f);
    final ParticlePool pool = new ParticlePool();
    final GameLoop loop = new GameLoop(() -> 16_666_667L, time, phase -> world.runPhase(phase, time), 5);
    final float[] p = new float[3];
    final float[] v = new float[3];

    ParticleEmitterSystemTest() {
        world.addSystem(new ParticleEmitterSystem(world, pool));
        ParticleEffect e = new ParticleEffect().setSpeed(1f, 1f).setLifetime(10f, 10f);
        e.spread = 0f;
        pool.define("smoke", e);
    }

    int emitter(float rate) {
        int e = world.create();
        world.add(e, new Transform()).teleport(1f, 0f, 2f);
        ParticleEmitter em = world.add(e, new ParticleEmitter());
        em.effect = "smoke";
        em.rate = rate;
        return e;
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    @Test
    void itEmitsItsRateAtTheEntityPlusTheOffsetCarryingFractions() {
        int e = emitter(30f);   // one every other frame
        ParticleEmitter em = world.get(e, ParticleEmitter.class);
        em.offsetY = 1.5f;
        em.directionX = 2f;
        em.directionY = 0f;
        frames(60);
        assertThat(pool.count()).isBetween(29, 30);
        pool.position(0, p);
        assertThat(p).containsExactly(new float[] {1f, 1.5f, 2f}, within(1e-4f));
        pool.velocity(0, v);
        assertThat(v).containsExactly(new float[] {1f, 0f, 0f}, within(1e-4f));

        em.active = false;
        int before = pool.count();
        frames(30);
        assertThat(pool.count()).isEqualTo(before);
        em.active = true;
        em.rate = 240f;   // four a frame
        frames(10);
        assertThat(pool.count()).isEqualTo(before + 40);
    }

    @Test
    void anUnknownEffectEmitsNothing() {
        int e = emitter(60f);
        world.get(e, ParticleEmitter.class).effect = "fire";   // logged once by the pool
        frames(30);
        assertThat(pool.count()).isZero();
    }
}
