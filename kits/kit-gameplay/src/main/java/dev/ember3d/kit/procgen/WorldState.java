package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.save.WorldFlags;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * The persistent state of a generated world (F3-040), kept in the play-through's {@link WorldFlags} so a save slot
 * holds it: the world's seed and generator version, and one flag per changed room, {@code "s<sx>_<sz>r<n>"} =
 * {@code "<state>,<opened>,<removed>"} (state bits 1 seen, 2 cleared, 4 visited; a bit per socket whose door is open; the indices
 * of the room's level entities that are gone, all base 36). Doors between sectors are flags of their own,
 * {@code "s<sx>_<sz>x<side>"}, named by the sector on the edge's -X or -Z side; taken keys are {@code "s<sx>_<sz>k<tag>"}.
 *
 * <p>It listens to {@link RoomLoaded} and {@link RoomUnloading}: a room's removed entities are destroyed when it
 * loads (create this before anything else that listens), and entities of a loaded room that are no longer alive are
 * recorded when it unloads or on {@link #capture()}. Destroying an entity is all game code does.
 */
@PublicApi
public final class WorldState {

    /** How a loaded save's world fits this build's generator. */
    public enum Resume {
        /** Made by this generator version: every room as it was left. */
        SAME,
        /** Made by an older version: the seed is kept and every room is reset (tell the player). */
        ROOMS_RESET
    }

    public static final String SEED = "world.seed";
    public static final String GENERATOR = "world.generator";

    private static final int SEEN = 1;
    private static final int CLEARED = 2;
    private static final int VISITED = 4;
    private static final Pattern ROOM_KEY = Pattern.compile("s-?\\d+_-?\\d+(r\\d+|x\\d+|k.+)");
    private static final Log LOG = Log.get("procgen");

    /** A room's parsed flag. */
    private static final class RoomFlag {
        int state;
        long opened;
        final IntArray removed = new IntArray();
    }

    /** A loaded room: a copy of its entity list (F3-039's array is valid during the event only). */
    private record Loaded(SectorLayout layout, int room, IntArray entities) {
    }

    private final World world;
    private final WorldFlags flags;
    private final Map<String, Loaded> loaded = new LinkedHashMap<>();
    private final List<Subscription> subscriptions = new ArrayList<>(2);

    /** Subscribes to the room events; create it before other listeners of {@link RoomLoaded}. */
    public WorldState(World world, EventBus events, WorldFlags flags) {
        this.world = world;
        this.flags = flags;
        subscriptions.add(events.on(RoomLoaded.class, this::onLoaded));
        subscriptions.add(events.on(RoomUnloading.class, this::onUnloading));
    }

    /** Cancels the subscriptions; the flags stay. */
    public void dispose() {
        for (Subscription s : subscriptions) {
            s.cancel();
        }
        subscriptions.clear();
        loaded.clear();
    }

    // ---- the header ----

    /** Starts a new world: writes the seed and this build's generator version. */
    public void begin(long seed) {
        flags.set(SEED, Long.toString(seed));
        flags.set(GENERATOR, SectorGenerator.VERSION);
    }

    /**
     * Checks a loaded save's world against this build's generator. An older version resets every room (their states
     * would land on other rooms of the new layout) and keeps the seed.
     *
     * @throws ProcgenException without a world header, or for a save made by a newer generator
     */
    public Resume resume() {
        seed();
        int version = flags.getInt(GENERATOR, -1);
        if (version < 0) {
            throw new ProcgenException("This save has no generated world", List.of("the flag " + GENERATOR
                    + " is missing"));
        }
        if (version > SectorGenerator.VERSION) {
            throw new ProcgenException("This save was made by a newer game", List.of("its world generator is version "
                    + version + "; this game has version " + SectorGenerator.VERSION));
        }
        if (version == SectorGenerator.VERSION) {
            return Resume.SAME;
        }
        for (String key : new ArrayList<>(flags.keys())) {
            if (ROOM_KEY.matcher(key).matches()) {
                flags.remove(key);
            }
        }
        flags.set(GENERATOR, SectorGenerator.VERSION);
        LOG.info("World of generator version " + version + " resumed with version " + SectorGenerator.VERSION
                + ": rooms reset");
        return Resume.ROOMS_RESET;
    }

    /**
     * The world's seed.
     *
     * @throws ProcgenException without a world header
     */
    public long seed() {
        String text = flags.getString(SEED, null);
        if (text == null) {
            throw new ProcgenException("This save has no generated world", List.of("the flag " + SEED
                    + " is missing"));
        }
        try {
            return Long.parseLong(text);
        } catch (NumberFormatException e) {
            throw new ProcgenException("This save's world is damaged", List.of(SEED + " is \"" + text + "\""));
        }
    }

    // ---- rooms ----

    /** Whether the room has been loaded at least once in this world. */
    public boolean isSeen(int sx, int sz, int room) {
        return (read("s" + sx + "_" + sz + "r" + room).state & SEEN) != 0;
    }

    /** Whether the player has entered the room (F3-042: the map shows visited rooms); loading alone is "seen". */
    public boolean isVisited(int sx, int sz, int room) {
        return (read("s" + sx + "_" + sz + "r" + room).state & VISITED) != 0;
    }

    /** Marks the room visited; {@link Rooms} calls it when the player enters a room. */
    public void setVisited(SectorLayout layout, int room) {
        String key = key(layout, room);
        RoomFlag f = read(key);
        if ((f.state & VISITED) == 0) {
            f.state |= VISITED;
            write(key, f);
        }
    }

    public boolean isCleared(SectorLayout layout, int room) {
        return (read(key(layout, room)).state & CLEARED) != 0;
    }

    /** Marks the room cleared for good (GD3-001: rooms do not repopulate). */
    public void setCleared(SectorLayout layout, int room) {
        String key = key(layout, room);
        RoomFlag f = read(key);
        f.state |= CLEARED;
        write(key, f);
    }

    /** Whether the door at that socket is open; both rooms of a door, and both sectors of an exit, agree. */
    public boolean isOpen(SectorLayout layout, int room, int socket) {
        Door d = door(layout, room, socket);
        if (d.exitKey != null) {
            return flags.getBool(d.exitKey, false);
        }
        return (read(key(layout, d.room)).opened & (1L << d.socket)) != 0;
    }

    /**
     * Opens or closes the door at that socket.
     *
     * @throws IllegalArgumentException for a cap or a room or socket out of range
     */
    public void setOpen(SectorLayout layout, int room, int socket, boolean open) {
        Door d = door(layout, room, socket);
        if (d.exitKey != null) {
            if (open) {
                flags.set(d.exitKey, true);
            } else {
                flags.remove(d.exitKey);
            }
            return;
        }
        String key = key(layout, d.room);
        RoomFlag f = read(key);
        f.opened = open ? f.opened | (1L << d.socket) : f.opened & ~(1L << d.socket);
        write(key, f);
    }

    /** Whether the room's level entity at that index (node order of its module) is gone for good. */
    public boolean isRemoved(SectorLayout layout, int room, int entityIndex) {
        return read(key(layout, room)).removed.contains(entityIndex);
    }

    /** Whether the sector's key with that tag was taken (F3-041). */
    public boolean isKeyTaken(SectorLayout layout, String tag) {
        return flags.getBool(keyFlag(layout, tag), false);
    }

    /** Records that the sector's key with that tag was taken (F3-041). */
    public void setKeyTaken(SectorLayout layout, String tag) {
        flags.set(keyFlag(layout, tag), true);
    }

    private static String keyFlag(SectorLayout layout, String tag) {
        return "s" + layout.sectorX() + "_" + layout.sectorZ() + "k" + tag;
    }

    /** Records the entities of loaded rooms that are no longer alive; call it before saving, between frames. */
    public void capture() {
        for (Map.Entry<String, Loaded> e : loaded.entrySet()) {
            record(e.getKey(), e.getValue().entities());
        }
    }

    /** How many rooms and exits have a flag. */
    public int roomFlagCount() {
        int n = 0;
        for (String key : flags.keys()) {
            if (ROOM_KEY.matcher(key).matches()) {
                n++;
            }
        }
        return n;
    }

    // ---- events ----

    private void onLoaded(RoomLoaded event) {
        String key = event.layout().roomKey(event.room());
        RoomFlag f = read(key);
        IntArray entities = event.entities();
        boolean warned = false;
        for (int i = 0; i < f.removed.size; i++) {
            int index = f.removed.get(i);
            if (index >= entities.size) {
                if (!warned) {
                    LOG.warn("Room " + key + " (" + event.layout().room(event.room()).module().asset() + ") has "
                            + entities.size + " entities; its saved state removes entity " + index + " (ignored)");
                    warned = true;
                }
            } else if (world.isAlive(entities.get(index))) {
                world.destroy(entities.get(index));
            }
        }
        if ((f.state & SEEN) == 0) {
            f.state |= SEEN;
            write(key, f);
        }
        loaded.put(key, new Loaded(event.layout(), event.room(), new IntArray(entities)));
    }

    private void onUnloading(RoomUnloading event) {
        String key = event.layout().roomKey(event.room());
        Loaded l = loaded.remove(key);
        if (l != null) {
            record(key, l.entities());
        }
    }

    private void record(String key, IntArray entities) {
        RoomFlag f = null;
        for (int i = 0; i < entities.size; i++) {
            if (!world.isAlive(entities.get(i))) {
                if (f == null) {
                    f = read(key);
                }
                if (!f.removed.contains(i)) {
                    f.removed.add(i);
                }
            }
        }
        if (f != null) {
            f.removed.sort();
            write(key, f);
        }
    }

    // ---- doors ----

    /** Where a door's state is stored: a room and socket of this layout, or an exit flag. */
    private record Door(int room, int socket, String exitKey) {
    }

    private static Door door(SectorLayout layout, int room, int socket) {
        if (room < 0 || room >= layout.roomCount()) {
            throw new IllegalArgumentException("room " + room + " of " + layout.roomCount());
        }
        if (socket < 0 || socket >= layout.room(room).module().socketCount()) {
            throw new IllegalArgumentException("socket " + socket + " of room " + room + " ("
                    + layout.room(room).module().asset() + ")");
        }
        for (SectorLayout.Connection c : layout.connections()) {
            if ((c.roomA() == room && c.socketA() == socket) || (c.roomB() == room && c.socketB() == socket)) {
                return new Door(c.roomA(), c.socketA(), null);
            }
        }
        for (SectorLayout.Exit e : layout.exits()) {
            if (e.room() == room && e.socket() == socket) {
                // named by the sector on the edge's -X / -Z side, facing +X / +Z
                if (e.side() < 2) {
                    return new Door(-1, -1, "s" + layout.sectorX() + "_" + layout.sectorZ() + "x" + e.side());
                }
                int side = e.side() - 2;
                return new Door(-1, -1, "s" + e.neighbourX() + "_" + e.neighbourZ() + "x" + side);
            }
        }
        throw new IllegalArgumentException("socket " + socket + " of room " + room + " is capped: it has no door");
    }

    // ---- flags ----

    private static String key(SectorLayout layout, int room) {
        return layout.roomKey(room);
    }

    /** The room's flag, parsed into a fresh object; a malformed flag reads as unchanged, with a warning. */
    private RoomFlag read(String key) {
        RoomFlag f = new RoomFlag();
        String text = flags.getString(key, null);
        if (text == null || text.isEmpty()) {
            return f;
        }
        try {
            String[] parts = text.split(",", -1);
            if (parts.length > 3) {
                throw new NumberFormatException("too many fields");
            }
            f.state = Integer.parseInt(parts[0], 36);
            if (parts.length > 1 && !parts[1].isEmpty()) {
                f.opened = Long.parseLong(parts[1], 36);
            }
            if (parts.length > 2 && !parts[2].isEmpty()) {
                for (String index : parts[2].split("\\.")) {
                    int i = Integer.parseInt(index, 36);
                    if (i < 0) {
                        throw new NumberFormatException("negative index");
                    }
                    f.removed.add(i);
                }
            }
            return f;
        } catch (NumberFormatException e) {
            LOG.warn("World flag " + key + " = \"" + text + "\" is malformed; the room reads as unchanged");
            return new RoomFlag();
        }
    }

    private void write(String key, RoomFlag f) {
        StringBuilder b = new StringBuilder(16).append(Integer.toString(f.state, 36));
        if (f.opened != 0 || f.removed.size > 0) {
            b.append(',');
            if (f.opened != 0) {
                b.append(Long.toString(f.opened, 36));
            }
        }
        if (f.removed.size > 0) {
            b.append(',');
            for (int i = 0; i < f.removed.size; i++) {
                if (i > 0) {
                    b.append('.');
                }
                b.append(Integer.toString(f.removed.get(i), 36));
            }
        }
        flags.set(key, b.toString());
    }
}
