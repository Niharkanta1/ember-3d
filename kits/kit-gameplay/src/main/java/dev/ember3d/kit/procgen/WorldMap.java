package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.LongMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.save.WorldFlags;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the player knows of the world, for a map (F3-042): rooms the player visited, their door neighbours as outlines,
 * marks for special rooms, keys and locked doors. Built from layouts and the world flags, not from geometry, so a
 * loaded save shows its map before any room streams in. Caches are rebuilt only when a room is entered or cleared, a
 * door opens or a key is taken; {@link #visit} allocates nothing otherwise.
 */
@PublicApi
public final class WorldMap {

    /** How a room is drawn. */
    public enum Shown {
        /** Not known. */
        HIDDEN,
        /** Behind a door of a visited room: a hint of where to go. */
        OUTLINE,
        /** Entered by the player. */
        VISITED
    }

    /** A room's mark. */
    public enum Mark {
        NONE,
        /** The sector's safe room. */
        SAFE,
        /** A special room with the role {@code "boss"}. */
        BOSS,
        /** A special room with the role {@code "treasure"}. */
        TREASURE,
        /** Any other special room. */
        SPECIAL
    }

    /** A door as the map shows it. */
    public enum DoorKind {
        OPEN,
        CLOSED,
        /** Locked, and its key not taken. */
        LOCKED,
        /** The door to the neighbouring sector. */
        EXIT
    }

    /** Receives what {@link #visit} finds; doors and keys are reported for visited rooms only. */
    public interface Visitor {
        void room(SectorLayout layout, int room, Shown shown, boolean cleared, Mark mark);

        void door(SectorLayout layout, int room, int socket, int worldCellX, int worldCellZ, int side,
                DoorKind door);

        void key(SectorLayout layout, int room);
    }

    private static final Pattern ROOM_FLAG = Pattern.compile("s(-?\\d+)_(-?\\d+)r(\\d+)");

    /** One sector's map state, rebuilt when dirty. */
    private static final class Sector {
        final SectorLayout layout;
        final Shown[] shown;
        final boolean[] cleared;
        final Mark[] marks;
        final DoorKind[][] doors;
        final boolean[] keys;
        // per room footprint bounds in world cells
        final int[] minX;
        final int[] minZ;
        final int[] maxX;
        final int[] maxZ;

        Sector(SectorLayout layout) {
            this.layout = layout;
            int n = layout.roomCount();
            shown = new Shown[n];
            cleared = new boolean[n];
            marks = new Mark[n];
            doors = new DoorKind[n][];
            keys = new boolean[n];
            minX = new int[n];
            minZ = new int[n];
            maxX = new int[n];
            maxZ = new int[n];
            for (int r = 0; r < n; r++) {
                SectorLayout.Room room = layout.room(r);
                doors[r] = new DoorKind[room.module().socketCount()];
                int x0 = Integer.MAX_VALUE;
                int z0 = Integer.MAX_VALUE;
                int x1 = Integer.MIN_VALUE;
                int z1 = Integer.MIN_VALUE;
                for (int c = 0; c < 4; c++) {
                    int i = (c & 1) == 0 ? 0 : room.module().width() - 1;
                    int j = (c & 2) == 0 ? 0 : room.module().depth() - 1;
                    int x = layout.worldCellX(room) + RoomGrid.turnX(i, j, room.turns());
                    int z = layout.worldCellZ(room) + RoomGrid.turnZ(i, j, room.turns());
                    x0 = Math.min(x0, x);
                    z0 = Math.min(z0, z);
                    x1 = Math.max(x1, x);
                    z1 = Math.max(z1, z);
                }
                minX[r] = x0;
                minZ[r] = z0;
                maxX[r] = x1;
                maxZ[r] = z1;
            }
        }
    }

    private final WorldStreamer streamer;
    private final WorldState state;
    private final ProcgenRules rules;
    private final int grid;
    private final LongMap<Sector> sectors = new LongMap<>();
    /** Sectors with at least one visited room. */
    private final LongMap<Boolean> known = new LongMap<>();
    private final List<Subscription> subscriptions = new ArrayList<>(4);
    private boolean dirty = true;
    private int visitedRooms;

    /** Reads the visited rooms from the flags; create it after {@link WorldState} and {@link Rooms}. */
    public WorldMap(EventBus events, WorldStreamer streamer, WorldState state, WorldFlags flags) {
        this.streamer = streamer;
        this.state = state;
        this.rules = streamer.generator().rules();
        this.grid = rules.grid();
        for (String key : flags.keys()) {
            Matcher m = ROOM_FLAG.matcher(key);
            if (m.matches()) {
                int sx = Integer.parseInt(m.group(1));
                int sz = Integer.parseInt(m.group(2));
                if (state.isVisited(sx, sz, Integer.parseInt(m.group(3)))) {
                    known.put(key(sx, sz), Boolean.TRUE);
                }
            }
        }
        subscriptions.add(events.on(RoomEntered.class, e -> {
            known.put(key(e.layout().sectorX(), e.layout().sectorZ()), Boolean.TRUE);
            dirty = true;
        }));
        subscriptions.add(events.on(RoomCleared.class, e -> dirty = true));
        subscriptions.add(events.on(DoorOpened.class, e -> dirty = true));
        subscriptions.add(events.on(KeyTaken.class, e -> dirty = true));
    }

    public void dispose() {
        for (Subscription s : subscriptions) {
            s.cancel();
        }
        subscriptions.clear();
    }

    /** The room cell size in metres. */
    public float cellSize() {
        return streamer.settings().cellSize();
    }

    /** Cells along each side of a sector. */
    public int grid() {
        return grid;
    }

    /** How many rooms the player has visited, in the sectors the map knows. */
    public int visitedRooms() {
        refresh();
        return visitedRooms;
    }

    /** Marks the caches stale, for a game that changes flags directly (a loaded slot, a debug command). */
    public void invalidate() {
        dirty = true;
    }

    /**
     * Calls the visitor for every shown room whose footprint meets the world cell window (inclusive), then for the
     * doors and keys of its visited rooms.
     */
    public void visit(int minCellX, int minCellZ, int maxCellX, int maxCellZ, Visitor visitor) {
        refresh();
        int sx0 = Math.floorDiv(minCellX, grid);
        int sx1 = Math.floorDiv(maxCellX, grid);
        int sz0 = Math.floorDiv(minCellZ, grid);
        int sz1 = Math.floorDiv(maxCellZ, grid);
        for (int sz = sz0; sz <= sz1; sz++) {
            for (int sx = sx0; sx <= sx1; sx++) {
                Sector s = sectors.get(key(sx, sz));
                if (s == null) {
                    continue;
                }
                for (int r = 0; r < s.shown.length; r++) {
                    if (s.shown[r] == Shown.HIDDEN || s.maxX[r] < minCellX || s.minX[r] > maxCellX
                            || s.maxZ[r] < minCellZ || s.minZ[r] > maxCellZ) {
                        continue;
                    }
                    visitor.room(s.layout, r, s.shown[r], s.cleared[r], s.marks[r]);
                }
                for (int r = 0; r < s.shown.length; r++) {
                    if (s.shown[r] != Shown.VISITED || s.maxX[r] < minCellX || s.minX[r] > maxCellX
                            || s.maxZ[r] < minCellZ || s.minZ[r] > maxCellZ) {
                        continue;
                    }
                    SectorLayout.Room room = s.layout.room(r);
                    for (int k = 0; k < s.doors[r].length; k++) {
                        DoorKind d = s.doors[r][k];
                        if (d == null) {
                            continue;
                        }
                        RoomSocket socket = room.module().socket(k);
                        int cx = s.layout.worldCellX(room) + RoomGrid.turnX(socket.cellX(), socket.cellZ(),
                                room.turns());
                        int cz = s.layout.worldCellZ(room) + RoomGrid.turnZ(socket.cellX(), socket.cellZ(),
                                room.turns());
                        visitor.door(s.layout, r, k, cx, cz, RoomGrid.turnSide(socket.side(), room.turns()), d);
                    }
                    if (s.keys[r]) {
                        visitor.key(s.layout, r);
                    }
                }
            }
        }
    }

    /** The map's state of a room of a sector it knows (tests, debug), or HIDDEN. */
    public Shown shown(int sx, int sz, int room) {
        refresh();
        Sector s = sectors.get(key(sx, sz));
        return s == null || room < 0 || room >= s.shown.length ? Shown.HIDDEN : s.shown[room];
    }

    // ---- caches ----

    private void refresh() {
        if (!dirty) {
            return;
        }
        dirty = false;
        // the known sectors and their neighbours (outlines across exits)
        List<long[]> wanted = new ArrayList<>();
        for (LongMap.Entry<Boolean> e : known.entries()) {
            int sx = (int) (e.key >> 32);
            int sz = (int) e.key;
            wanted.add(new long[] {sx, sz});
            for (int side = 0; side < 4; side++) {
                wanted.add(new long[] {sx + RoomGrid.stepX(side), sz + RoomGrid.stepZ(side)});
            }
        }
        for (long[] w : wanted) {
            long k = key((int) w[0], (int) w[1]);
            if (!sectors.containsKey(k)) {
                sectors.put(k, new Sector(layout((int) w[0], (int) w[1])));
            }
        }
        visitedRooms = 0;
        for (LongMap.Entry<Sector> e : sectors.entries()) {
            Sector s = e.value;
            SectorLayout l = s.layout;
            for (int r = 0; r < l.roomCount(); r++) {
                boolean visited = state.isVisited(l.sectorX(), l.sectorZ(), r);
                s.shown[r] = visited ? Shown.VISITED : Shown.HIDDEN;
                s.cleared[r] = visited && state.isCleared(l, r);
                s.marks[r] = mark(l, r);
                visitedRooms += visited ? 1 : 0;
            }
        }
        for (LongMap.Entry<Sector> e : sectors.entries()) {
            Sector s = e.value;
            SectorLayout l = s.layout;
            for (SectorLayout.Connection c : l.connections()) {
                boolean a = s.shown[c.roomA()] == Shown.VISITED;
                boolean b = s.shown[c.roomB()] == Shown.VISITED;
                if (a && !b) {
                    s.shown[c.roomB()] = Shown.OUTLINE;
                } else if (b && !a) {
                    s.shown[c.roomA()] = Shown.OUTLINE;
                }
                DoorKind kind = c.lock() != null && !state.isKeyTaken(l, c.lock()) ? DoorKind.LOCKED
                        : state.isOpen(l, c.roomA(), c.socketA()) ? DoorKind.OPEN : DoorKind.CLOSED;
                s.doors[c.roomA()][c.socketA()] = kind;
                s.doors[c.roomB()][c.socketB()] = kind;
            }
            for (SectorLayout.Exit x : l.exits()) {
                s.doors[x.room()][x.socket()] = DoorKind.EXIT;
                Sector n = sectors.get(key(x.neighbourX(), x.neighbourZ()));
                if (n == null) {
                    continue;
                }
                SectorLayout.Exit back = n.layout.exits().get(RoomGrid.opposite(x.side()));
                if (s.shown[x.room()] == Shown.HIDDEN && n.shown[back.room()] == Shown.VISITED
                        && state.isVisited(n.layout.sectorX(), n.layout.sectorZ(), back.room())) {
                    s.shown[x.room()] = Shown.OUTLINE;
                }
            }
            for (int r = 0; r < s.keys.length; r++) {
                s.keys[r] = false;
            }
            for (SectorLayout.Key k : l.keys()) {
                s.keys[k.room()] = s.shown[k.room()] == Shown.VISITED && !state.isKeyTaken(l, k.tag());
            }
        }
    }

    private Mark mark(SectorLayout layout, int room) {
        String role = layout.room(room).role();
        if (room == layout.safeRoom()) {
            return Mark.SAFE;
        }
        if (role.equals(rules.fillRole())) {
            return Mark.NONE;
        }
        return switch (role) {
            case "boss" -> Mark.BOSS;
            case "treasure" -> Mark.TREASURE;
            default -> Mark.SPECIAL;
        };
    }

    private SectorLayout layout(int sx, int sz) {
        SectorLayout kept = streamer.layout(sx, sz);
        return kept != null ? kept : streamer.generator().generate(streamer.worldSeed(), sx, sz);
    }

    private static long key(int sx, int sz) {
        return ((long) sx << 32) | (sz & 0xffffffffL);
    }
}
