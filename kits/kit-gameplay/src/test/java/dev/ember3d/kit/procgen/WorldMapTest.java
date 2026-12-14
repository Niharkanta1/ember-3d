package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The map's data (F3-042): reveal, outlines, marks, and a map rebuilt from a save before anything loads. */
class WorldMapTest {

    static final float CELL = 12f;
    static final long SEED = 42;

    /** One play session with the streamer, rooms and map of the F3-038 test world. */
    static final class Session {
        final World world = new World(false);
        final DefaultEventBus events = new DefaultEventBus(false);
        final WorldFlags flags = new WorldFlags(events);
        final WorldState state = new WorldState(world, events, flags);
        final SectorGenerator generator = TestModules.generator();
        final int player;
        final WorldStreamer streamer;
        final Rooms rooms;
        WorldMap map;

        Session(String savedFlags) {
            if (savedFlags != null) {
                flags.load(SaveData.parse(savedFlags));
            } else {
                state.begin(SEED);
            }
            ComponentRegistry registry = new ComponentRegistry();
            CommonKit.register(registry);
            PrefabLibrary prefabs = new PrefabLibrary(registry, new RoomsTest.KeyAssets(new JsonReader().parse(
                    "{ \"version\": 1, \"components\": { \"Transform\": {} } }")), events);
            streamer = new WorldStreamer(world, events, generator, state.seed(), new RoomsTest.Builder(),
                    StreamSettings.defaults(CELL), () -> 0L);
            rooms = new Rooms(world, events, streamer, state, prefabs, RoomsSettings.defaults("prefab.key"));
            map = new WorldMap(events, streamer, state, flags);
            player = world.create();
            world.add(player, Transform.class);
        }

        SectorLayout layout(int sx, int sz) {
            SectorLayout kept = streamer.layout(sx, sz);
            return kept != null ? kept : generator.generate(SEED, sx, sz);
        }

        void enter(int sx, int sz, int room) {
            Vector3 m = middle(layout(sx, sz), room);
            world.get(player, Transform.class).position.set(m.x, 0f, m.z);
            streamer.prime(m.x, m.z);
            rooms.update(player, 1f / 60f);
        }

        String save() {
            SaveData slot = new SaveData();
            flags.save(slot);
            return slot.toJson();
        }
    }

    static Vector3 middle(SectorLayout layout, int room) {
        SectorLayout.Room r = layout.room(room);
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (int i = 0; i < r.module().width(); i++) {
            for (int j = 0; j < r.module().depth(); j++) {
                float x = (layout.worldCellX(r) + RoomGrid.turnX(i, j, r.turns())) * CELL;
                float z = (layout.worldCellZ(r) + RoomGrid.turnZ(i, j, r.turns())) * CELL;
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
            }
        }
        return new Vector3((minX + maxX) / 2f, 0f, (minZ + maxZ) / 2f);
    }

    /** Records what the map visits over a wide window. */
    static final class Recorder implements WorldMap.Visitor {
        final List<String> rooms = new ArrayList<>();
        final List<String> doors = new ArrayList<>();
        final List<String> keys = new ArrayList<>();

        @Override
        public void room(SectorLayout layout, int room, WorldMap.Shown shown, boolean cleared, WorldMap.Mark mark) {
            rooms.add(layout.roomKey(room) + " " + shown + (cleared ? " cleared" : "") + " " + mark);
        }

        @Override
        public void door(SectorLayout layout, int room, int socket, int worldCellX, int worldCellZ, int side,
                WorldMap.DoorKind door) {
            doors.add(layout.roomKey(room) + "/" + socket + " " + door);
        }

        @Override
        public void key(SectorLayout layout, int room) {
            keys.add(layout.roomKey(room));
        }

        static Recorder of(WorldMap map) {
            Recorder r = new Recorder();
            map.visit(-40, -40, 40, 40, r);
            return r;
        }
    }

    // ---- criterion 1 ----

    @Test
    void visitedRoomsShowAndTheirDoorNeighboursAreOutlines() {
        Session s = new Session(null);
        assertThat(s.map.visitedRooms()).isZero();
        s.enter(0, 0, 0);
        SectorLayout l = s.layout(0, 0);

        assertThat(s.map.visitedRooms()).isEqualTo(1);
        assertThat(s.map.shown(0, 0, 0)).isEqualTo(WorldMap.Shown.VISITED);
        for (int r = 1; r < l.roomCount(); r++) {
            assertThat(s.map.shown(0, 0, r)).as("room %d", r)
                    .isEqualTo(neighbour(l, 0, r) ? WorldMap.Shown.OUTLINE : WorldMap.Shown.HIDDEN);
        }
        // loading alone does not reveal: dozens of rooms are loaded, one is visited
        assertThat(s.streamer.stats().loadedRooms()).isGreaterThan(5);
    }

    static boolean neighbour(SectorLayout l, int a, int b) {
        for (SectorLayout.Connection c : l.connections()) {
            if ((c.roomA() == a && c.roomB() == b) || (c.roomA() == b && c.roomB() == a)) {
                return true;
            }
        }
        return false;
    }

