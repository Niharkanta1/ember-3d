package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.selection.Order;
import java.util.Random;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Standing in order (F3-146, criterion 4), and a step without garbage. */
class FormationTest {

    @Test
    void theyStandInTheirPlacesAndFaceTheWayAskedFor() {
        for (Formation f : Formation.values()) {
            for (int n : new int[] {7, 40}) {
                StrategyWorld w = new StrategyWorld(80).ready();
                Random random = new Random(n);
                IntArray all = new IntArray();
                for (int i = 0; i < n; i++) {
                    int e = w.unit(15f + random.nextFloat() * 14f, 15f + random.nextFloat() * 14f);
                    w.u(e).rank = i % 3 == 0 ? 1 : 0;
                    all.add(e);
                }
                w.orders.give(all, GroupMoveSystem.march(Order.MOVE, 50f, 50f, f, 90f, true), false);
                w.steps(1);
                float[] places = new float[n * 2];
                for (int i = 0; i < n; i++) {
                    places[i * 2] = w.u(all.get(i)).slotX;
                    places[i * 2 + 1] = w.u(all.get(i)).slotZ;
                }
                for (int s = 0; s < 2400 && w.done.size < n; s++) {
                    w.steps(1);
                }
                assertThat(w.done.size).as("%s of %s", f, n).isEqualTo(n);
                w.steps(60);
                int good = 0;
                float front = 0f;
                float behind = 0f;
                for (int i = 0; i < n; i++) {
                    int e = all.get(i);
                    boolean there = w.distance(e, places[i * 2], places[i * 2 + 1]) < 0.5f;
                    good += there && Math.abs(GroupMoveSystem.wrap(w.u(e).yaw - 90f)) < 2f ? 1 : 0;
                    if (w.u(e).rank == 0) {
                        front += w.x(e);
                    } else {
                        behind += w.x(e);
                    }
                }
                assertThat(good).as("%s of %s", f, n).isGreaterThanOrEqualTo((int) Math.ceil(n * 0.95));
                int shooters = (n + 2) / 3;
                assertThat(front / (n - shooters)).as("%s of %s", f, n).isGreaterThan(behind / shooters);
            }
        }
    }

    @Test
    @Tag("timing")
    void fiveHundredStayUnderAMillisecond() {
        StrategyWorld w = new StrategyWorld(128).ready();
        IntArray[] sides = {new IntArray(), new IntArray()};
        for (int i = 0; i < 500; i++) {
            sides[i & 1].add(w.unit((i % 2 == 0 ? 15f : 80f) + i / 2 % 18 * 1.2f, 55f + i / 36 * 1.2f));
        }
        w.orders.give(sides[0], Order.at(Order.PATROL, 95f, 60f), false);
        w.orders.give(sides[1], Order.at(Order.PATROL, 25f, 60f), false);
        w.steps(600);
        double best = Double.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            long before = System.nanoTime();
            for (int i = 0; i < 300; i++) {
                w.world.runPhase(dev.ember3d.core.Phase.FIXED, w.time);
            }
            best = Math.min(best, (System.nanoTime() - before) / 300 / 1e6);
        }
        System.out.println("500 units walking: " + best + " ms a step");
        assertThat(best).isLessThan(1.0);
    }

    @Test
    void aStepMakesNoGarbage() {
        StrategyWorld w = new StrategyWorld(128).ready();
        IntArray a = new IntArray();
        for (int i = 0; i < 200; i++) {
            a.add(w.unit(20f + i % 20 * 1.2f, 20f + i / 20 * 1.2f));
        }
        w.orders.give(a, Order.at(Order.PATROL, 90f, 90f), false);
        w.steps(4000);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean)
                java.lang.management.ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long least = Long.MAX_VALUE;
        for (int batch = 0; batch < 3; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 300; i++) {
                w.world.runPhase(dev.ember3d.core.Phase.FIXED, w.time);
            }
            least = Math.min(least, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(least).isLessThan(300);
    }
}
