package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.RoomGrid;
import java.util.List;
import org.junit.jupiter.api.Test;

/** A dungeon drawn by hand, and its file (F3-112). */
class DungeonEditTest {

    private static final String RULES = """
            { "version": 1, "size": [40, 30], "storeys": 2, "rooms": [3, 10], "corridor": 2,
              "roles": [ { "role": "start", "place": "start" }, { "role": "boss", "place": "far", "lock": "key.a" } ],
              "contents": { "normal": [ { "prefab": "prefab.rat", "count": 3 } ] },
              "tiles": { "set": "s" } }""";
    private final DungeonRules rules = TestDungeons.rules(RULES);

    /** Start and a room below, the boss above, stairs between them. */
    private DungeonEdit three() {
        DungeonEdit edit = new DungeonEdit(rules);
        edit.addRoom(0, 2, 2, 5, 5, "start");
        edit.addRoom(0, 14, 2, 5, 5, "normal");
        edit.addRoom(1, 26, 14, 6, 6, "boss");
        int stairs = edit.addStairs(0, 20, 20, 0);
        edit.join(0, 1);
        edit.join(1, -1 - stairs);
        edit.join(2, -1 - stairs);
        return edit;
    }

    private static List<DungeonCheck.Kind> kinds(DungeonLayout layout) {
        return DungeonCheck.check(layout).stream().map(DungeonCheck.Problem::kind).toList();
    }

    @Test
    void roomsAreDrawnJoinedAndLocked() {
        DungeonEdit edit = three();
        assertThat(kinds(edit.done())).containsExactly(DungeonCheck.Kind.NO_KEY);
        edit.throwKeys(1L);
        edit.throwContents(-1, 1L);
        DungeonLayout done = edit.done();
        assertThat(DungeonCheck.check(done)).isEmpty();
        assertThat(done.keys()).singleElement().satisfies(k -> assertThat(k.room()).isEqualTo(1));
        assertThat(done.contents()).hasSize(3).allSatisfy(c -> assertThat(c.room()).isEqualTo(1));
        assertThat(done.room(2).distance()).isGreaterThan(done.room(1).distance());

        DungeonCheck.Way way = DungeonCheck.way(done);
        assertThat(way.complete()).isTrue();
        assertThat(way.cells()).anySatisfy(c -> assertThat(c).containsExactly(done.keys().get(0).x(),
                done.keys().get(0).z(), 0));
        assertThat(way.cells().get(way.cells().size() - 1)).containsExactly(done.room(2).middleX(),
                done.room(2).middleZ(), 1);
    }

    @Test
    void aRoomThatMovesTakesItsCorridorsAlong() {
        DungeonEdit edit = three();
        edit.throwKeys(1L);
        DungeonLayout before = edit.done();
        edit.moveRoom(1, 3, 4);
        DungeonLayout after = edit.done();
        assertThat(after.room(1).x()).isEqualTo(17);
        assertThat(after.keys().get(0).x()).isEqualTo(before.keys().get(0).x() + 3);
        assertThat(DungeonCheck.check(after)).isEmpty();
        assertThat(after.corridors()).hasSize(3);
        assertThatThrownBy(() -> edit.moveRoom(1, -14, -4)).hasMessageContaining("Room 0 is at");
        assertThat(edit.done().hash()).isEqualTo(after.hash());
    }

    @Test
    void aRoomGoesWithItsWays() {
        DungeonEdit edit = three();
        edit.removeRoom(1);
        DungeonLayout left = edit.done();
        assertThat(left.rooms()).hasSize(2);
        assertThat(left.room(1).role()).isEqualTo("boss");
        assertThat(left.roomAt(28, 16, 1)).isEqualTo(1);
        assertThat(left.corridors()).singleElement().satisfies(c -> assertThat(c.from()).isEqualTo(1));
        assertThat(kinds(left)).contains(DungeonCheck.Kind.NO_DOOR, DungeonCheck.Kind.UNREACHABLE);
        for (int x = 7; x < 20; x++) {
            assertThat(left.at(x, 4, 0)).isZero();
        }
        edit.removeStairs(0);
        assertThat(edit.done().corridors()).isEmpty();
        assertThat(edit.done().at(20, 20, 1)).isZero();
    }