    @Test
    void roomsBeyondAnExitAreOutlinesInTheNeighbouringSector() {
        Session s = new Session(null);
        SectorLayout l = s.layout(0, 0);
        SectorLayout.Exit east = l.exits().get(1);
        s.enter(0, 0, east.room());
        SectorLayout neighbour = s.layout(1, 0);
        int across = neighbour.exits().get(3).room();
        assertThat(s.map.shown(1, 0, across)).isEqualTo(WorldMap.Shown.OUTLINE);
        assertThat(Recorder.of(s.map).doors).contains(l.roomKey(east.room()) + "/" + east.socket() + " EXIT");
    }

    // ---- criterion 2 ----

    @Test
    void aLoadedSaveKnowsItsMapBeforeAnyRoomLoads() {
        Session a = new Session(null);
        a.enter(0, 0, 0);
        SectorLayout.Exit east = a.layout(0, 0).exits().get(1);
        a.enter(0, 0, east.room());
        int across = a.layout(1, 0).exits().get(3).room();
        a.enter(1, 0, across);
        List<String> before = Recorder.of(a.map).rooms;
        String json = a.save();

        Session b = new Session(json);
        assertThat(b.streamer.stats().loadedRooms()).isZero();
        assertThat(b.map.visitedRooms()).isEqualTo(a.map.visitedRooms()).isEqualTo(3);
        assertThat(Recorder.of(b.map).rooms).containsExactlyInAnyOrderElementsOf(before);
    }

    // ---- criterion 3 ----

    @Test
    void marksTellRoomsDoorsAndKeysApart() {
        Session s = new Session(null);
        s.enter(0, 0, 0);
        SectorLayout l = s.layout(0, 0);
        SectorLayout.Connection locked = l.connections().stream().filter(c -> c.lock() != null).findFirst()
                .orElseThrow();
        int boss = l.room(locked.roomA()).role().equals("boss") ? locked.roomA() : locked.roomB();
        int outer = boss == locked.roomA() ? locked.roomB() : locked.roomA();
        int outerSocket = outer == locked.roomA() ? locked.socketA() : locked.socketB();
        int keyRoom = l.keys().get(0).room();
        s.state.setVisited(l, outer);
        s.state.setVisited(l, keyRoom);
        s.map.invalidate();

        Recorder r = Recorder.of(s.map);
        assertThat(r.rooms).contains("s0_0r0 VISITED cleared SAFE", l.roomKey(boss) + " OUTLINE BOSS");
        assertThat(r.rooms).anyMatch(x -> x.startsWith(l.roomKey(outer) + " VISITED NONE")
                || x.startsWith(l.roomKey(outer) + " VISITED"));
        assertThat(r.doors).contains(l.roomKey(outer) + "/" + outerSocket + " LOCKED");
        assertThat(r.keys).containsExactly(l.roomKey(keyRoom));

        s.state.setKeyTaken(l, "key.boss");
        s.events.publish(new KeyTaken(l, "key.boss"));
        Recorder after = Recorder.of(s.map);
        assertThat(after.doors).contains(l.roomKey(outer) + "/" + outerSocket + " CLOSED");
        assertThat(after.keys).isEmpty();
        assertThat(after.rooms).noneMatch(x -> x.startsWith(l.roomKey(keyRoom) + " VISITED cleared")
                && !s.state.isCleared(l, keyRoom));
    }

    @Test
    void openedDoorsShowOpenAndClearedRoomsShowCleared() {
        Session s = new Session(null);
        s.enter(0, 0, 0);
        SectorLayout l = s.layout(0, 0);
        SectorLayout.Connection c = l.connections().stream().filter(x -> x.lock() == null && (x.roomA() == 0
                || x.roomB() == 0)).findFirst().orElseThrow();
        int socket = c.roomA() == 0 ? c.socketA() : c.socketB();
        assertThat(Recorder.of(s.map).doors).contains("s0_0r0/" + socket + " CLOSED");

        s.state.setOpen(l, 0, socket, true);
        s.events.publish(new DoorOpened(l, 0, socket));
        assertThat(Recorder.of(s.map).doors).contains("s0_0r0/" + socket + " OPEN");

        int other = c.roomA() == 0 ? c.roomB() : c.roomA();
        s.state.setVisited(l, other);
        s.map.invalidate();
        assertThat(Recorder.of(s.map).rooms).contains(l.roomKey(other) + " VISITED " + markOf(l, other));
        s.state.setCleared(l, other);
        s.events.publish(new RoomCleared(l, other));
        assertThat(Recorder.of(s.map).rooms).contains(l.roomKey(other) + " VISITED cleared " + markOf(l, other));
    }

    static String markOf(SectorLayout l, int room) {
        String role = l.room(room).role();
        return room == l.safeRoom() ? "SAFE" : role.equals("normal") ? "NONE" : role.equals("boss") ? "BOSS"
                : role.equals("treasure") ? "TREASURE" : "SPECIAL";
    }

    @Test
    void visitingIsRecordedByRoomsNotByLoading() {
        Session s = new Session(null);
        s.enter(0, 0, 0);
        SectorLayout l = s.layout(0, 0);
        assertThat(s.state.isVisited(0, 0, 0)).isTrue();
        int loadedNotVisited = 0;
        for (int r = 1; r < l.roomCount(); r++) {
            if (s.streamer.isLoaded(0, 0, r)) {
                assertThat(s.state.isVisited(0, 0, r)).isFalse();
                loadedNotVisited++;
            }
        }
        assertThat(loadedNotVisited).isPositive();
        assertThat(s.flags.getString("s0_0r0", null)).isEqualTo("7");   // seen, cleared (no fight), visited
    }
}
