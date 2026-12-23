package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.kit.selection.Order;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Groups that walk (F3-146, criteria 1, 2, 3, 5 and 6). */
class GroupMoveTest {

    private static IntArray troop(StrategyWorld w, int n, float x, float z, Random random) {
        IntArray all = new IntArray();
        int across = (int) Math.ceil(Math.sqrt(n));
        for (int i = 0; i < n; i++) {
            all.add(w.unit(x + (i % across - across / 2f) * 1.2f + random.nextFloat() * 0.3f,
                    z + (i / across - across / 2f) * 1.2f + random.nextFloat() * 0.3f));
        }
        return all;
    }

    /** Steps until nobody has an order; counts how long two of them stand in each other. */
    private static int walk(StrategyWorld w, IntArray all, int most, String what) {
        Map<Long, Integer> pairs = new HashMap<>();
        for (int s = 0; s < most; s++) {
            w.steps(1);
            for (int i = 0; i < all.size; i++) {
                for (int k = i + 1; k < all.size; k++) {
                    int a = all.get(i);
                    int b = all.get(k);
                    long key = (long) a << 32 | b;
                    float dx = w.x(a) - w.x(b);
                    float dz = w.z(a) - w.z(b);
                    if (dx * dx + dz * dz < 0.72f * 0.72f) {
                        int steps = pairs.merge(key, 1, Integer::sum);
                        assertThat(steps).as("%s, step %s: %s and %s stand in each other", what, s, a, b)
                                .isLessThanOrEqualTo(60);
                    } else {
                        pairs.remove(key);
                    }
                }
            }
            if (w.done.size + w.failed.size >= all.size) {
                return s;
            }
        }
        return most;
    }

    @Test
    void aHundredGoThroughAGap() {
        for (int seed = 1; seed <= 20; seed++) {
            StrategyWorld w = new StrategyWorld(80).ready();
            w.wall(39, 1, 40, 37);
            w.wall(39, 42, 40, 78);
            IntArray all = troop(w, 100, 22f, 25f + seed, new Random(seed));
            w.orders.give(all, Order.at(Order.MOVE, 60f, 40f), false);
            int steps = walk(w, all, 3600, "seed " + seed);
            assertThat(w.done.size).as("seed %s after %s steps, failed %s", seed, steps, w.failed.size).isEqualTo(100);
            for (int i = 0; i < 100; i++) {
                assertThat(w.distance(all.get(i), 60f, 40f)).as("seed %s", seed).isLessThan(11f);
            }
        }
    }

    @Test
    void twoGroupsWalkThroughEachOther() {
        for (int seed = 1; seed <= 5; seed++) {
            StrategyWorld w = new StrategyWorld(80).ready();
            Random random = new Random(seed);
            IntArray a = troop(w, 50, 20f, 40f, random);
            IntArray b = troop(w, 50, 60f, 40f, random);
            w.orders.give(a, Order.at(Order.MOVE, 60f, 40f), false);
            w.orders.give(b, Order.at(Order.MOVE, 20f, 40f), false);
            IntArray all = new IntArray(a);
            all.addAll(b);
            walk(w, all, 2400, "seed " + seed);
            assertThat(w.done.size).as("seed %s", seed).isEqualTo(100);
            for (int i = 0; i < 50; i++) {
                assertThat(w.distance(a.get(i), 60f, 40f)).isLessThan(9f);
                assertThat(w.distance(b.get(i), 20f, 40f)).isLessThan(9f);
            }
        }
    }

    @Test
    void aBuildingPutInTheWayIsWalkedRound() {
        StrategyWorld w = new StrategyWorld(60).ready();
        IntArray all = troop(w, 20, 12f, 30f, new Random(3));
        w.orders.give(all, Order.at(Order.MOVE, 48f, 30f), false);
        w.steps(200);
        w.wall(28, 20, 32, 40);
        w.wall((int) w.x(all.get(7)), (int) w.z(all.get(7)), (int) w.x(all.get(7)), (int) w.z(all.get(7)));
        walk(w, all, 2400, "building");
        assertThat(w.done.size).isEqualTo(20);
        for (int i = 0; i < 20; i++) {
            assertThat(w.distance(all.get(i), 48f, 30f)).isLessThan(6f);
        }
    }

    /** The way is three times the straight line, and leads away from the goal for long (F3-151). */
    @Test
    void aLongWayRoundIsNotGivenUp() {
        StrategyWorld w = new StrategyWorld(100).ready();
        w.wall(0, 50, 92, 50);
        IntArray all = troop(w, 8, 12f, 44f, new Random(5));
        w.orders.give(all, Order.at(Order.MOVE, 12f, 56f), false);
        walk(w, all, 6000, "round");
        assertThat(w.failed.size).isZero();
        for (int i = 0; i < 8; i++) {
            assertThat(w.distance(all.get(i), 12f, 56f)).isLessThan(5f);
        }
    }

