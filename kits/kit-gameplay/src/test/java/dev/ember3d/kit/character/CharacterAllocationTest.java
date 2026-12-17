package dev.ember3d.kit.character;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.World;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * The character systems allocate nothing per step (F3-028, criterion 8): walking into walls, turning, knockback and
 * twin-stick control with aim snapping. Desktop JVM only (test code). Dodges are left out: each queues one event.
 */
class CharacterAllocationTest {

    @Test
    void motorAndControlDoNotAllocatePerStep() {
        TwinStickControlTest.loadNatives();
        TwinStickControlTest t = new TwinStickControlTest();
        t.target(1f, 6f, 2);
        t.target(-3f, 2f, 2);
        int other = t.character(2f, 2f);
        for (int i = 0; i < 2_000; i++) {   // warm-up
            step(t, other, i);
        }

        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;   // of the best of some batches: the JVM compiles now and then
        for (int batch = 0; batch < 8; batch++) {
            long sum = 0;
            for (int i = 0; i < 1_000; i++) {
                input(t, other, i);
                long before = threads.getThreadAllocatedBytes(id);
                phases(t);
                sum += threads.getThreadAllocatedBytes(id) - before;
            }
            allocated = Math.min(allocated, sum);
        }

        assertThat(allocated).as("bytes allocated over 1,000 steps").isZero();
    }

    private static void step(TwinStickControlTest t, int other, int i) {
        input(t, other, i);
        phases(t);
    }

    private static void input(TwinStickControlTest t, int other, int i) {
        t.pad.rightStick((i & 1) == 0 ? 0.8f : 0f, 0.6f);
        t.pad.set("PAD_LSTICK_RIGHT", (i / 30) % 2 == 0 ? 1f : 0f);
        t.pad.set("PAD_LSTICK_LEFT", (i / 30) % 2 == 0 ? 0f : 1f);
        t.input.beginFrame();
        CharacterMotor m = t.motor(other);
        m.moveX = (i / 40) % 2 == 0 ? 1f : -1f;
        m.faceZ = (i / 25) % 2 == 0 ? 1f : -1f;
        if (i % 50 == 0) {
            m.knockback(0.3f, -0.2f);
            t.health.damage(other, 0, World.NONE, 0f, 0f, 0f);   // refused: amount 0, no event
        }
    }

    private static void phases(TwinStickControlTest t) {
        t.world.runPhase(Phase.INPUT, t.time);
        t.world.runPhase(Phase.FIXED, t.time);
    }
}
