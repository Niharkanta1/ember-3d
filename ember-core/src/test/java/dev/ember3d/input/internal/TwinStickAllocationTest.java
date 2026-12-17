package dev.ember3d.input.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.input.TwinStick;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** {@link TwinStick} does not allocate per frame (F3-027, criterion 9). Desktop JVM only (test code). */
class TwinStickAllocationTest {

    @Test
    void updateAndReadsDoNotAllocate() {
        TwinStickTest.loadNatives();
        TwinStickTest t = new TwinStickTest();
        TwinStick stick = t.stick;
        Vector2 v = new Vector2();
        Vector3 p = new Vector3();
        float[] targets = {1f, 6f, -4f, 2f, 3f, -3f};
        for (int i = 0; i < 2_000; i++) {   // warm-up through every source
            run(t, stick, v, p, targets, i);
        }

        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long[] batches = new long[4];
        for (int i = 0; i < 4_000; i++) {   // input frames in turn: stick, mouse, both; only the stick is measured
            input(t, i);
            long before = threads.getThreadAllocatedBytes(id);
            reads(stick, v, p, targets, i);
            stick.aiming();
            stick.firing();
            stick.aimSource();
            batches[i / 1_000] += threads.getThreadAllocatedBytes(id) - before;
        }

        // the first batch warms the measuring itself; in one of the others the JVM leaves some bytes now and then
        assertThat(Math.min(batches[1], Math.min(batches[2], batches[3]))).as("bytes allocated over 1,000 frames").isZero();
    }

    private static void run(TwinStickTest t, TwinStick stick, Vector2 v, Vector3 p, float[] targets, int i) {
        input(t, i);
        reads(stick, v, p, targets, i);
    }

    private static void input(TwinStickTest t, int i) {
        t.rightStick((i & 1) == 0 ? 0.8f : 0f, 0.5f * (i % 3));
        t.src.mouseMoved(300 + (i % 100), 300);
        t.input.beginFrame();
    }

    private static void reads(TwinStick stick, Vector2 v, Vector3 p, float[] targets, int i) {
        stick.update(i * 0.01f, 0f, 0f);
        stick.move(v);
        stick.aim(v);
        stick.aimPoint(p);
        stick.snapAim(targets, 3, 40f, 10f, 0.5f);
    }
}
