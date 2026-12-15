package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * Weapons and projectiles allocate nothing per step after warm-up when firing into open space (F3-029, criterion 7).
 * Hits are left out: each queues a {@code ProjectileImpact} record. Desktop JVM only (test code).
 */
class CombatAllocationTest extends CombatTestBase {

    @Test
    void firingIntoOpenSpaceDoesNotAllocate() {
        projectiles.warm("bullet", 200);
        for (int i = 0; i < 4; i++) {   // a pistol, a burst, a spinning ring and a shotgun
            Weapon w = weapon(shooter(i * 3f, 0f, 1));
            w.firing = true;
            w.aimZ = 1f;
            w.range = 8f;
            switch (i) {
                case 1 -> { w.burst = 3; w.rate = 2f; }
                case 2 -> { w.count = 12; w.arc = 360f; w.spin = 15f; w.rate = 3f; }
                case 3 -> { w.count = 5; w.arc = 30f; w.spread = 4f; w.rate = 2f; }
                default -> { }
            }
        }
        wall(0f, -30f, 50f, 1f);   // in the grid, never reached
        for (int i = 0; i < 600; i++) {
            step();
        }

        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        for (int i = 0; i < 2_000; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            step();
            if (i >= 1_000) {   // the first pass warms the measuring itself
                allocated += threads.getThreadAllocatedBytes(id) - before;
            }
        }

        assertThat(projectiles.active()).isGreaterThan(20);
        // The JVM's tiered JIT charges this thread one-off bytes (80 to 256) when it swaps compiled code; interpreted or
        // with the first compiler only it is exactly 0. One object per step would be 16,000 bytes or more.
        assertThat(allocated).as("bytes allocated over 1,000 steps").isLessThan(1_000L);
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
    }
}
