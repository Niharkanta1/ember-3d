package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Spawned;
import dev.ember3d.kit.common.Spawner;
import dev.ember3d.kit.common.Team;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.RoomGrid;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Rooms, doors and keys (F3-041) on the F3-038 test modules, streamed with a builder whose rooms can hold a hostile
 * or a fight spawner; the player is moved by its {@code Transform}.
 */
class RoomsTest {

    static final float CELL = 12f;
    static final long SEED = 42;
    static final float DT = 1f / 60f;

    /** A manifest with one prefab, the key. */
    record KeyAssets(JsonValue json) implements Assets {
        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(json);
        }

        @Override
        public TextureRegion region(String id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return contains(id);
        }

        @Override
        public boolean contains(String id) {
            return "prefab.key".equals(id);
        }
    }

    /** Rooms get a marker; rooms listed in {@code hostile} a team-2 enemy, in {@code spawner} a fight spawner. */
    static final class Builder implements RoomBuilder {
        final Set<String> hostile = new HashSet<>();
        final Set<String> spawner = new HashSet<>();
        final Vector3 at = new Vector3();

        @Override
        public void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement,
                IntArray out) {
            placement.getTranslation(at);
            int marker = world.create();
            world.add(marker, Transform.class).position.set(at);
            out.add(marker);
            String key = layout.roomKey(room.index());
            if (hostile.contains(key)) {
                int e = world.create();
                world.add(e, Transform.class).position.set(at);
                world.add(e, new Health()).current = 3;
                world.add(e, new Team()).id = 2;
                out.add(e);
            }
            if (spawner.contains(key)) {
                int e = world.create();
                world.add(e, Transform.class).position.set(at);
                Spawner s = world.add(e, new Spawner());
                s.waitFor = Rooms.FIGHT;
                s.total = 2;
                out.add(e);
            }
        }

        @Override
        public int buildPiece(World world, Piece kind, float x, float z, float yawDegrees) {
            int e = world.create();
            world.add(e, Transform.class).position.set(x, 0f, z);
            return e;
        }
    }

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final WorldFlags flags = new WorldFlags(events);
    final WorldState state = new WorldState(world, events, flags);
    final Builder builder = new Builder();
    final SectorGenerator generator = TestModules.generator();
    final List<String> log = new ArrayList<>();
    final int player;
    final PrefabLibrary prefabs;
    WorldStreamer streamer;
    Rooms rooms;
    /** Sector (0, 0); after {@link #start} the streamer's own instance (rooms and pieces are found by identity). */
    SectorLayout layout;

    RoomsTest() {
        ComponentRegistry registry = new ComponentRegistry();
        CommonKit.register(registry);
        prefabs = new PrefabLibrary(registry, new KeyAssets(new JsonReader().parse(
                "{ \"version\": 1, \"components\": { \"Transform\": {}, \"Team\": { \"id\": 9 } } }")), events);
        layout = generator.generate(SEED, 0, 0);
        player = world.create();
        world.add(player, Transform.class);
        events.on(RoomEntered.class, e -> log.add("entered " + e.layout().roomKey(e.room())));
        events.on(RoomFightStarted.class, e -> log.add("fight " + e.layout().roomKey(e.room())));
        events.on(RoomCleared.class, e -> log.add("cleared " + e.layout().roomKey(e.room())));
        events.on(RoomFightAborted.class, e -> log.add("aborted " + e.layout().roomKey(e.room())));
        events.on(DoorOpened.class, e -> log.add("opened " + e.layout().roomKey(e.room()) + "/" + e.socket()));
        events.on(DoorLocked.class, e -> log.add("locked " + e.lock()));
        events.on(KeyTaken.class, e -> log.add("key " + e.tag()));
    }

    void start() {
        state.begin(SEED);
        streamer = new WorldStreamer(world, events, generator, SEED, builder, StreamSettings.defaults(CELL),
                () -> 0L);
        rooms = new Rooms(world, events, streamer, state, prefabs, RoomsSettings.defaults("prefab.key"));
        layout = generator.generate(SEED, 0, 0);
        Vector3 safe = rooms.safeRoomPosition(0, 0, new Vector3());
        moveTo(safe.x, safe.z);
        streamer.prime(safe.x, safe.z);
        layout = streamer.layout(0, 0);
    }

    void moveTo(float x, float z) {
        world.get(player, Transform.class).position.set(x, 0f, z);
    }

    /** Puts the player at a room's middle and runs a few frames. */
    void enter(int room) {
        Vector3 m = middle(room);
        moveTo(m.x, m.z);
        frames(3);
    }

    void frames(int n) {
        Transform t = world.get(player, Transform.class);
        for (int i = 0; i < n; i++) {
            streamer.update(t.position.x, t.position.z);
            rooms.update(player, DT);
        }
    }

    Vector3 middle(int room) {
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

    /** A point just inside a room, 0.5 m from the socket's opening. */
    Vector3 nearSocket(int room, int socket) {
        Vector3 p = new Vector3();
        SectorLayout.Room r = layout.room(room);
        int side = RoomGrid.socketPose(r.module().socket(socket), layout.worldCellX(r), layout.worldCellZ(r),
                r.turns(), CELL, p);
        return p.sub(RoomGrid.stepX(side) * 0.5f, 0f, RoomGrid.stepZ(side) * 0.5f);
    }

    /** The first connection from room A that is not locked and whose room B is not the safe room. */
    SectorLayout.Connection plainDoorFrom(int room) {
        for (SectorLayout.Connection c : layout.connections()) {
            if (c.lock() == null && (c.roomA() == room || c.roomB() == room)) {
                return c;
            }
        }
        throw new AssertionError("no plain door from room " + room);
    }

    int other(SectorLayout.Connection c, int room) {
        return c.roomA() == room ? c.roomB() : c.roomA();
    }

    Door door(int room, int socket) {
        return world.get(streamer.piece(layout, room, socket), Door.class);
    }

    // ---- criterion 1 ----

    @Test
    void theCurrentRoomFollowsThePlayerWithTheInset() {
        start();
        frames(1);
        assertThat(rooms.currentRoom()).isZero();
        assertThat(log).containsExactly("entered s0_0r0", "cleared s0_0r0");   // the safe room has no fight
        assertThat(state.isCleared(layout, 0)).isTrue();

        SectorLayout.Connection c = plainDoorFrom(0);
        int socket = c.roomA() == 0 ? c.socketA() : c.socketB();
        Vector3 doorway = nearSocket(0, socket);
        moveTo(doorway.x, doorway.z);
        frames(1);
        assertThat(rooms.currentRoom()).isEqualTo(-1);
        assertThat(rooms.currentLayout()).isNull();

        enter(0);
        assertThat(rooms.currentRoom()).isZero();
        assertThat(log).containsExactly("entered s0_0r0", "cleared s0_0r0", "opened s0_0r" + c.roomA() + "/"
                + c.socketA(), "entered s0_0r0");
    }

    @Test
    void roomAtAgreesWithTheFootprints() {
        for (long seed = 0; seed < 50; seed++) {
            SectorLayout l = generator.generate(seed, 1, -1);
            int covered = 0;
            for (int r = 0; r < l.roomCount(); r++) {
                SectorLayout.Room room = l.room(r);
                for (int i = 0; i < room.module().width(); i++) {
                    for (int j = 0; j < room.module().depth(); j++) {
                        assertThat(l.roomAt(room.cellX() + RoomGrid.turnX(i, j, room.turns()),
                                room.cellZ() + RoomGrid.turnZ(i, j, room.turns()))).isEqualTo(r);
                        covered++;
                    }
                }
            }
            int filled = 0;
            for (int x = -1; x <= l.grid(); x++) {
                for (int z = -1; z <= l.grid(); z++) {
                    filled += l.roomAt(x, z) >= 0 ? 1 : 0;
                }
            }
            assertThat(filled).isEqualTo(covered);
        }
    }

    // ---- criterion 2 ----

    @Test
    void aFightRoomShutsItsDoorsUntilItsHostilesAreBeaten() {
        int room = other(plainDoorFrom(0), 0);
        builder.hostile.add("s0_0r" + room);
        start();
        enter(room);

        assertThat(rooms.inFight()).isTrue();
        assertThat(log).contains("fight s0_0r" + room);
        for (int s = 0; s < layout.room(room).module().socketCount(); s++) {
            Door d = door(room, s);
            if (d != null) {
                assertThat(d.shut).isTrue();
            }
        }
        frames(60);
        assertThat(rooms.inFight()).isTrue();

        IntArray teams = world.family(Team.class, Health.class).entities();
        for (int i = 0; i < teams.size; i++) {
            world.get(teams.get(i), Health.class).dead = true;
        }
        frames(1);
        assertThat(rooms.inFight()).isFalse();
        assertThat(log).endsWith("cleared s0_0r" + room);
        assertThat(state.isCleared(layout, room)).isTrue();

        enter(0);
        enter(room);
        assertThat(rooms.inFight()).isFalse();
        assertThat(log.stream().filter(l -> l.equals("fight s0_0r" + room))).hasSize(1);
    }

    @Test
    void fightSpawnersStartWithTheFightAndMustFinish() {
        int room = other(plainDoorFrom(0), 0);
        builder.spawner.add("s0_0r" + room);
        start();
        IntArray spawners = new IntArray();
        spawners.addAll(world.family(Spawner.class).entities());
        Spawner s = world.get(spawners.first(), Spawner.class);
        assertThat(s.started).isFalse();

        enter(room);
        assertThat(s.started).isTrue();
        int a = spawn(spawners.first(), s);
        int b = spawn(spawners.first(), s);
        frames(1);
        assertThat(rooms.inFight()).isTrue();   // both spawned enemies alive
        world.destroy(a);
        world.destroy(b);
        frames(1);
        assertThat(rooms.inFight()).isFalse();
        assertThat(state.isCleared(layout, room)).isTrue();
    }

    /** What SpawnerSystem does for one instance. */
    int spawn(int spawner, Spawner s) {
        int e = world.create();
        s.spawned++;
        events.publish(new Spawned(spawner, e));
        return e;
    }

    // ---- criterion 3 ----

    @Test
    void doorsOpenOnApproachSlideDownStayOpenAndAreSaved() {
        start();
        frames(1);
        SectorLayout.Connection c = plainDoorFrom(0);
        int socket = c.roomA() == 0 ? c.socketA() : c.socketB();
        Door d = door(0, socket);
        assertThat(d.open).isFalse();
        int piece = streamer.piece(layout, 0, socket);
        assertThat(streamer.piece(layout, other(c, 0), c.roomA() == 0 ? c.socketB() : c.socketA()))
                .isEqualTo(piece);

        Vector3 near = nearSocket(0, socket);
        moveTo(near.x, near.z);
        frames(1);
        assertThat(d.open).isTrue();
        assertThat(state.isOpen(layout, 0, socket)).isTrue();
        frames(60);
        assertThat(d.slide).isEqualTo(d.travel);
        assertThat(world.get(piece, Transform.class).position.y).isEqualTo(-3f);

        enter(0);
        frames(30);
        assertThat(d.open).isTrue();   // walking away does not close it

        SaveData slot = new SaveData();
        state.capture();
        flags.save(slot);
        streamer.unloadAll();
        flags.load(SaveData.parse(slot.toJson()));
        streamer.prime(world.get(player, Transform.class).position.x, world.get(player, Transform.class).position.z);
        layout = streamer.layout(0, 0);
        Door reloaded = door(0, socket);
        assertThat(reloaded.open).isTrue();
        assertThat(reloaded.slide).isEqualTo(reloaded.travel);
        assertThat(world.get(streamer.piece(layout, 0, socket), Transform.class).position.y).isEqualTo(-3f);
    }

    @Test
    void doorsOfARunningFightDoNotOpen() {
        int room = other(plainDoorFrom(0), 0);
        builder.hostile.add("s0_0r" + room);
        start();
        enter(room);
        SectorLayout.Connection back = plainDoorFrom(0);
        int socket = back.roomA() == room ? back.socketA() : back.socketB();
        Vector3 near = nearSocket(room, socket);
        moveTo(near.x, near.z);
        frames(30);
        assertThat(door(room, socket).slide).isZero();
    }

    // ---- criterion 4 ----

    @Test
    void aLockedDoorNeedsItsKey() {
        start();
        SectorLayout.Connection locked = layout.connections().stream().filter(c -> c.lock() != null).findFirst()
                .orElseThrow();
        SectorLayout.Key key = layout.keys().get(0);
        int outer = layout.room(locked.roomA()).role().equals("boss") ? locked.roomB() : locked.roomA();
        int outerSocket = outer == locked.roomA() ? locked.socketA() : locked.socketB();
        enter(outer);
        Vector3 near = nearSocket(outer, outerSocket);
        moveTo(near.x, near.z);
        frames(10);
        assertThat(door(outer, outerSocket).open).isFalse();
        assertThat(log.stream().filter(l -> l.equals("locked key.boss"))).hasSize(1);

        // the key lies at its room's middle
        Vector3 k = middle(key.room());
        moveTo(k.x, k.z);
        frames(1);
        assertThat(log).contains("key key.boss");
        assertThat(state.isKeyTaken(layout, "key.boss")).isTrue();

        moveTo(near.x, near.z);
        frames(1);
        assertThat(door(outer, outerSocket).open).isTrue();
    }

    @Test
    void aTakenKeyDoesNotComeBack() {
        start();
        SectorLayout.Key key = layout.keys().get(0);
        Vector3 k = middle(key.room());
        moveTo(k.x, k.z);
        streamer.prime(k.x, k.z);
        assertThat(count()).isEqualTo(1);
        state.setKeyTaken(layout, key.tag());
        streamer.unloadAll();
        assertThat(count()).isZero();
        streamer.prime(k.x, k.z);
        assertThat(streamer.isLoaded(0, 0, key.room())).isTrue();
        assertThat(count()).isZero();
    }

    /** Living key pickups of sector (0, 0) (the test key prefab is team 9; the sector spans -6 m to 90 m). */
    int count() {
        int n = 0;
        IntArray teams = world.family(Team.class).entities();
        for (int i = 0; i < teams.size; i++) {
            Vector3 p = world.get(teams.get(i), Transform.class).position;
            boolean inSector = p.x > -6f && p.x < 90f && p.z > -6f && p.z < 90f;
            n += world.get(teams.get(i), Team.class).id == 9 && inSector ? 1 : 0;
        }
        return n;
    }

    // ---- criterion 5 ----

    @Test
    void abortingAFightResetsItWithoutClearingTheRoom() {
        int room = other(plainDoorFrom(0), 0);
        builder.spawner.add("s0_0r" + room);
        start();
        enter(room);
        IntArray spawners = new IntArray();
        spawners.addAll(world.family(Spawner.class).entities());
        Spawner s = world.get(spawners.first(), Spawner.class);
        int a = spawn(spawners.first(), s);

        rooms.abortFight();

        assertThat(rooms.inFight()).isFalse();
        assertThat(world.isAlive(a)).isFalse();
        assertThat(s.started).isFalse();
        assertThat(s.spawned).isZero();
        assertThat(state.isCleared(layout, room)).isFalse();
        assertThat(log).endsWith("aborted s0_0r" + room);
        for (int k = 0; k < layout.room(room).module().socketCount(); k++) {
            Door d = door(room, k);
            if (d != null) {
                assertThat(d.shut).isFalse();
            }
        }
        frames(2);   // still standing in the room: the fight runs again
        assertThat(rooms.inFight()).isTrue();
    }

    // ---- criterion 6 ----

    @Test
    void updateAllocatesNothingWhenNothingChanges() {
        start();
        enter(0);
        frames(200);
        // the current-thread form: getThreadAllocatedBytes(id) can allocate a long[1] itself (24 bytes)
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long allocated = 0;
        for (int i = 0; i < 21_000; i++) {
            long before = threads.getCurrentThreadAllocatedBytes();
            rooms.update(player, DT);
            if (i >= 20_000) {
                allocated += threads.getCurrentThreadAllocatedBytes() - before;
            }
        }
        assertThat(allocated).as("bytes allocated over 1,000 updates").isZero();
    }

    // ---- the rest ----

    @Test
    void safeRoomsAreFoundForSectorsNotYetGenerated() {
        start();
        Vector3 p = rooms.safeRoomPosition(9, -9, new Vector3());
        SectorLayout far = generator.generate(SEED, 9, -9);
        SectorLayout.Room safe = far.room(far.safeRoom());
        assertThat(p.x).isEqualTo(far.worldCellX(safe) * CELL);
        assertThat(p.z).isEqualTo(far.worldCellZ(safe) * CELL);
    }

    @Test
    void settingsAndTheKeyPrefabAreChecked() {
        assertThatThrownBy(() -> new RoomsSettings(0, 1f, 1f, 1f, "k")).hasMessageStartingWith("playerTeam");
        assertThatThrownBy(() -> new RoomsSettings(1, 1f, 0f, 1f, "k")).hasMessageStartingWith("openDistance");
        state.begin(SEED);
        streamer = new WorldStreamer(world, events, generator, SEED, builder, StreamSettings.defaults(CELL));
        assertThatThrownBy(() -> new Rooms(world, events, streamer, state, prefabs, RoomsSettings.defaults("nope")))
                .hasMessage("The key prefab \"nope\" is not in the manifest");
    }
}
