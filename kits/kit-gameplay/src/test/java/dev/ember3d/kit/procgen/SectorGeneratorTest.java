package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.fail;

import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomSocket;
import dev.ember3d.testing.Timing;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The seeded generator (F3-038) with the code-made modules of {@link TestModules}. */
class SectorGeneratorTest {

    private static final int[][] SECTORS = {{0, 0}, {1, 0}, {0, -1}, {-3, 2}};

    // ---- criterion 1: determinism ----

    @Test
    void theSameSeedGivesTheSameLayoutInAnyOrderAndWithAnyGenerator() {
        SectorGenerator a = TestModules.generator();
        long[] forward = new long[SECTORS.length];
        for (int i = 0; i < SECTORS.length; i++) {
            forward[i] = a.generate(42, SECTORS[i][0], SECTORS[i][1]).hash();
        }
        SectorGenerator b = TestModules.generator();
        for (int i = SECTORS.length - 1; i >= 0; i--) {
            assertThat(b.generate(42, SECTORS[i][0], SECTORS[i][1]).hash()).as("sector %d", i).isEqualTo(forward[i]);
        }
        assertThat(a.generate(43, 0, 0).hash()).isNotEqualTo(forward[0]);
        assertThat(forward[1]).isNotEqualTo(forward[0]);
    }

    // ---- criteria 2, 3, 4, 6: invariants over many seeds ----

    @Test
    void aThousandSeedsGiveValidSectors() {
        SectorGenerator generator = TestModules.generator();
        int[] attempts = new int[SectorGenerator.MAX_ATTEMPTS];
        int minRooms = Integer.MAX_VALUE;
        int maxRooms = 0;
        for (int seed = 1; seed <= 1000; seed++) {
            for (int[] s : SECTORS) {
                SectorLayout layout = generator.generate(seed, s[0], s[1]);
                checkInvariants(layout);
                attempts[layout.attempt()]++;
                minRooms = Math.min(minRooms, layout.roomCount());
                maxRooms = Math.max(maxRooms, layout.roomCount());
            }
        }
        System.out.println("F3-038 attempts per sector (index = attempt): " + Arrays.toString(attempts)
                + ", rooms " + minRooms + " to " + maxRooms);
        assertThat(attempts[0]).as("sectors done in the first attempt").isGreaterThan(3000);
    }

    @Test
    void neighboursMeetAtTheSameEdgeCells() {
        SectorGenerator generator = TestModules.generator();
        for (int seed = 1; seed <= 50; seed++) {
            SectorLayout centre = generator.generate(seed, 0, 0);
            SectorLayout east = generator.generate(seed, 1, 0);
            SectorLayout north = generator.generate(seed, 0, 1);
            meet(centre, centre.exits().get(1), east, east.exits().get(3));
            meet(centre, centre.exits().get(0), north, north.exits().get(2));
        }
    }

    private static void meet(SectorLayout a, SectorLayout.Exit ea, SectorLayout b, SectorLayout.Exit eb) {
        assertThat(ea.neighbourX()).isEqualTo(b.sectorX());
        assertThat(ea.neighbourZ()).isEqualTo(b.sectorZ());
        assertThat(eb.edgeCell()).isEqualTo(ea.edgeCell());
        assertThat(eb.side()).isEqualTo(RoomGrid.opposite(ea.side()));
        int[] ca = worldSocketCell(a, ea.room(), ea.socket());
        int[] cb = worldSocketCell(b, eb.room(), eb.socket());
        assertThat(cb[0]).isEqualTo(ca[0] + RoomGrid.stepX(ea.side()));
        assertThat(cb[1]).isEqualTo(ca[1] + RoomGrid.stepZ(ea.side()));
    }

    @Test
    void edgeDoorCellsAreNeverCornersAndBothSidesAgree() {
        for (int seed = 0; seed < 200; seed++) {
            for (int side = 0; side < 4; side++) {
                int k = SectorGenerator.edgeDoorCell(seed, 2, -1, side, 8);
                assertThat(k).isBetween(1, 6);
                int nx = 2 + RoomGrid.stepX(side);
                int nz = -1 + RoomGrid.stepZ(side);
                assertThat(SectorGenerator.edgeDoorCell(seed, nx, nz, RoomGrid.opposite(side), 8)).isEqualTo(k);
            }
        }
    }

    @Test
    void roomKeysNameTheSectorAndRoom() {
        SectorLayout layout = TestModules.generator().generate(7, -1, 2);

        assertThat(layout.roomKey(0)).isEqualTo("s-1_2r0");
        assertThat(layout.roomKey(layout.roomCount() - 1)).isEqualTo("s-1_2r" + (layout.roomCount() - 1));
    }

    // ---- criterion 5: errors ----