    @Test
    void cellsGiveARoomItsShape() {
        DungeonEdit edit = three();
        for (int x = 2; x < 5; x++) {
            for (int z = 7; z < 11; z++) {
                edit.setCell(0, x, z, true);
            }
        }
        edit.dig(0);
        DungeonLayout l = edit.done();
        assertThat(l.room(0).depth()).isEqualTo(9);
        assertThat(l.roomAt(3, 10, 0)).isZero();
        assertThat(l.roomAt(6, 10, 0)).isEqualTo(-1);
        assertThat(l.roomAt(l.room(0).middleX(), l.room(0).middleZ(), 0)).isZero();
        assertThatThrownBy(() -> edit.setCell(0, 12, 20, true)).hasMessageContaining("not beside");
        edit.setCell(0, 2, 7, false);
        edit.setCell(0, 3, 7, false);
        assertThatThrownBy(() -> edit.setCell(0, 4, 7, false)).hasMessageContaining("two parts");
        assertThatThrownBy(() -> edit.setCell(0, -1, 7, true)).hasMessageContaining("outside");
        assertThat(edit.done().room(0).x()).isEqualTo(2);
    }

    @Test
    void doorsGoWhereAWallHasSomethingBehind() {
        DungeonEdit edit = new DungeonEdit(rules);
        edit.addRoom(0, 2, 2, 5, 5, "start");
        edit.addRoom(0, 7, 2, 5, 5, "normal");   // wall to wall
        assertThat(kinds(edit.done())).contains(DungeonCheck.Kind.NO_DOOR);
        edit.setDoor(6, 4, RoomGrid.PLUS_X, 0, true);
        DungeonLayout l = edit.done();
        assertThat(l.doorAt(7, 4, RoomGrid.MINUS_X, 0)).isZero();
        assertThatThrownBy(() -> edit.setDoor(6, 2, RoomGrid.PLUS_X, 0, true)).hasMessageContaining("corner");
        assertThatThrownBy(() -> edit.setDoor(4, 6, RoomGrid.PLUS_Z, 0, true)).hasMessageContaining("Nothing");
        assertThatThrownBy(() -> edit.setDoor(4, 4, RoomGrid.PLUS_Z, 0, true)).hasMessageContaining("no wall");
        edit.setDoor(7, 4, RoomGrid.MINUS_X, 0, false);
        assertThat(edit.done().doors()).isEmpty();
    }

    @Test
    void aFileGivesTheSameLayoutBack() {
        for (String json : new String[] {TestDungeons.CRYPT, TestDungeons.VAULTS}) {
            DungeonGenerator generator = TestDungeons.generator(json);
            for (long seed = 0; seed < 20; seed++) {
                DungeonLayout layout = generator.generate(seed);
                DungeonLayout.Room r = layout.room(0);
                if (r.module() == null) {
                    DungeonEdit edit = new DungeonEdit(layout);
                    edit.setCell(0, r.x(), r.z(), false);
                    edit.setName(0, "a \"name\"");
                    layout = edit.done();
                }
                String text = DungeonFile.text(layout, "  ");
                DungeonLayout read = DungeonFile.read(generator, new JsonReader().parse(text));
                assertThat(read.hash()).isEqualTo(layout.hash());
                assertThat(read.rooms()).isEqualTo(layout.rooms());
                assertThat(DungeonFile.text(read, "  ")).isEqualTo(text);
            }
        }
        DungeonLayout crypt = TestDungeons.generator(TestDungeons.CRYPT).generate(1L);
        assertThatThrownBy(() -> DungeonFile.read(TestDungeons.generator(TestDungeons.CELLAR),
                new JsonReader().parse(DungeonFile.text(crypt, "")))).isInstanceOf(ProcgenException.class)
                .hasMessageContaining("made for 64 x 64 cells and 2 storeys");
        assertThatThrownBy(() -> DungeonFile.read(TestDungeons.generator(TestDungeons.CRYPT),
                new JsonReader().parse("{ \"rooms\": 3 }"))).hasMessageContaining("cannot be read");
    }
}
