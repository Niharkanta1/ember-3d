package dev.ember3d.demo.fps;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.CoverKind;
import dev.ember3d.kit.ai.CoverSpot;
import dev.ember3d.kit.ai.CoverUser;
import dev.ember3d.kit.ai.CoverWish;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Squad;
import dev.ember3d.kit.ai.SquadMember;
import dev.ember3d.kit.ai.SquadRole;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Cover and squads (F3-130, criteria 1 to 5). */
class CoverTest {

    static {
        GdxNativesLoader.load();
    }

    @Test
    void theFinderFindsTheFourSidesOfEachCrateAndNoWalls() {
        try (Fight f = new Fight().crates().begin()) {
            int low = 0;
            int high = 0;
            List<String> all = new ArrayList<>();
            int[] sides = new int[4];
            for (int i = 0; i < f.cover.size(); i++) {
                Vector3 p = f.cover.place(i, new Vector3());
                Vector3 to = f.cover.facing(i, new Vector3());
                all.add(f.cover.kind(i) + " " + p + " to " + to);
                assertThat(Math.max(Math.abs(p.x), Math.abs(p.z))).as("no place at a wall: " + p).isLessThan(8f);
                sides[(p.x > 0 ? 1 : 0) + (p.z > 0 ? 2 : 0)]++;
                low += f.cover.kind(i) == CoverKind.LOW ? 1 : 0;
                high += f.cover.kind(i) == CoverKind.HIGH ? 1 : 0;
            }
            assertThat(Arrays.stream(sides).boxed().toList())
                    .as(String.join("\n", all)).allMatch(n -> n >= 4);
            for (float[] c : new float[][] {{-4.3f, -4.3f}, {4.3f, -4.3f}, {-4.3f, 4.3f}, {4.3f, 4.3f}}) {
                for (int side = 0; side < 4; side++) {
                    float dx = side == 0 ? 1f : side == 1 ? -1f : 0f;
                    float dz = side == 2 ? 1f : side == 3 ? -1f : 0f;
                    boolean found = false;
                    for (int i = 0; i < f.cover.size(); i++) {
                        Vector3 p = f.cover.place(i, new Vector3()).sub(c[0], 0f, c[1]);
                        found |= p.x * dx + p.z * dz > 0.9f && p.len() < 1.8f
                                && f.cover.facing(i, new Vector3()).dot(-dx, 0f, -dz) > 0.7f;
                    }
                    assertThat(found).as("side " + side + " of the crate at " + c[0] + ", " + c[1] + " of\n"
                            + String.join("\n", all)).isTrue();
                }
            }
            assertThat(low).isGreaterThanOrEqualTo(8);
            assertThat(high).isGreaterThanOrEqualTo(8);
        }
    }

    @Test
    void underFireItIsHiddenWithinFourSeconds() {
        RandomXS128 random = new RandomXS128(5);
        List<String> late = new ArrayList<>();
        for (int run = 0; run < 20; run++) {
            try (Fight f = new Fight().crates().begin()) {
                f.player(random.nextFloat() * 4f - 2f, random.nextFloat() * 4f - 2f);
                float a = random.nextFloat() * 6.28f;
                int enemy = f.enemy((float) Math.sin(a) * 9f, (float) Math.cos(a) * 9f, 0);
                f.world.get(enemy, CoverUser.class).hideSeconds = 1000f;   // it only hides
                Vector3 from = new Vector3(f.at(enemy));
                int steps = 0;
                while (steps < 240 && (steps < 30 || f.seen(enemy))) {
                    f.step();
                    steps++;
                }
                if (steps == 240) {
                    late.add("run " + run + " from " + from + " at " + f.at(enemy) + ", player " + f.at(f.player)
                            + ", spot " + f.world.get(enemy, CoverUser.class).spot.place + " "
                            + f.world.get(enemy, dev.ember3d.kit.ai.Brain.class).state);
                }
            }
        }
        assertThat(late).isEmpty();
    }

    @Test
    void twoNeverHaveOnePlaceAndTheDeadGiveTheirsBack() {
        try (Fight f = new Fight().crates().begin()) {
            f.player(0f, 0f);
            int a = f.enemy(-9f, -9f, 0);
            int b = f.enemy(-9.5f, -8f, 0);
            Vector3 eye = new Vector3(0f, 1.5f, 0f);
            CoverSpot first = new CoverSpot();
            CoverSpot second = new CoverSpot();
            f.step();
            assertThat(f.cover.find(a, eye, new CoverWish(), first)).isTrue();
            assertThat(f.cover.find(b, eye, new CoverWish(), second)).isTrue();
            assertThat(second.point).isNotEqualTo(first.point);
            assertThat(f.cover.user(first.point)).isEqualTo(a);
            f.world.get(a, Health.class).dead = true;
            assertThat(f.cover.user(first.point)).isEqualTo(World.NONE);
            assertThat(f.cover.find(b, eye, new CoverWish(), second)).isTrue();
            assertThat(second.point).as("the better one is free now").isEqualTo(first.point);
        }
    }

