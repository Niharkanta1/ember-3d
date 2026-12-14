package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.save.SaveData;
import dev.ember3d.save.WorldFlags;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** World persistence (F3-040) with the F3-038 test modules and a streamer whose rooms have five entities each. */
class WorldStateTest {

    private static final float CELL = 12f;
    private static final int ENTITIES = 5;

    /** Five entities per room, one per piece. */
    static final class Builder implements RoomBuilder {
        @Override
        public void buildRoom(World world, SectorLayout layout, SectorLayout.Room room, Matrix4 placement,
                IntArray out) {
            for (int i = 0; i < ENTITIES; i++) {
                out.add(world.create());
            }
        }

        @Override
        public int buildPiece(World world, Piece kind, float x, float z, float yawDegrees) {
            return world.create();
        }
    }

    /** One play session: a world, its events, flags, state and streamer. */
    final class Session {
        final World world = new World(false);
        final DefaultEventBus events = new DefaultEventBus(false);
        final WorldFlags flags = new WorldFlags(events);
        final WorldState state = new WorldState(world, events, flags);
        final Map<String, IntArray> rooms = new HashMap<>();
        WorldStreamer streamer;

        Session() {
            events.on(RoomLoaded.class, e -> rooms.put(e.layout().roomKey(e.room()), new IntArray(e.entities())));
        }

        void start() {
            streamer = new WorldStreamer(world, events, generator, state.seed(), new Builder(),
                    StreamSettings.defaults(CELL), () -> 0L);
        }

        String save() {
            state.capture();
            SaveData slot = new SaveData();
            flags.save(slot);
            return slot.toJson();
        }

        void load(String json) {
            flags.load(SaveData.parse(json));
        }

        void settle(float x, float z) {
            for (int i = 0; i < 500; i++) {
                streamer.update(x, z);
                if (streamer.stats().waitingRooms() == 0) {
                    return;
                }
            }
        }
    }

    private SectorGenerator generator;

    @BeforeEach
    void setUp() {
        generator = TestModules.generator();
    }

    // ---- criterion 1 ----

    @Test
    void aNewWorldsHeaderSurvivesASave() {
        Session a = new Session();
        a.state.begin(-1234567890123L);
        String json = a.save();

        Session b = new Session();
        b.load(json);
        assertThat(b.state.resume()).isEqualTo(WorldState.Resume.SAME);
        assertThat(b.state.seed()).isEqualTo(-1234567890123L);
        assertThat(b.flags.getInt(WorldState.GENERATOR, -1)).isEqualTo(SectorGenerator.VERSION);
    }

    // ---- criterion 2 ----

    @Test
    void removedEntitiesStayRemovedAcrossASave() {
        Session a = new Session();
        a.state.begin(42);
        a.start();
        a.streamer.prime(48f, 48f);
        IntArray safe = a.rooms.get("s0_0r0");
        a.world.destroy(safe.get(2));
        a.world.destroy(safe.get(4));
        a.settle(48f + 400f, 48f);                       // walk away: room 0 unloads and records them
        assertThat(a.streamer.isLoaded(0, 0, 0)).isFalse();
        assertThat(a.flags.getString("s0_0r0", null)).isEqualTo("1,,2.4");
        String json = a.save();

        Session b = new Session();
        b.load(json);
        b.state.resume();
        b.start();
        // a game handler subscribed after WorldState sees the room as it was left
        Map<Integer, Boolean> aliveInHandler = new HashMap<>();
        b.events.on(RoomLoaded.class, e -> {
            if (e.room() == 0 && e.layout().sectorX() == 0 && e.layout().sectorZ() == 0) {
                for (int i = 0; i < e.entities().size; i++) {
                    aliveInHandler.put(i, b.world.isAlive(e.entities().get(i)));
                }
            }
        });
        b.streamer.prime(48f, 48f);
        assertThat(aliveInHandler).containsExactlyInAnyOrderEntriesOf(
                Map.of(0, true, 1, true, 2, false, 3, true, 4, false));
        SectorLayout layout = b.streamer.layout(0, 0);
        assertThat(b.state.isRemoved(layout, 0, 2)).isTrue();
        assertThat(b.state.isRemoved(layout, 0, 3)).isFalse();
    }

