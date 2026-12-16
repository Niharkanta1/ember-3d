package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** A step is quick and makes no garbage (F3-060). The phone's budget is checked with demo-physics. */
class PhysicsStepBudgetTest {

    @Test
    void twoHundredFallingBodiesAndNoGarbage() {
        ThreadMXBean thread = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        try (Scene warm = new Scene()) {
            warm.add(Scene.ground(false), 0f, 0f, 0f);
            warm.heap(false);
            warm.seconds(5f);
        }
        try (Scene scene = new Scene()) {
            scene.add(Scene.ground(false), 0f, 0f, 0f);
            int[] heap = scene.heap(false);
            scene.steps(5);
            long[] time = new long[120];
            long garbage = thread.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < time.length; i++) {
                long start = System.nanoTime();
                scene.physics.step(Scene.STEP);
                time[i] = System.nanoTime() - start;
            }
            garbage = thread.getCurrentThreadAllocatedBytes() - garbage;
            Arrays.sort(time);
            System.out.println("falling: " + time[60] / 1e6 + " ms, garbage per step " + garbage / 120 + " B");
            assertThat(garbage / time.length).as("bytes per step").isLessThan(64L);
            assertThat(time[60] / 1e6).as("median ms falling").isLessThan(3.0);

            Vector3 out = new Vector3();
            scene.physics.getVelocity(heap[0], out);   // warms the calls
            scene.physics.addForce(heap[0], 0f, 0f, 0f);
            garbage = thread.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 100; i++) {
                scene.physics.getVelocity(heap[i], out);
                scene.physics.getSpin(heap[i], out);
                scene.physics.addForce(heap[i], 0f, 0f, 1f);
                scene.physics.addImpulse(heap[i], 0f, 0f, 1f);
                scene.physics.isAwake(heap[i]);
            }
            garbage = thread.getCurrentThreadAllocatedBytes() - garbage;
            assertThat(garbage).as("bytes for 500 calls").isLessThan(1024L);
        }
    }
}
