package dev.ember3d.collision;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.MathUtils;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The S3-07 load at the fixed step (F3-023, acceptance criterion 10): 60 movers, 300 circle casts, 100 static
 * colliders and 10 triggers. Desktop JVM only; the limit (0.2 ms per step) is the emulator target (0.5 ms) scaled
 * for desktop, as {@code PickingTest} does.
 */
class CollisionBenchmarkTest {

    private static final int MOVERS = 60;
    private static final int CASTS = 300;

    private final CollisionWorld w = new CollisionWorld();
    private final int[] movers = new int[MOVERS];
    private final RayHit hit = new RayHit();

    private void build() {
        MathUtils.random.setSeed(7);
        for (int i = 0; i < 100; i++) {   // static boxes and pillars over 32 x 32 m
            float x = -15f + (i % 10) * 3.2f;
            float z = -15f + (i / 10) * 3.2f;
            if (i % 3 == 0) {
                w.circle(x, z, 0.4f);
            } else {
                w.box(x, z, 0.5f, 0.3f, i * 17f);
            }
        }
        for (int i = 0; i < 10; i++) {
            int t = w.box(-14f + i * 3f, 16f, 1f, 0.5f, 0f);
            w.c(t).trigger = true;
        }
        for (int i = 0; i < MOVERS; i++) {
            movers[i] = w.mover(-14f + (i % 10) * 3.2f + 1.6f, -14f + (i / 10) * 3.2f + 1.6f, 0.35f);
        }
        w.step();
    }

    private void step(int frame) {
        float delta = 1f / 60f;
        for (int i = 0; i < MOVERS; i++) {
            float a = (frame + i * 7) * 0.05f;
            w.collision.move(movers[i], MathUtils.cos(a) * 3.2f * delta, MathUtils.sin(a) * 3.2f * delta);
        }
        for (int i = 0; i < CASTS; i++) {
            float a = i * 0.37f + frame * 0.01f;
            float x = -15f + (i % 20) * 1.5f;
            float z = -15f + (i / 20) * 2f;
            w.collision.circleCast(x, z, MathUtils.cos(a), MathUtils.sin(a), 16f * delta, 0.05f, 1f, ~0, hit);
        }
        w.collision.step();
    }

    @Test
    @Tag("timing")
    void theCombatLoadFitsItsBudget() {
        build();
        for (int i = 0; i < 2_000; i++) {
            step(i);
        }
        // the best of five batches: other work on a busy build machine only slows some batches down
        int steps = 500;
        double ms = Double.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < steps; i++) {
                step(i);
            }
            ms = Math.min(ms, (System.nanoTime() - start) / 1e6 / steps);
        }
        System.out.printf("collision: %.4f ms per step (60 movers, 300 casts, 100 colliders, 10 triggers)%n", ms);
        assertThat(ms).as("ms per fixed step").isLessThan(0.2);
    }

    @Test
    void movesCastsAndStepsDoNotAllocate() {
        build();
        for (int i = 0; i < 2_000; i++) {
            step(i);
        }
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 3; batch++) {   // the JVM itself may leave a few bytes in one
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 500; i++) {
                step(i);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes over 500 steps").isZero();
    }
}