    @Test
    void rulesThatCannotBeMetFailAfterEveryAttempt() {
        // Only dead ends to grow with: no path can reach an edge.
        List<RoomModule> modules = List.of(
                TestModules.module("room.safe", "safe", 1, 1, 1f, TestModules.s(0, 0, 0)),
                TestModules.module("room.end", "normal", 1, 1, 1f, TestModules.s(0, 0, 2)));
        SectorGenerator generator = new SectorGenerator(TestModules.rules("""
                { "version": 1, "rooms": [3, 4], "modules": ["room.safe", "room.end"] }"""), modules);

        ProcgenException e = catchThrowableOfType(ProcgenException.class, () -> generator.generate(5, 0, 0));

        assertThat(e.getMessage()).startsWith("Sector 0, 0 of world 5 could not be generated");
        assertThat(e.problems()).hasSize(SectorGenerator.MAX_ATTEMPTS);
        assertThat(e.problems().get(0)).startsWith("attempt 0: no path reached the edge door on side");
    }

    @Test
    void theGeneratorReportsMissingModulesAndRolesAndBadLocks() {
        List<RoomModule> modules = List.of(
                TestModules.module("room.safe", "safe", 1, 1, 1f, TestModules.s(0, 0, 0)),
                TestModules.module("room.boss", "boss", 1, 1, 1f, TestModules.s(0, 0, 0), TestModules.s(0, 0, 2)));
        ProcgenRules rules = TestModules.rules("""
                { "version": 1, "rooms": [5, 6], "modules": ["room.safe", "room.boss", "room.gone"],
                  "specials": [ { "role": "boss", "lock": "key.boss" }, { "role": "shop" } ] }""");

        ProcgenException e = catchThrowableOfType(ProcgenException.class, () -> new SectorGenerator(rules, modules));

        assertThat(e.problems()).containsExactly(
                "module \"room.gone\" is listed in the rules but not given",
                "the fill role \"normal\" has no module among the rules' modules",
                "special 0 (\"boss\") is locked, so its module \"room.boss\" must have exactly one socket (has 2)",
                "special 1 \"shop\" has no module among the rules' modules");
    }

    // ---- criterion 6: budget ----

    @Test
    @Tag("timing")
    void aSectorGeneratesWellUnderTwoMilliseconds() {
        SectorGenerator generator = TestModules.generator();
        for (int seed = 0; seed < 300; seed++) {
            generator.generate(seed, 0, 0);   // warm-up
        }
        int n = 400;
        double ms = Timing.best(3, 1, () -> {
            for (int seed = 1000; seed < 1000 + n; seed++) {
                generator.generate(seed, seed % 5, -(seed % 3));
            }
        }) / n;
        System.out.printf("F3-038 generation: %.3f ms per sector on average%n", ms);
        assertThat(ms).isLessThan(2.0);
    }

    // ---- the invariant check ----

