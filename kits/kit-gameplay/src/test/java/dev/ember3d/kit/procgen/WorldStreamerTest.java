package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Sector streaming (F3-039) with the F3-038 test modules, a fake builder and a test clock. */
class WorldStreamerTest {

    private static final float CELL = 12f;
    private static final long SEED = 42;

    /** Creates one entity per room and one per piece, and advances the clock by {@code roomNanos} per room. */
    static final class FakeBuilder implements RoomBuilder {
        final long[] clock;
        long roomNanos;
        final Map<Integer, String> pieces = new HashMap<>();
        final Map<Integer, String> rooms = new HashMap<>();

        FakeBuilder(long[] clock, long roomNanos) {
            this.clock = clock;
            this.roomNanos = roomNanos;
        }

        @Override
        public void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement,
                IntArray out) {
            int e = world.create();
            rooms.put(e, layout.roomKey(room.index()));
            out.add(e);
            clock[0] += roomNanos;
        }

        @Override
        public int buildPiece(World world, Piece kind, float x, float z, float yawDegrees) {
            int e = world.create();
            pieces.put(e, kind + " " + Math.round(x * 10) + " " + Math.round(z * 10) + " " + Math.round(yawDegrees));
            return e;
        }
    }

    private final long[] clock = {0};
    private World world;
    private DefaultEventBus events;
    private FakeBuilder builder;
    private SectorGenerator generator;
    private WorldStreamer streamer;
    private final List<String> log = new ArrayList<>();

    @BeforeEach
    void setUp() {
        world = new World(false);
        events = new DefaultEventBus(false);
        builder = new FakeBuilder(clock, 1_000_000L);
        generator = TestModules.generator();
        streamer = streamer(StreamSettings.defaults(CELL));
        events.on(SectorGenerated.class, e -> log.add("generated " + e.layout().sectorX() + "," + e.layout().sectorZ()));
        events.on(RoomLoaded.class, e -> {
            assertThat(world.isAlive(e.entities().first())).isTrue();
            log.add("loaded " + e.layout().roomKey(e.room()));
        });
        events.on(RoomUnloading.class, e -> {
            assertThat(world.isAlive(e.entities().first())).isTrue();
            log.add("unloading " + e.layout().roomKey(e.room()));
        });
    }

    private WorldStreamer streamer(StreamSettings settings) {
        return new WorldStreamer(world, events, generator, SEED, builder, settings, () -> clock[0]);
    }

    private void settle(float x, float z) {
        for (int i = 0; i < 1000 && (i == 0 || streamer.stats().waitingRooms() > 0); i++) {
            streamer.update(x, z);
        }
        assertThat(streamer.stats().waitingRooms()).isZero();
    }

    // ---- criterion 1 ----

    @Test
    void roomsWithinTheLoadDistanceLoadAndThoseBeyondTheUnloadDistanceUnload() {
        float x = 48f;
        float z = 48f;
        streamer.prime(x, z);
        checkLoadedSet(x, z);
        for (int step = 0; step < 60; step++) {
            x += 6f;
            z += step % 3 == 0 ? 4f : -1f;
            settle(x, z);
            checkLoadedSet(x, z);
        }
    }

    /** Every room closer than the load distance is loaded; none beyond the unload distance is. */
    private void checkLoadedSet(float x, float z) {
        StreamSettings s = streamer.settings();
        int px = streamer.sectorX(x);
        int pz = streamer.sectorZ(z);
        for (int sz = pz - 2; sz <= pz + 2; sz++) {
            for (int sx = px - 2; sx <= px + 2; sx++) {
                SectorLayout layout = generator.generate(SEED, sx, sz);
                for (int r = 0; r < layout.roomCount(); r++) {
                    double d = distance(layout, layout.room(r), x, z);
                    if (d < s.loadDistance()) {
                        assertThat(streamer.isLoaded(sx, sz, r)).as("%s at %.1f m", layout.roomKey(r), d).isTrue();
                    } else if (d > s.unloadDistance()) {
                        assertThat(streamer.isLoaded(sx, sz, r)).as("%s at %.1f m", layout.roomKey(r), d).isFalse();
                    }
                }
            }
        }
    }

    private static double distance(SectorLayout layout, SectorLayout.Room room, float x, float z) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < room.module().width(); i++) {
            for (int j = 0; j < room.module().depth(); j++) {
                double cx = (layout.worldCellX(room) + RoomGrid.turnX(i, j, room.turns())) * CELL;
                double cz = (layout.worldCellZ(room) + RoomGrid.turnZ(i, j, room.turns())) * CELL;
                double dx = Math.max(Math.abs(x - cx) - CELL / 2, 0);
                double dz = Math.max(Math.abs(z - cz) - CELL / 2, 0);
                best = Math.min(best, Math.hypot(dx, dz));
            }
        }
        return best;
    }

    @Test
    void roomsBetweenTheTwoDistancesStayAsTheyAre() {
        streamer.prime(48f, 48f);
        int before = streamer.stats().loadedRooms();
        // a step smaller than the gap between the distances unloads nothing
        settle(48f + 12f, 48f);
        assertThat(log).noneMatch(l -> l.startsWith("unloading"));
        assertThat(streamer.stats().loadedRooms()).isGreaterThanOrEqualTo(before);
    }

    // ---- criterion 2 ----

    @Test
    void eachFrameStopsWhenItsBudgetIsUsed() {
        streamer.update(48f, 48f);
        builder.roomNanos = 3_000_000L;   // 4 ms budget: a first room (3 ms), a second (6 ms), stop
        log.clear();
        streamer.update(48f, 48f);
        assertThat(log.stream().filter(l -> l.startsWith("loaded")).count()).isEqualTo(2);
        assertThat(streamer.stats().lastMillis()).isEqualTo(6f);

        builder.roomNanos = 50_000_000L;   // a slow room still loads, one a frame
        log.clear();
        streamer.update(48f, 48f);
        assertThat(log.stream().filter(l -> l.startsWith("loaded")).count()).isEqualTo(1);
        assertThat(streamer.stats().worstMillis()).isEqualTo(50f);
        streamer.resetStats();
        assertThat(streamer.stats().worstMillis()).isZero();
    }

    /** F3-176: a room in steps never takes a frame over its budget, and its doors come in a step of their own. */
    @Test
    void aStepIsBegunOnlyWhenItFitsIntoTheBudget() {
        int[] steps = {0};
        StagedRoomBuilder staged = new StagedRoomBuilder() {
            @Override
            public RoomJob start(World w, SectorLayout layout, SectorLayout.Room room, Matrix4 placement) {
                int end = steps[0] + 5;
                return new RoomJob() {
                    @Override
                    public boolean step(IntArray out) {
                        clock[0] += 1_300_000L;
                        out.add(w.create());
                        return ++steps[0] == end;
                    }

                    @Override
                    public void cancel() {
                    }
                };
            }

            @Override
            public int buildPiece(World w, Piece kind, float x, float z, float yawDegrees) {
                return World.NONE;
            }
        };
        streamer = new WorldStreamer(world, events, generator, SEED, staged, StreamSettings.defaults(CELL),
                () -> clock[0]);
        streamer.update(48f, 48f);
        assertThat(steps[0]).as("1.3 ms each, 4 ms").isEqualTo(3);
        assertThat(log).noneMatch(l -> l.startsWith("loaded"));
        streamer.update(48f, 48f);
        assertThat(log.stream().filter(l -> l.startsWith("loaded")).count()).isEqualTo(1);
        for (int i = 0; i < 200; i++) {
            streamer.update(48f, 48f);
        }
        assertThat(streamer.stats().waitingRooms()).isZero();
        assertThat(streamer.stats().worstMillis()).isLessThanOrEqualTo(4f);
    }

    /** F3-176: many far rooms at once go over several frames, half of the budget each. */
    @Test
    void farRoomsAreUnloadedOverSeveralFrames() {
        streamer.prime(48f, 48f);
        int before = streamer.stats().loadedRooms();
        events.on(RoomUnloading.class, e -> clock[0] += 1_000_000L);
        builder.roomNanos = 50_000_000L;
        log.clear();
        streamer.update(5_000f, 5_000f);
        assertThat(log.stream().filter(l -> l.startsWith("unloading")).count()).isEqualTo(2);
        for (int i = 0; i < before; i++) {
            streamer.update(5_000f, 5_000f);
        }
        assertThat(log.stream().filter(l -> l.startsWith("unloading")).count()).isEqualTo(before);
    }

    @Test
    void roomsLoadNearestFirstInTheSameOrderEveryTime() {
        builder.roomNanos = 10_000_000L;   // one room a frame
        for (int i = 0; i < 40; i++) {
            streamer.update(50f, 40f);
        }
        List<String> first = new ArrayList<>(log);

        world = new World(false);
        events = new DefaultEventBus(false);
        log.clear();
        events.on(RoomLoaded.class, e -> log.add("loaded " + e.layout().roomKey(e.room())));
        events.on(SectorGenerated.class, e -> log.add("generated " + e.layout().sectorX() + "," + e.layout().sectorZ()));
        streamer = streamer(StreamSettings.defaults(CELL));
        for (int i = 0; i < 40; i++) {
            streamer.update(50f, 40f);
        }
        assertThat(log).isEqualTo(first);
        assertThat(first.get(0)).isEqualTo("generated 0,0");
        // nearest first: distances never decrease along the load order of one sector
        SectorLayout layout = streamer.layout(0, 0);
        double previous = -1;
        for (String l : first) {
            if (l.startsWith("loaded s0_0r")) {
                int r = Integer.parseInt(l.substring("loaded s0_0r".length()));
                double d = distance(layout, layout.room(r), 50f, 40f);
                assertThat(d).isGreaterThanOrEqualTo(previous);
                previous = d;
            }
        }
    }

    // ---- criterion 3 ----

    @Test
    void everyOpeningOfALoadedRoomHasExactlyOnePiece() {
        float x = 48f;
        for (int step = 0; step < 30; step++) {
            settle(x, 48f + step);
            checkPieces();
            x += 7f;
        }
    }

    private void checkPieces() {
        Map<String, Integer> expected = new TreeMap<>();
        int px = streamer.sectorX(0);
        Vector3 pos = new Vector3();
        for (int sz = -3; sz <= 3; sz++) {
            for (int sx = px - 3; sx <= px + 30; sx++) {
                SectorLayout layout = streamer.layout(sx, sz);
                if (layout == null) {
                    continue;
                }
                for (int r = 0; r < layout.roomCount(); r++) {
                    if (!streamer.isLoaded(sx, sz, r)) {
                        continue;
                    }
                    SectorLayout.Room room = layout.room(r);
                    for (int s = 0; s < room.module().socketCount(); s++) {
                        RoomSocket socket = room.module().socket(s);
                        int side = RoomGrid.socketPose(socket, layout.worldCellX(room), layout.worldCellZ(room),
                                room.turns(), CELL, pos);
                        String kind = kind(layout, r, s);
                        int yaw = 90 * (kind.equals("CAP") ? side : side % 2 == 0 ? 0 : 1);
                        String key = kind + " " + Math.round(pos.x * 10) + " " + Math.round(pos.z * 10) + " " + yaw;
                        if (kind.equals("CAP")) {
                            expected.merge(key, 1, Integer::sum);
                        } else {
                            expected.put(key, 1);   // shared with the room on the other side
                        }
                    }
                }
            }
        }
        Map<String, Integer> actual = new TreeMap<>();
        builder.pieces.forEach((e, key) -> {
            if (world.isAlive(e)) {
                actual.merge(key, 1, Integer::sum);
            }
        });
        assertThat(actual).isEqualTo(expected);
    }

    private static String kind(SectorLayout layout, int room, int socket) {
        for (SectorLayout.Connection c : layout.connections()) {
            if ((c.roomA() == room && c.socketA() == socket) || (c.roomB() == room && c.socketB() == socket)) {
                return c.lock() == null ? "DOOR" : "LOCKED";
            }
        }
        for (SectorLayout.Exit e : layout.exits()) {
            if (e.room() == room && e.socket() == socket) {
                return "EXIT";
            }
        }
        return "CAP";
    }

    // ---- criterion 4 ----

    @Test
    void eventsArriveOnceAndInOrder() {
        for (int step = 0; step < 40; step++) {
            settle(48f + step * 8f, 48f);
        }
        streamer.unloadAll();
        Map<String, Integer> state = new HashMap<>();
        List<String> generated = new ArrayList<>();
        for (String l : log) {
            String[] p = l.split(" ");
            switch (p[0]) {
                case "generated" -> generated.add(p[1]);
                case "loaded" -> assertThat(Integer.valueOf(1).equals(state.put(p[1], 1))).as(l).isFalse();
                default -> assertThat(Integer.valueOf(1).equals(state.put(p[1], 0))).as(l).isTrue();
            }
        }
        assertThat(state).allSatisfy((room, loaded) -> assertThat(loaded).as(room).isZero());
        assertThat(generated).doesNotHaveDuplicates();   // no layout was dropped on this walk
    }

    // ---- criterion 5 ----

    @Test
    void farLayoutsAreDroppedAndRegenerateTheSame() {
        settle(48f, 48f);
        long hash = streamer.layout(0, 0).hash();
        for (int step = 0; step <= 40; step++) {
            settle(48f + step * 12f, 48f);
        }
        assertThat(streamer.layout(0, 0)).isNull();
        assertThat(streamer.stats().keptLayouts()).isLessThanOrEqualTo(25);
        for (int step = 40; step >= 0; step--) {
            settle(48f + step * 12f, 48f);
        }
        assertThat(streamer.layout(0, 0).hash()).isEqualTo(hash);
        assertThat(log.stream().filter(l -> l.equals("generated 0,0")).count()).isEqualTo(2);
    }

    // ---- criterion 6 ----

    @Test
    void walkingTenSectorsAndBackLeavesNothingBehind() {
        settle(48f, 48f);
        for (int step = 0; step <= 80; step++) {
            settle(48f + step * 12f, 48f + (step % 5) * 3f);
        }
        for (int step = 80; step >= 0; step--) {
            settle(48f + step * 12f, 48f);
        }
        // every entity left is a loaded room's or one of the pieces its openings need
        checkLoadedSet(48f, 48f);
        checkPieces();
        long rooms = builder.rooms.keySet().stream().filter(world::isAlive).count();
        long pieces = builder.pieces.keySet().stream().filter(world::isAlive).count();
        assertThat(rooms).isEqualTo(streamer.stats().loadedRooms());
        assertThat(world.entityCount()).isEqualTo((int) (rooms + pieces));

        streamer.unloadAll();
        assertThat(world.entityCount()).isZero();
        assertThat(streamer.stats().keptLayouts()).isZero();
    }

    // ---- the rest ----

    @Test
    void primeLoadsEverythingAtOnce() {
        builder.roomNanos = 50_000_000L;
        streamer.prime(48f, 48f);
        assertThat(streamer.stats().waitingRooms()).isZero();
        assertThat(streamer.stats().loadedRooms()).isGreaterThan(5);
        assertThat(log.get(0)).isEqualTo("generated 0,0");
    }

    @Test
    void sectorsAreFoundFromPositions() {
        // cell centres at multiples of 12 m: sector 0 spans -6 m to 90 m
        assertThat(streamer.sectorX(-6f)).isZero();
        assertThat(streamer.sectorX(-6.1f)).isEqualTo(-1);
        assertThat(streamer.sectorZ(89.9f)).isZero();
        assertThat(streamer.sectorZ(90f)).isEqualTo(1);
    }

    @Test
    void aRoomThatCannotBeBuiltNamesItselfAndLeavesNothing() {
        RoomBuilder failing = new RoomBuilder() {
            @Override
            public void buildRoom(World w, SectorLayout layout, SectorLayout.Room room, Matrix4 placement,
                    IntArray out) {
                out.add(w.create());
                throw new IllegalArgumentException("unknown prefab 'crate'");
            }

            @Override
            public int buildPiece(World w, Piece kind, float x, float z, float yawDegrees) {
                return World.NONE;
            }
        };
        streamer = new WorldStreamer(world, events, generator, SEED, failing, StreamSettings.defaults(CELL));

        assertThatThrownBy(() -> streamer.update(48f, 48f))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageStartingWith("Room 0 (room.safe) of sector 0, 0 could not be built: unknown prefab 'crate'");
        assertThat(world.entityCount()).isZero();
    }

    @Test
    void settingsAreChecked() {
        assertThatThrownBy(() -> new StreamSettings(0f, 1f, 2f, 1, 4f)).hasMessage("cellSize must be above 0 (was 0.0)");
        assertThatThrownBy(() -> new StreamSettings(12f, 48f, 48f, 1, 4f))
                .hasMessage("unloadDistance must be above loadDistance (48.0; was 48.0)");
        assertThatThrownBy(() -> new StreamSettings(12f, 48f, 60f, 0, 4f))
                .hasMessage("keepSectors must be at least 1 (was 0)");
        assertThatThrownBy(() -> new StreamSettings(12f, 48f, 60f, 1, 0f))
                .hasMessage("budgetMillis must be above 0 (was 0.0)");
        assertThat(StreamSettings.defaults(12f)).isEqualTo(new StreamSettings(12f, 48f, 72f, 2, 4f));
    }
}