    @Test
    void captureRecordsRemovalsInLoadedRooms() {
        Session a = new Session();
        a.state.begin(42);
        a.start();
        a.streamer.prime(48f, 48f);
        a.world.destroy(a.rooms.get("s0_0r0").get(1));
        String json = a.save();

        Session b = new Session();
        b.load(json);
        assertThat(b.flags.getString("s0_0r0", null)).isEqualTo("1,,1");
    }

    // ---- criterion 3 ----

    @Test
    void seenClearedAndOpenRoundTripAndBothSidesOfADoorAgree() {
        Session a = new Session();
        a.state.begin(7);
        a.start();
        a.streamer.prime(48f, 48f);
        SectorLayout layout = a.streamer.layout(0, 0);
        SectorLayout east = generator.generate(7, 1, 0);
        SectorLayout.Connection door = layout.connections().get(0);
        SectorLayout.Exit out = layout.exits().get(1);           // +X, owned by sector (0, 0)
        SectorLayout.Exit in = east.exits().get(3);              // the same opening, seen from (1, 0)
        SectorLayout.Exit south = layout.exits().get(2);         // -Z, owned by sector (0, -1)

        a.state.setCleared(layout, door.roomB());
        a.state.setOpen(layout, door.roomB(), door.socketB(), true);
        a.state.setOpen(east, in.room(), in.socket(), true);
        a.state.setOpen(layout, south.room(), south.socket(), true);
        String json = a.save();

        Session b = new Session();
        b.load(json);
        assertThat(b.state.isSeen(0, 0, 0)).isTrue();
        assertThat(b.state.isSeen(5, 5, 0)).isFalse();
        assertThat(b.state.isCleared(layout, door.roomB())).isTrue();
        assertThat(b.state.isCleared(layout, door.roomA())).isFalse();
        assertThat(b.state.isOpen(layout, door.roomA(), door.socketA())).isTrue();
        assertThat(b.state.isOpen(layout, door.roomB(), door.socketB())).isTrue();
        assertThat(b.state.isOpen(layout, out.room(), out.socket())).isTrue();
        assertThat(b.flags.getBool("s0_0x1", false)).isTrue();
        assertThat(b.flags.getBool("s0_-1x0", false)).isTrue();

        b.state.setOpen(layout, door.roomA(), door.socketA(), false);
        assertThat(b.state.isOpen(layout, door.roomB(), door.socketB())).isFalse();
        b.state.setOpen(layout, out.room(), out.socket(), false);
        assertThat(b.state.isOpen(east, in.room(), in.socket())).isFalse();
    }