    static void checkInvariants(SectorLayout layout) {
        String at = layout.toString();
        int grid = layout.grid();
        SectorLayout.Room safe = layout.room(layout.safeRoom());
        assertThat(layout.safeRoom()).as(at).isZero();
        assertThat(safe.role()).as(at).isEqualTo("safe");
        assertThat(new int[] {safe.cellX(), safe.cellZ()}).as(at).containsExactly(grid / 2, grid / 2);
        // footprints inside and apart
        int[] cells = new int[grid * grid];
        Arrays.fill(cells, -1);
        for (int r = 0; r < layout.roomCount(); r++) {
            SectorLayout.Room room = layout.room(r);
            assertThat(room.index()).isEqualTo(r);
            for (int i = 0; i < room.module().width(); i++) {
                for (int j = 0; j < room.module().depth(); j++) {
                    int x = room.cellX() + RoomGrid.turnX(i, j, room.turns());
                    int z = room.cellZ() + RoomGrid.turnZ(i, j, room.turns());
                    if (x < 0 || z < 0 || x >= grid || z >= grid) {
                        fail(at + ": room " + r + " leaves the sector at " + x + ", " + z);
                    }
                    if (cells[z * grid + x] >= 0) {
                        fail(at + ": rooms " + cells[z * grid + x] + " and " + r + " overlap at " + x + ", " + z);
                    }
                    cells[z * grid + x] = r;
                }
            }
        }
        // every socket exactly once: joined, capped or exit
        int[][] uses = new int[layout.roomCount()][];
        List<List<Integer>> neighbours = new ArrayList<>();
        for (int r = 0; r < layout.roomCount(); r++) {
            uses[r] = new int[layout.room(r).module().socketCount()];
            neighbours.add(new ArrayList<>());
        }
        for (SectorLayout.Connection c : layout.connections()) {
            uses[c.roomA()][c.socketA()]++;
            uses[c.roomB()][c.socketB()]++;
            int[] a = worldSocketCell(layout, c.roomA(), c.socketA());
            int[] b = worldSocketCell(layout, c.roomB(), c.socketB());
            int sideA = side(layout, c.roomA(), c.socketA());
            assertThat(side(layout, c.roomB(), c.socketB())).as(at).isEqualTo(RoomGrid.opposite(sideA));
            assertThat(b[0]).as(at).isEqualTo(a[0] + RoomGrid.stepX(sideA));
            assertThat(b[1]).as(at).isEqualTo(a[1] + RoomGrid.stepZ(sideA));
            assertThat(socket(layout, c.roomA(), c.socketA()).tag()).isEqualTo(socket(layout, c.roomB(),
                    c.socketB()).tag());
            neighbours.get(c.roomA()).add(c.roomB());
            neighbours.get(c.roomB()).add(c.roomA());
        }
        for (SectorLayout.Cap c : layout.caps()) {
            uses[c.room()][c.socket()]++;
        }
        assertThat(layout.exits()).as(at).hasSize(4);
        for (int side = 0; side < 4; side++) {
            SectorLayout.Exit e = layout.exits().get(side);
            uses[e.room()][e.socket()]++;
            assertThat(e.side()).isEqualTo(side);
            assertThat(side(layout, e.room(), e.socket())).as(at).isEqualTo(side);
            int[] c = worldSocketCell(layout, e.room(), e.socket());
            int lx = c[0] - layout.sectorX() * grid;
            int lz = c[1] - layout.sectorZ() * grid;
            int k = SectorGenerator.edgeDoorCell(layout.worldSeed(), layout.sectorX(), layout.sectorZ(), side, grid);
            assertThat(e.edgeCell()).isEqualTo(k);
            int[] expected = switch (side) {
                case 0 -> new int[] {k, grid - 1};
                case 1 -> new int[] {grid - 1, k};
                case 2 -> new int[] {k, 0};
                default -> new int[] {0, k};
            };
            assertThat(new int[] {lx, lz}).as(at + " exit " + side).containsExactly(expected);
        }
        for (int r = 0; r < uses.length; r++) {
            for (int s = 0; s < uses[r].length; s++) {
                assertThat(uses[r][s]).as(at + ": room " + r + " socket " + s + " uses").isEqualTo(1);
            }
        }
        // depth = doors from the safe room; everything reachable
        int[] depth = bfs(neighbours, -1);
        for (int r = 0; r < layout.roomCount(); r++) {
            assertThat(depth[r]).as(at + ": room " + r + " reachable").isGreaterThanOrEqualTo(0);
            assertThat(layout.room(r).depth()).as(at + ": room " + r + " depth").isEqualTo(depth[r]);
        }
        // locks and keys
        List<SectorLayout.Connection> locked = layout.connections().stream().filter(c -> c.lock() != null).toList();
        assertThat(layout.keys()).as(at).hasSize(locked.size());
        for (int i = 0; i < locked.size(); i++) {
            SectorLayout.Connection c = locked.get(i);
            int behind = layout.room(c.roomB()).module().socketCount() == 1 ? c.roomB() : c.roomA();
            assertThat(layout.room(behind).module().socketCount()).as(at).isEqualTo(1);
            SectorLayout.Key key = layout.keys().get(i);
            assertThat(key.tag()).isEqualTo(c.lock());
            assertThat(key.room()).as(at).isNotEqualTo(behind).isNotEqualTo(layout.safeRoom());
            assertThat(bfs(neighbours, behind)[key.room()]).as(at + ": key reachable without the lock")
                    .isGreaterThanOrEqualTo(0);
        }
        assertThat(layout.room(layout.connections().stream().filter(c -> c.lock() != null).findFirst()
                .map(SectorLayout.Connection::roomB).orElseThrow()).role()).isEqualTo("boss");
    }

    private static int[] bfs(List<List<Integer>> neighbours, int blocked) {
        int[] depth = new int[neighbours.size()];
        Arrays.fill(depth, -1);
        depth[0] = 0;
        ArrayDeque<Integer> q = new ArrayDeque<>(List.of(0));
        while (!q.isEmpty()) {
            int r = q.poll();
            for (int n : neighbours.get(r)) {
                if (n != blocked && depth[n] < 0) {
                    depth[n] = depth[r] + 1;
                    q.add(n);
                }
            }
        }
        return depth;
    }

    private static RoomSocket socket(SectorLayout layout, int room, int s) {
        return layout.room(room).module().socket(s);
    }

    private static int side(SectorLayout layout, int room, int s) {
        return RoomGrid.turnSide(socket(layout, room, s).side(), layout.room(room).turns());
    }

    static int[] worldSocketCell(SectorLayout layout, int room, int s) {
        SectorLayout.Room r = layout.room(room);
        RoomSocket socket = socket(layout, room, s);
        return new int[] {layout.worldCellX(r) + RoomGrid.turnX(socket.cellX(), socket.cellZ(), r.turns()),
                layout.worldCellZ(r) + RoomGrid.turnZ(socket.cellX(), socket.cellZ(), r.turns())};
    }
}