    @Test
    void whatCannotBeReachedEndsBesideIt() {
        for (int n : new int[] {1, 12}) {
            StrategyWorld w = new StrategyWorld(60).ready();
            w.wall(30, 10, 50, 10);
            w.wall(30, 30, 50, 30);
            w.wall(30, 10, 30, 30);
            w.wall(50, 10, 50, 30);
            IntArray all = troop(w, n, 12f, 20f, new Random(4));
            w.orders.give(all, Order.at(Order.MOVE, 36f, 20f), false);
            walk(w, all, 2400, "closed");
            assertThat(w.failed.size).as("%s units", n).isEqualTo(n);
            for (int i = 0; i < n; i++) {
                assertThat(w.distance(all.get(i), 29f, 20f)).isLessThan(5f);
            }
        }
    }

    @Test
    void theSameStartEndsTheSame() {
        float[][] end = new float[2][];
        for (int run = 0; run < 2; run++) {
            StrategyWorld w = new StrategyWorld(80).ready();
            w.wall(39, 1, 40, 37);
            w.wall(39, 42, 40, 78);
            Random random = new Random(9);
            IntArray a = troop(w, 40, 20f, 40f, random);
            IntArray b = troop(w, 40, 60f, 40f, random);
            w.orders.give(a, Order.at(Order.MOVE, 60f, 40f), false);
            w.orders.give(b, Order.at(Order.PATROL, 20f, 40f), false);
            w.steps(900);
            a.addAll(b);
            end[run] = new float[a.size * 2];
            for (int i = 0; i < a.size; i++) {
                end[run][i * 2] = w.x(a.get(i));
                end[run][i * 2 + 1] = w.z(a.get(i));
            }
        }
        assertThat(end[0]).containsExactly(end[1]);
    }

    @Test
    void patrolHoldAndStop() {
        StrategyWorld w = new StrategyWorld(60).ready();
        IntArray all = troop(w, 4, 15f, 15f, new Random(5));
        w.orders.give(all, Order.at(Order.PATROL, 35f, 15f), false);
        int there = 0;
        int back = 0;
        for (int i = 0; i < 1800; i++) {
            w.steps(1);
            there += w.x(all.first()) > 32f ? 1 : 0;
            back += there > 0 && w.x(all.first()) < 18f ? 1 : 0;
        }
        assertThat(there).isPositive();
        assertThat(back).isPositive();
        assertThat(w.done.size).isZero();
        w.orders.give(all, Order.of(Order.STOP), false);
        w.steps(60);
        float x = w.x(all.first());
        w.steps(120);
        assertThat(w.x(all.first())).isCloseTo(x, org.assertj.core.api.Assertions.within(0.05f));

        int stone = w.unit(30f, 40f);
        w.orders.give(stone, Order.of(Order.HOLD), false);
        IntArray others = troop(w, 25, 15f, 40f, new Random(6));
        w.orders.give(others, Order.at(Order.MOVE, 45f, 40f), false);
        w.steps(900);
        assertThat(w.distance(stone, 30f, 40f)).isLessThan(0.01f);
        assertThat(w.done.size).isEqualTo(25);
    }

    @Test
    void aSystemSendsOneAndGivesItBack() {
        StrategyWorld w = new StrategyWorld(60).ready();
        w.wall(20, 10, 20, 50);
        w.wall(40, 28, 44, 32);   // a building: the way ends beside it
        int e = w.unit(10f, 30f);
        w.orders.give(e, Order.at(Order.MOVE, 10f, 50f), false);
        w.steps(10);
        w.moving.walk(e, 42.5f, 30.5f, 1f);
        for (int i = 0; i < 1500 && !w.moving.arrived(e); i++) {
            w.steps(1);
        }
        assertThat(w.moving.arrived(e)).isTrue();
        assertThat(w.distance(e, 42.5f, 30.5f)).isLessThan(5f);
        assertThat(w.done.size).isZero();
        w.moving.stand(e, 0f, 30f);
        w.steps(60);
        assertThat(w.moving.turnLeft(e)).isZero();
        w.moving.release(e);
        w.steps(1500);
        assertThat(w.distance(e, 10f, 50f)).isLessThan(0.3f);
        assertThat(w.done.size).isEqualTo(1);
    }

    /** Found by a village of F3-149: some leaned on the corner of a house for hours. */
    @Test
    void nobodyIsCaughtOnTheCornersOfAVillage() {
        StrategyWorld v = new StrategyWorld(40);
        v.ready();
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 40; i++) {
            int x = 3 + 4 * random.nextInt(8) + random.nextInt(2);
            int z = 3 + 4 * random.nextInt(8) + random.nextInt(2);
            v.wall(x, z, x + 1 + random.nextInt(2), z + 1);
        }
        for (int i = 0; i < 12; i++) {
            int e = v.unit(1.5f, 1.5f + 3 * i);
            int caught = 0;
            for (int walk = 0; walk < 40; walk++) {
                int x = 1 + random.nextInt(38);
                int z = 1 + random.nextInt(38);
                if (!v.grid.isWalkable(x, z)) {
                    continue;
                }
                v.moving.walk(e, x + 0.5f, z + 0.5f, 0.3f);
                int s = 0;
                for (; s < 1200 && !v.moving.arrived(e) && v.u(e).state != Unit.State.STUCK; s++) {
                    v.steps(1);
                }
                if (!v.moving.arrived(e)) {
                    caught++;
                }
            }
            assertThat(caught).isZero();
            v.world.destroy(e);
        }
    }
}
