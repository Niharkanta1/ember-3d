package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.scene3d.RoomGrid;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Many dungeons, looked at one by one (F3-111, criterion 1). */
class DungeonGeneratorTest {

    @ParameterizedTest
    @ValueSource(strings = {TestDungeons.CELLAR, TestDungeons.CRYPT, TestDungeons.VAULTS})
    void aThousandSeedsKeepTheRules(String json) {
        DungeonGenerator generator = TestDungeons.generator(json);
        DungeonRules rules = generator.rules();
        Set<Long> hashes = new HashSet<>();
        int attempts = 0;
        for (long seed = 0; seed < 1000; seed++) {
            DungeonLayout layout = generator.generate(seed);
            attempts += layout.attempt();
            hashes.add(layout.hash());
            assertThat(DungeonCheck.check(layout)).as("seed " + seed).isEmpty();
            assertThat(layout.rooms().size()).isBetween(rules.rooms().min(), rules.rooms().max());
            for (DungeonRules.Role role : rules.roles()) {
                long count = layout.rooms().stream().filter(r -> r.role().equals(role.role())).count();
                assertThat(count).as(role + ", seed " + seed).isBetween((long) role.count().min(),
                        (long) role.count().max());
            }
            for (DungeonLayout.Room room : layout.rooms()) {
                look(layout, room);
            }
            for (DungeonLayout.Content content : layout.contents()) {
                assertThat(layout.roomAt(content.x(), content.z(), layout.room(content.room()).storey()))
                        .isEqualTo(content.room());
            }
        }
        assertThat(hashes).hasSizeGreaterThan(998);
        assertThat(attempts).as("attempts thrown away").isLessThan(1000);
        System.out.println(attempts + " attempts thrown away");
    }

    private static void look(DungeonLayout layout, DungeonLayout.Room room) {
        DungeonRules rules = layout.rules();
        DungeonRules.Role role = rules.role(room.role());
        if (role != null && role.size() != null && room.module() == null) {
            assertThat(role.size().has(room.width()) && role.size().has(room.depth())).isTrue();
        }
        if (role != null && role.storey() >= 0) {
            assertThat(room.storey()).isEqualTo(role.storey());
        }
        List<DungeonLayout.Door> doors = layout.doorsOf(room.index());
        assertThat(doors).isNotEmpty().allSatisfy(d -> {
            assertThat(d.lock()).isEqualTo(role == null ? null : role.lock());
            if (room.module() != null) {   // at one of its sockets, turned with it
                assertThat(IntStream.range(0, room.module().socketCount()).mapToObj(room.module()::socket)
                        .anyMatch(s -> room.moduleX() + RoomGrid.turnX(s.cellX(), s.cellZ(),
                                room.turns()) == d.x() && room.moduleZ() + RoomGrid.turnZ(s.cellX(),
                                s.cellZ(), room.turns()) == d.z()
                                && RoomGrid.turnSide(s.side(), room.turns()) == d.side())).isTrue();
            }
        });
        for (int z = room.z() - rules.border(); z < room.z() + room.depth() + rules.border(); z++) {
            for (int x = room.x() - rules.border(); x < room.x() + room.width() + rules.border(); x++) {
                int at = layout.at(x, z, room.storey());
                assertThat(at == DungeonLayout.NOTHING || at == DungeonLayout.CORRIDOR
                        || layout.roomAt(x, z, room.storey()) == room.index()).isTrue();
            }
        }
    }

    @Test
    void theSameSeedGivesTheSameDungeonAndOtherContentsLeaveItsRoomsAlone() {
        DungeonLayout one = TestDungeons.generator(TestDungeons.CRYPT).generate(5);
        assertThat(TestDungeons.generator(TestDungeons.CRYPT).generate(5).hash()).isEqualTo(one.hash());

        DungeonLayout other = TestDungeons.generator(TestDungeons.CRYPT.replace("\"every\": 20", "\"every\": 5"))
                .generate(5);
        assertThat(other.contents().size()).isGreaterThan(one.contents().size());
        assertThat(other.rooms()).isEqualTo(one.rooms());
        assertThat(other.doors()).isEqualTo(one.doors());
        assertThat(other.keys()).isEqualTo(one.keys());
        assertThat(one.contents()).allSatisfy(c -> assertThat(c.prefab() == null).isEqualTo(c.loot() != null));
        assertThat(one.roomKey(3)).isEqualTo("d5r3");
    }

    @Test
    void theBossIsFarAndTheTreasureOffTheWay() {
        DungeonGenerator generator = TestDungeons.generator(TestDungeons.CRYPT);
        for (long seed = 0; seed < 50; seed++) {
            DungeonLayout layout = generator.generate(seed);
            DungeonLayout.Room boss = layout.room(layout.room("boss"));
            DungeonLayout.Room start = layout.room(layout.start());
            DungeonWays ways = new DungeonWays(layout);
            ways.walk(start.middleX(), start.middleZ(), start.storey(), lock -> true);
            assertThat(boss.distance()).isEqualTo(ways.steps(boss));
            boolean[] main = ways.through(boss, layout.rooms());
            assertThat(main[start.index()] && main[boss.index()]).isTrue();
            assertThat(layout.rooms()).filteredOn(r -> r.role().equals("treasure"))
                    .allSatisfy(r -> assertThat(main[r.index()]).isFalse());
        }
    }

    @Test
    void rulesThatCannotBeMetSayWhich() {
        assertThatThrownBy(() -> TestDungeons.generator("{ \"version\": 1, \"size\": [30, 30], \"rooms\": 20, "
                + "\"roomSize\": 10, \"roles\": [ { \"role\": \"start\", \"place\": \"start\" } ], "
                + "\"tiles\": { \"set\": \"s\" } }").generate(1))
                .isInstanceOf(ProcgenException.class).hasMessageContaining("\"rooms\": only")
                .hasMessageContaining("of at least 20");
        assertThatThrownBy(() -> TestDungeons.generator(TestDungeons.CELLAR.replace("\"place\": \"far\"",
                "\"place\": \"aside\", \"count\": 5").replace("[6, 8]", "6")).generate(1)).hasMessageContaining("boss");
        assertThatThrownBy(() -> new DungeonGenerator(TestDungeons.rules(TestDungeons.VAULTS), List.of()))
                .hasMessageContaining("room.den").hasMessageContaining("room.hall");
    }

    @Test
    void fortyRoomsAreQuick() {
        DungeonGenerator generator = TestDungeons.generator(TestDungeons.CRYPT);
        for (long seed = 0; seed < 100; seed++) {
            generator.generate(seed);
        }
        long start = System.nanoTime();
        for (long seed = 100; seed < 150; seed++) {
            generator.generate(seed);
        }
        double each = (System.nanoTime() - start) / 50 / 1e6;
        System.out.printf("40 rooms: %.1f ms%n", each);
        assertThat(each).isLessThan(20.0);
    }
}
