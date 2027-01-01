package dev.ember3d.particles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.particles.internal.ParticlePool;
import dev.ember3d.render.internal.BillboardSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Updating and writing 2 048 live particles, half of them stretched, stays under 0.5 ms a frame on desktop (F3-031,
 * criterion 6), best of five batches.
 */
class ParticlesBenchmarkTest {

    @Test
    @Tag("timing")
    void twoThousandParticlesStayUnderHalfAMillisecond() {
        ParticlePool pool = new ParticlePool();
        PerspectiveCamera camera = new PerspectiveCamera();
        camera.direction.set(0f, -0.7f, -0.7f).nor();
        camera.up.set(0f, 0.7f, -0.7f).nor();
        float[] out = new float[pool.capacity() * 4 * BillboardSource.VERTEX_FLOATS];
        ParticleEffect sparks = new ParticleEffect().setLifetime(1000f, 1000f);
        sparks.stretch = 0.03f;
        sparks.gravity = 1f;
        ParticleEffect smoke = new ParticleEffect("texture.smoke").setLifetime(1000f, 1000f);
        smoke.additive = false;
        smoke.drag = 0.1f;
        smoke.minSpin = 10f;
        smoke.maxSpin = 30f;
        pool.emit(sparks, 0f, 0f, 0f, 0f, 1f, 0f, 1024);
        pool.emit(smoke, 0f, 0f, 0f, 0f, 1f, 0f, 1024);
        assertThat(pool.count()).isEqualTo(2048);
        for (int i = 0; i < 500; i++) {
            pool.update(1f / 60f);
            pool.write(out, camera);
        }
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < 200; i++) {
                pool.update(1f / 60f);
                pool.write(out, camera);
            }
            best = Math.min(best, (System.nanoTime() - start) / 200);
        }
        System.out.printf("2048 particles: %.3f ms per frame (update and write, best of 5)%n", best / 1e6);
        assertThat(pool.count()).isEqualTo(2048);
        assertThat(best).as("nanoseconds per frame").isLessThan(500_000L);
    }
}