    @Test
    void neverMoreThanTwoOfSixShootAndAllGetTheirTurn() {
        try (Fight f = new Fight().crates().begin()) {
            f.player(0f, 0f);
            int[] six = new int[6];
            int[] shots = new int[6];
            for (int i = 0; i < 6; i++) {
                six[i] = f.enemy(-9f + 3.5f * i, i % 2 == 0 ? -9f : 9f, 0);
            }
            Squad squad = f.squads.squad(0);
            int most = 0;
            for (int s = 0; s < 120 * 60; s++) {
                f.step();
                int firing = 0;
                for (int i = 0; i < 6; i++) {
                    if (f.world.get(six[i], Intent.class).firing) {
                        firing++;
                        shots[i]++;
                    }
                }
                most = Math.max(most, firing);
                assertThat(firing).isLessThanOrEqualTo(2);
                assertThat(squad.shooting()).isLessThanOrEqualTo(2);
            }
            assertThat(most).isEqualTo(2);
            assertThat(Arrays.stream(shots).boxed().toList())
                    .as("steps of firing: " + Arrays.toString(shots))
                    .allMatch(n -> n > 60);
            Health h = f.world.get(f.player, Health.class);
            assertThat(h.current).as("they hit").isLessThan(h.max - 50).isNotNegative();
        }
    }

    @Test
    @Tag("timing")
    void waitingInCoverMakesNoGarbageAndEightCostLittle() {
        try (Fight f = new Fight().crates().begin()) {
            f.player(0f, 0f);
            for (int i = 0; i < 8; i++) {
                int e = f.enemy(-9f + 2.5f * i, i % 2 == 0 ? -9f : 9f, i / 4);
                f.world.get(e, CoverUser.class).hideSeconds = 1000f;
            }
            for (int i = 0; i < 900; i++) {
                f.step();
            }
            var threads = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
            long id = Thread.currentThread().getId();
            long[] bytes = new long[600];
            long[] nanos = new long[600];
            for (int i = 0; i < bytes.length; i++) {
                long before = threads.getThreadAllocatedBytes(id);
                long start = System.nanoTime();
                f.fixed();
                nanos[i] = System.nanoTime() - start;
                bytes[i] = threads.getThreadAllocatedBytes(id) - before;
            }
            Arrays.sort(bytes);
            Arrays.sort(nanos);
            System.out.printf("F3-130: a step of 8 in cover, with physics: median %.3f ms, 99 of 100 under %.3f ms%n",
                    nanos[300] / 1e6, nanos[594] / 1e6);
            assertThat(bytes[300]).as("bytes of an ordinary step").isLessThan(64L);
            assertThat(nanos[300] / 1e6).isLessThan(2.0);
        }
    }

    @Test
    void whatOneSeesTheOthersKnowLaterAndTheFarthestFlanks() {
        try (Fight f = new Fight().begin()) {
            f.block(-11f, 3f, 6f, 11f, 6.5f);   // only the one before the wall sees the player
            f.player(0f, -4f);
            int sees = f.enemy(0f, 4f, 3);
            int near = f.enemy(1f, 9f, 3);
            int far = f.enemy(-9f, 10f, 3);
            Senses told = f.world.get(near, Senses.class);
            int steps = 0;
            while (!f.world.get(sees, Senses.class).aware) {
                f.step();
                assertThat(++steps).isLessThan(120);
            }
            assertThat(told.aware).as("not at once").isFalse();
            for (int i = 0; i < 60; i++) {
                f.step();
            }
            assertThat(told.aware).isTrue();
            assertThat(told.target).isEqualTo(f.player);
            assertThat(new Vector3(told.lastX, 0f, told.lastZ).dst(f.at(f.player))).isLessThan(0.5f);
            for (int i = 0; i < 260; i++) {
                f.step();
            }
            assertThat(Arrays.asList(role(f, sees), role(f, near), role(f, far)))
                    .containsOnlyOnce(SquadRole.FLANK, SquadRole.SUPPRESS);
            f.world.get(sees, Health.class).dead = true;
            f.step();
            assertThat(f.squads.squad(3).size()).isEqualTo(2);
        }
    }

    private static SquadRole role(Fight f, int entity) {
        return f.world.get(entity, SquadMember.class).role;
    }

    @Test
    void whoIsFlankedChangesItsPlaceOrShoots() {
        try (Fight f = new Fight().crates().begin()) {
            f.player(0f, 0f);
            int enemy = f.enemy(-9f, -8f, 0);
            CoverUser u = f.world.get(enemy, CoverUser.class);
            u.hideSeconds = 1000f;
            for (int i = 0; i < 300; i++) {
                f.step();
            }
            int was = u.spot.point;
            assertThat(was).isNotNegative();
            assertThat(f.seen(enemy)).isFalse();
            Vector3 behind = f.cover.facing(was, new Vector3()).scl(-3.5f).add(u.spot.place);
            f.world.get(f.player, dev.ember3d.ecs.Transform.class).teleport(behind.x, 0f, behind.z);
            boolean reacts = false;
            for (int i = 0; i < 120 && !reacts; i++) {
                f.step();
                reacts = f.world.get(enemy, Intent.class).firing || u.spot.point != was;
            }
            assertThat(reacts).as("player at " + behind + ", enemy at " + f.at(enemy)).isTrue();
        }
    }
}
