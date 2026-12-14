package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.kit.procgen.SectorGenerator;
import dev.ember3d.kit.procgen.SectorLayout;
import org.junit.jupiter.api.Test;

/** Criterion 3 (F3-044): the slice's sector rules (GD3-001) hold for 200 seeds and a few sectors each. */
class ShooterRulesTest {

    static final int SEEDS = 200;

    @Test
    void everySectorHasTwelveToFourteenRoomsWithSafeTreasureAndALockedBossRoom() {
        SectorGenerator generator = HeadlessRun.generator();
        int[][] sectors = {{0, 0}, {1, 0}, {0, -1}};
        for (long seed = 1; seed <= SEEDS; seed++) {
            for (int[] s : sectors) {
                SectorLayout l = generator.generate(seed, s[0], s[1]);
                String at = "seed " + seed + " sector " + s[0] + "," + s[1];
                assertThat(l.grid()).as(at).isEqualTo(6);
                assertThat(l.roomCount()).as(at).isBetween(12, 14);
                int safe = 0;
                int treasure = -1;
                int boss = -1;
                int deepest = 0;
                for (int i = 0; i < l.roomCount(); i++) {
                    SectorLayout.Room r = l.room(i);
                    deepest = Math.max(deepest, r.depth());
                    switch (r.role()) {
                        case "safe" -> safe++;
                        case "treasure" -> {
                            assertThat(treasure).as(at + ": one treasure room").isEqualTo(-1);
                            treasure = i;
                        }
                        case "boss" -> {
                            assertThat(boss).as(at + ": one boss room").isEqualTo(-1);
                            boss = i;
                        }
                        default -> { }
                    }
                }
                assertThat(safe).as(at + ": one safe room").isEqualTo(1);
                assertThat(treasure).as(at + ": a treasure room").isNotNegative();
                assertThat(boss).as(at + ": a boss room").isNotNegative();
                assertThat(connections(l, treasure)).as(at + ": the treasure room is a leaf").isEqualTo(1);
                // "deepest" (F3-038) attaches the boss to the deepest room with space for it, not always the deepest
                // room: on this 6 x 6 grid 269 of the 600 sectors have it deepest and 18 next to the safe room
                // (F3-044 implementation notes; for I3-560).
                assertThat(l.room(boss).depth()).as(at + ": the boss room is not the safe room").isPositive();
                assertThat(deepest).as(at).isGreaterThanOrEqualTo(l.room(boss).depth());
                int bossRoom = boss;
                assertThat(l.connections()).as(at + ": the boss room's door is locked by key.boss")
                        .filteredOn(c -> c.roomA() == bossRoom || c.roomB() == bossRoom)
                        .allSatisfy(c -> assertThat(c.lock()).isEqualTo("key.boss"));
                assertThat(l.keys()).as(at + ": the key lies in another room")
                        .anySatisfy(k -> {
                            assertThat(k.tag()).isEqualTo("key.boss");
                            assertThat(k.room()).isNotEqualTo(bossRoom);
                        });
            }
        }
    }

    static int connections(SectorLayout l, int room) {
        int n = 0;
        for (SectorLayout.Connection c : l.connections()) {
            n += c.roomA() == room || c.roomB() == room ? 1 : 0;
        }
        return n;
    }
}
