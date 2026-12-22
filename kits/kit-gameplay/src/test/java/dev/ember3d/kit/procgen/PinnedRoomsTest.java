package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Dungeons thrown round rooms that stay (F3-112, criterion 2). */
class PinnedRoomsTest {

    @Test
    void aHundredSeedsKeepThreeRooms() {
        DungeonGenerator generator = TestDungeons.generator(TestDungeons.CRYPT);
        DungeonLayout first = generator.generate(3L);
        int treasure = first.room("treasure");
        int boss = first.room("boss");
        int plain = 0;
        while (!first.room(plain).role().equals("normal") || contents(first, plain).isEmpty()) {
            plain++;
        }
        DungeonEdit edit = new DungeonEdit(first);
        DungeonLayout.Room old = first.room(plain);
        edit.setCell(plain, old.x(), old.z(), false);   // of a shape of its own
        edit.setName(plain, "The cook's");
        edit.dig(old.storey());
        DungeonLayout from = edit.done();

        for (long seed = 0; seed < 100; seed++) {
            DungeonLayout next = generator.generate(seed, from, Set.of(treasure, boss, plain));
            assertThat(DungeonCheck.check(next)).as("seed " + seed).isEmpty();
            for (int kept : new int[] {treasure, boss, plain}) {
                DungeonLayout.Room was = from.room(kept);
                int now = next.roomAt(was.middleX(), was.middleZ(), was.storey());
                DungeonLayout.Room is = next.room(now);
                assertThat(List.of(is.x(), is.z(), is.width(), is.depth(), is.role(), is.storey(), "" + is.name()))
                        .isEqualTo(List.of(was.x(), was.z(), was.width(), was.depth(), was.role(), was.storey(),
                                "" + was.name()));
                for (int z = was.z(); z < was.z() + was.depth(); z++) {
                    for (int x = was.x(); x < was.x() + was.width(); x++) {
                        assertThat(next.roomAt(x, z, was.storey()) == now)
                                .isEqualTo(from.roomAt(x, z, was.storey()) == kept);
                    }
                }
                assertThat(contents(next, now)).isEqualTo(contents(from, kept));
            }
            assertThat(next.rooms().size()).isBetween(38, 44);
        }
        assertThat(generator.generate(7L, from, Set.of()).hash()).isEqualTo(generator.generate(7L).hash());
    }

    private static List<String> contents(DungeonLayout layout, int room) {
        return layout.contents().stream().filter(c -> c.room() == room)
                .map(c -> c.prefab() + " " + c.loot() + " " + c.x() + " " + c.z() + " " + c.turns() + " " + c.seed())
                .toList();
    }
}
