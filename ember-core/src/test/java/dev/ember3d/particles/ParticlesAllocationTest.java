package dev.ember3d.particles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.internal.ParticlePool;
import dev.ember3d.render.internal.BillboardSource;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * Bursts, emitters, updating and writing vertices allocate nothing per frame (F3-031, criterion 6). Desktop JVM only
 * (test code).
 */
class ParticlesAllocationTest {

    @Test
    void aThousandFramesOfParticlesDoNotAllocate() {
        ParticlePool pool = new ParticlePool();
        PerspectiveCamera camera = new PerspectiveCamera();
        camera.direction.set(0.3f, -0.8f, -0.5f).nor();
        float[] out = new float[pool.capacity() * 4 * BillboardSource.VERTEX_FLOATS];
        ParticleEffect sparks = new ParticleEffect().setColors(Color.YELLOW, Color.RED).setLifetime(0.2f, 0.5f);
        sparks.stretch = 0.05f;
        sparks.gravity = 9f;
        ParticleEffect smoke = new ParticleEffect("texture.smoke").setLifetime(1f, 2f);
        smoke.additive = false;
        smoke.drag = 1f;
        smoke.minSpin = -40f;
        smoke.maxSpin = 40f;
        pool.define("sparks", sparks);
        pool.define("smoke", smoke);
        World world = new World(false);
        TimeState time = new TimeState(1f / 60f);
        world.addSystem(new ParticleEmitterSystem(world, pool));
        int e = world.create();
        world.add(e, new Transform());
        world.add(e, new ParticleEmitter()).effect = "smoke";

        Runnable frame = new Runnable() {
            int n;

            @Override
            public void run() {
                n++;
                pool.burst("sparks", n % 7, 0f, 0f, 0f, 1f, 0f);
                if (n % 5 == 0) {
                    pool.burst(smoke, 0f, 1f, n % 3, 1f, 0f, 0f);
                }
                world.runPhase(Phase.UPDATE, time);   // the delta is 0 here: the emitter waits, still runs
                pool.update(1f / 60f);
                pool.write(out, camera);
            }
        };
        for (int i = 0; i < 600; i++) {
            frame.run();
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 8; batch++) {   // the best: the JVM's own compiling shows in single frames
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                frame.run();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(pool.count()).isGreaterThan(100);
        assertThat(allocated).as("bytes allocated over 1,000 frames").isZero();
    }
}
