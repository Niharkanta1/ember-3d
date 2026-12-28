package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.render.internal.BillboardSource;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Effects with 2 000 particles and events allocate nothing (F3-120), and what 20 000 cost. */
class EffectsAllocationTest {

    private static final String SPARKS = """
            { "name": "a", "loop": true, "length": 1, "rate": 400, "bursts": [[0.2, 30]], "lifetime": [1, 2],
              "shape": { "type": "cone" }, "speed": [2, 4], "gravity": 6, "draw": "stretched",
              "size": { "value": [0.05, 0.1], "curve": [[0, 1], [1, 0]] },
              "color": { "gradient": [[0, "#ffffff"], [1, "#ff440000"]] },
              "collide": { "bounce": 0.4 }, "onHit": { "start": "b", "chance": 0.2 }, "light": {} },
            { "name": "b", "bursts": [[0, 2]], "lifetime": 0.3 },
            { "name": "smoke", "loop": true, "length": 1, "rate": 100, "lifetime": [1, 3], "turbulence": 0.5,
              "blend": "alpha", "sort": true, "soft": 0.3, "swirl": 30, "drag": 0.5 }""";

    private static PerspectiveCamera camera() {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
        PerspectiveCamera camera = new PerspectiveCamera(60f, 160f, 90f);
        camera.position.set(0f, 4f, 12f);
        camera.lookAt(0f, 1f, 0f);
        camera.update();
        return camera;
    }

    @Test
    void framesOfEffectsDoNotAllocate() {
        TestEffects fx = new TestEffects();
        fx.file("effect.a", SPARKS);
        EffectPool p = fx.pool.playing();
        PerspectiveCamera camera = camera();
        for (int i = 0; i < 3; i++) {
            fx.pool.play("effect.a", i, 0f, 0f);
        }
        float[] out = new float[8192 * 4 * BillboardSource.VERTEX_FLOATS];
        int[] n = {0};
        Runnable frame = () -> {
            if (n[0]++ % 30 == 0) {
                fx.pool.burst("effect.a", 0f, 1f, 0f, 0f, 1f, 0f);
            }
            p.look(camera);
            p.update(1f / 60f);
            p.write(out, camera);
        };
        for (int i = 0; i < 2000; i++) {
            frame.run();
        }
        assertThat(p.count()).isGreaterThan(2000);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 8; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 300; i++) {
                frame.run();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes in 300 frames").isLessThan(2_000L);
    }

    @Test
    @Tag("timing")
    void twentyThousandParticlesStayUnderTwoMilliseconds() {
        TestEffects fx = new TestEffects();
        fx.file("effect.many", """
                { "bursts": [[0, 4000]], "lifetime": 1000, "shape": { "type": "ball", "radius": 4 }, "speed": 0.1,
                  "gravity": 0.01, "drag": 0.5, "wind": 0.2, "size": { "value": 0.1, "curve": [[0, 1], [1, 0]] } }""");
        EffectPool p = fx.pool.playing();
        PerspectiveCamera camera = camera();
        for (int i = 0; i < 5; i++) {
            fx.pool.play("effect.many", 0f, 0f, 0f);
        }
        p.look(camera);
        p.update(1f / 60f);
        assertThat(p.count()).isEqualTo(20_000);
        float[] out = new float[p.capacity() * 4 * BillboardSource.VERTEX_FLOATS];
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 12; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < 40; i++) {
                p.update(1f / 60f);
                p.write(out, camera);
            }
            best = Math.min(best, (System.nanoTime() - start) / 40);
        }
        System.out.printf("20000 particles of effects: %.3f ms per frame (update and write, best of 12)%n", best / 1e6);
        assertThat(best).as("nanoseconds per frame").isLessThan(2_000_000L);
    }
}
