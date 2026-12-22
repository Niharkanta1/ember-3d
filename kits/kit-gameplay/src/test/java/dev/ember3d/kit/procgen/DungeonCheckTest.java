package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Broken dungeons and what is said of them (F3-111). */
class DungeonCheckTest {

    private final DungeonRules rules = TestDungeons.rules("""
            { "version": 1, "size": [20, 10], "storeys": 2, "rooms": 3,
              "roles": [ { "role": "start", "place": "start" }, { "role": "boss", "lock": "key.a" } ],
              "tiles": { "set": "s" } }""");
    private final int[] cells = new int[20 * 10 * 2];
    private final List<DungeonLayout.Room> rooms = new ArrayList<>();
    private final List<DungeonLayout.Door> doors = new ArrayList<>();
    private final List<DungeonLayout.Stairs> stairs = new ArrayList<>();
    private final List<DungeonLayout.Key> keys = new ArrayList<>();

    /** Three rooms of 4 x 4 in a row over a corridor along z 6: start, boss behind a lock, and one with the key. */
    DungeonCheckTest() {
        room(1, "start");
        room(7, "boss");
        room(13, "normal");
        fill(1, 6, 16, 1, DungeonLayout.CORRIDOR);
        door(0, 2, null);
        door(1, 8, "key.a");
        door(2, 14, null);
        keys.add(new DungeonLayout.Key(2, 15, 4, "key.a"));
    }

    private void room(int x, String role) {
        fill(x, 2, 4, 4, DungeonLayout.cellOf(rooms.size()));
        rooms.add(new DungeonLayout.Room(rooms.size(), 0, x, 2, 4, 4, role, null, 0, 0));
    }

    private void fill(int x, int z, int width, int depth, int cell) {
        for (int j = z; j < z + depth; j++) {
            for (int i = x; i < x + width; i++) {
                cells[j * 20 + i] = cell;
            }
        }
    }

    private void door(int room, int x, String lock) {
        doors.add(new DungeonLayout.Door(doors.size(), room, 0, x, 5, 0, lock));
    }

    private List<DungeonCheck.Problem> check() {
        return DungeonCheck.check(new DungeonLayout(rules, 0L, 0, cells, rooms.isEmpty() ? -1 : 0, rooms, List.of(),
                doors, stairs, keys, List.of()));
    }

    private void expect(DungeonCheck.Kind kind, int room, String text) {
        assertThat(check()).as(text).anySatisfy(p -> {
            assertThat(p.kind()).isEqualTo(kind);
            assertThat(p.room()).isEqualTo(room);
            assertThat(p.text()).contains(text);
        });
    }

    @Test
    void theWholeOneIsFine() {
        assertThat(check()).isEmpty();
    }

    @Test
    void aRoomWithoutADoor() {
        doors.remove(2);
        expect(DungeonCheck.Kind.NO_DOOR, 2, "room 2 (normal) has no door");
        expect(DungeonCheck.Kind.UNREACHABLE, 2, "cannot be reached");
    }

    @Test
    void aRoomThatNoWayLeadsTo() {
        fill(11, 6, 1, 1, DungeonLayout.NOTHING);
        expect(DungeonCheck.Kind.UNREACHABLE, 2, "room 2 (normal) cannot be reached");
    }

    @Test
    void aKeyBehindItsOwnDoorAndOneThatIsNotThere() {
        keys.set(0, new DungeonLayout.Key(1, 8, 3, "key.a"));
        expect(DungeonCheck.Kind.KEY_BEHIND_LOCK, 1, "and so is that key");
        keys.clear();
        expect(DungeonCheck.Kind.NO_KEY, 1, "key.a");
    }

    @Test
    void aMissingRoleAndASecondStart() {
        rooms.set(1, new DungeonLayout.Room(1, 0, 7, 2, 4, 4, "start", null, 0, 0));
        expect(DungeonCheck.Kind.MISSING_ROLE, -1, "ask for 1 \"boss\", there are 0");
        expect(DungeonCheck.Kind.NO_START, 1, "2 rooms are the start");
    }

    @Test
    void doorsInCornersAndIntoRock() {
        doors.set(2, new DungeonLayout.Door(2, 2, 0, 13, 5, 0, null));
        expect(DungeonCheck.Kind.BAD_DOOR, 2, "in its corner at 13, 5");
        doors.set(2, new DungeonLayout.Door(2, 2, 0, 14, 2, 2, null));
        expect(DungeonCheck.Kind.BAD_DOOR, 2, "leads nowhere");
    }

    @Test
    void stairsThatEndBeforeRock() {
        stairs.add(new DungeonLayout.Stairs(0, 0, 18, 5, 0, 2));
        cells[5 * 20 + 18] = DungeonLayout.cellOfStairs(0);
        expect(DungeonCheck.Kind.BAD_STAIRS, -1, "nothing leads to the foot of the stairs at 18, 5");
        expect(DungeonCheck.Kind.BAD_STAIRS, -1, "end before rock");
    }
}
