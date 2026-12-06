package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/**
 * Perception, brains and swarm steering allocate nothing per step after warm-up (F3-030, criterion 6): 60 swarmers
 * with senses and two-state brains hunt a player circling behind a wall. Desktop JVM only (test code).
 */
class AiAllocationTest extends AiTestBase {

    int player;
    int steps;

    @Test
    void sixtySwarmersDoNotAllocate() {
        wall(0f, 0f, 5f, 0.3f);
        buildGrid();
        brains.state("wait", (e, w, dt) -> w.get(e, Senses.class).aware ? "chase" : null)
                .state("chase", new AiState() {
                    @Override
                    public void enter(int e, dev.ember3d.ecs.World w) {
                        w.get(e, Swarm.class).active = true;
                    }

                    @Override
                    public String update(int e, dev.ember3d.ecs.World w, float dt) {
                        return w.get(e, Senses.class).aware ? null : "wait";
                    }

                    @Override
                    public void exit(int e, dev.ember3d.ecs.World w) {
                        w.get(e, Swarm.class).active = false;
                    }
                });
        player = player(0f, 5f);
        for (int i = 0; i < 60; i++) {
            int e = swarmer(-7f + (i % 10) * 1.5f, -9f + (i / 10) * 1.2f);
            world.add(e, new Brain()).state = "wait";
            senses(e).range = 30f;
        }
        for (int i = 0; i < 1_200; i++) {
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

        assertThat(swarm.fields()).isEqualTo(1);
        assertThat(allocated).as("bytes allocated over 1,000 steps").isZero();
    }

    /** One fixed step with the player circling 4 m around (0, 5), once every 160 steps. */
    private void step() {
        steps++;
        float a = steps * 1.5f * (float) Math.PI / 120f;
        Transform t = transform(player);
        t.position.set(4f * (float) Math.sin(a), 0f, 5f + 4f * (float) Math.cos(a));
        world.runPhase(Phase.FIXED, time);
        events.flush();
    }
}