    @Test
    void capsHaveNoDoor() {
        Session a = new Session();
        SectorLayout layout = generator.generate(7, 0, 0);
        SectorLayout.Cap cap = layout.caps().get(0);

        assertThatThrownBy(() -> a.state.setOpen(layout, cap.room(), cap.socket(), true))
                .isInstanceOf(IllegalArgumentException.class).hasMessageEndingWith("is capped: it has no door");
        assertThatThrownBy(() -> a.state.isOpen(layout, layout.roomCount(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- criterion 4 ----

    @Test
    void anOlderGeneratorResetsTheRoomsAndKeepsTheSeed() {
        Session a = new Session();
        a.state.begin(42);
        a.start();
        a.streamer.prime(48f, 48f);
        a.state.setOpen(generator.generate(42, 0, 0), 0, doorSocket(generator.generate(42, 0, 0)), true);
        a.flags.set(WorldState.GENERATOR, SectorGenerator.VERSION - 1);
        a.flags.set("chest.town.opened", true);
        String json = a.save();

        Session b = new Session();
        b.load(json);
        assertThat(b.state.roomFlagCount()).isGreaterThan(1);
        assertThat(b.state.resume()).isEqualTo(WorldState.Resume.ROOMS_RESET);
        assertThat(b.state.roomFlagCount()).isZero();
        assertThat(b.state.seed()).isEqualTo(42);
        assertThat(b.flags.getInt(WorldState.GENERATOR, -1)).isEqualTo(SectorGenerator.VERSION);
        assertThat(b.flags.getBool("chest.town.opened", false)).isTrue();
    }

    /** The socket of room 0's first door. */
    private static int doorSocket(SectorLayout layout) {
        for (SectorLayout.Connection c : layout.connections()) {
            if (c.roomA() == 0) {
                return c.socketA();
            }
            if (c.roomB() == 0) {
                return c.socketB();
            }
        }
        throw new AssertionError("room 0 has no door");
    }

    @Test
    void aNewerGeneratorOrNoHeaderFails() {
        Session a = new Session();
        assertThat(catchThrowableOfType(ProcgenException.class, a.state::resume).getMessage())
                .startsWith("This save has no generated world");

        a.state.begin(42);
        a.flags.set(WorldState.GENERATOR, SectorGenerator.VERSION + 1);
        ProcgenException e = catchThrowableOfType(ProcgenException.class, a.state::resume);
        assertThat(e.getMessage()).startsWith("This save was made by a newer game");
        assertThat(e.problems()).containsExactly("its world generator is version " + (SectorGenerator.VERSION + 1)
                + "; this game has version " + SectorGenerator.VERSION);
    }

    // ---- criterion 5 ----

    @Test
    void fiftyChangedRoomsTakeUnderFourKilobytes() {
        Session a = new Session();
        a.state.begin(42);
        a.start();
        a.events.on(RoomLoaded.class, e -> {
            // every room: two entities broken, cleared, one door opened
            a.world.destroy(e.entities().get(1));
            a.world.destroy(e.entities().get(3));
            a.state.setCleared(e.layout(), e.room());
            for (SectorLayout.Connection c : e.layout().connections()) {
                if (c.roomA() == e.room()) {
                    a.state.setOpen(e.layout(), c.roomA(), c.socketA(), true);
                    break;
                }
            }
        });
        float x = 48f;
        while (a.state.roomFlagCount() < 50) {
            a.settle(x, 48f);
            x += 12f;
        }
        a.state.capture();
        SaveData slot = new SaveData();
        a.flags.save(slot);
        int bytes = slot.child("flags").toJson().length();
        int rooms = a.state.roomFlagCount();
        System.out.printf("F3-040 save: %d bytes of flags for %d changed rooms (%.0f per 50)%n", bytes, rooms,
                bytes * 50.0 / rooms);
        assertThat(bytes * 50.0 / rooms).isLessThan(4096);
    }

    // ---- criterion 6 ----

    @Test
    void malformedFlagsAndOutOfRangeIndicesAreIgnored() {
        Session a = new Session();
        a.state.begin(42);
        a.flags.set("s0_0r0", "zz,!!,");
        a.flags.set("s0_0r1", "1,,z.2");                          // entity 35 does not exist; entity 2 does
        a.start();
        SectorLayout layout = generator.generate(42, 0, 0);
        assertThat(a.state.isCleared(layout, 0)).isFalse();

        a.streamer.prime(48f, 48f);

        assertThat(a.world.isAlive(a.rooms.get("s0_0r1").get(2))).isFalse();
        assertThat(a.world.isAlive(a.rooms.get("s0_0r1").get(4))).isTrue();
        assertThat(a.state.isSeen(0, 0, 0)).isTrue();             // the bad flag was replaced
        assertThat(a.flags.getString("s0_0r0", null)).isEqualTo("1");
    }
}
