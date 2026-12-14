package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import java.util.Arrays;
import java.util.List;

/**
 * One generated sector (F3-038): plain data, no entities. Rooms are numbered in placement order, which is stable for
 * a world seed, a sector and {@link SectorGenerator#VERSION}, so {@link #roomKey} can name a room in a save. Immutable.
 */
@PublicApi
public final class SectorLayout {

    /**
     * A placed room: its module, the sector cell its module cell (0, 0) sits on, its quarter turns about +Y, its role
     * and its door count from the safe room.
     */
    public record Room(int index, RoomModule module, int cellX, int cellZ, int turns, String role, int depth) {
    }

    /** Two room sockets joined by a door; {@code lock} is the key tag of a locked door, or null. */
    public record Connection(int roomA, int socketA, int roomB, int socketB, String lock) {
    }

    /**
     * A door out of the sector: the room socket, the side it faces (0 = +Z, 1 = +X, 2 = -Z, 3 = -X), the cell index
     * along that edge, and the neighbouring sector it leads to.
     */
    public record Exit(int room, int socket, int side, int edgeCell, int neighbourX, int neighbourZ) {
    }

    /** An unused socket, closed by a wall piece. */
    public record Cap(int room, int socket) {
    }

    /** A key with that tag lies in that room. */
    public record Key(int room, String tag) {
    }

    private final long worldSeed;
    private final int sectorX;
    private final int sectorZ;
    private final int version;
    private final int attempt;
    private final int grid;
    private final List<Room> rooms;
    private final int safeRoom;
    private final List<Connection> connections;
    private final List<Exit> exits;
    private final List<Cap> caps;
    private final List<Key> keys;
    private final long hash;
    private final int[] cells;

    SectorLayout(long worldSeed, int sectorX, int sectorZ, int version, int attempt, int grid, List<Room> rooms,
            int safeRoom, List<Connection> connections, List<Exit> exits, List<Cap> caps, List<Key> keys) {
        this.worldSeed = worldSeed;
        this.sectorX = sectorX;
        this.sectorZ = sectorZ;
        this.version = version;
        this.attempt = attempt;
        this.grid = grid;
        this.rooms = List.copyOf(rooms);
        this.safeRoom = safeRoom;
        this.connections = List.copyOf(connections);
        this.exits = List.copyOf(exits);
        this.caps = List.copyOf(caps);
        this.keys = List.copyOf(keys);
        this.hash = computeHash();
        this.cells = new int[grid * grid];
        Arrays.fill(cells, -1);
        for (Room r : this.rooms) {
            for (int i = 0; i < r.module().width(); i++) {
                for (int j = 0; j < r.module().depth(); j++) {
                    int x = r.cellX() + RoomGrid.turnX(i, j, r.turns());
                    int z = r.cellZ() + RoomGrid.turnZ(i, j, r.turns());
                    cells[z * grid + x] = r.index();
                }
            }
        }
    }

    /** The room covering sector cell (cellX, cellZ), or -1 for an empty cell or one outside the sector (F3-041). */
    public int roomAt(int cellX, int cellZ) {
        if (cellX < 0 || cellZ < 0 || cellX >= grid || cellZ >= grid) {
            return -1;
        }
        return cells[cellZ * grid + cellX];
    }

    public long worldSeed() {
        return worldSeed;
    }

    public int sectorX() {
        return sectorX;
    }

    public int sectorZ() {
        return sectorZ;
    }

    /** The generator version that made it ({@link SectorGenerator#VERSION}). */
    public int version() {
        return version;
    }

    /** Which attempt succeeded (0 for the first). */
    public int attempt() {
        return attempt;
    }

    /** Cells along each side of the sector. */
    public int grid() {
        return grid;
    }

    public int roomCount() {
        return rooms.size();
    }

    public Room room(int index) {
        return rooms.get(index);
    }

    /** The index of the safe room in the sector's middle. */
    public int safeRoom() {
        return safeRoom;
    }

    /** The world cell of the room's module cell (0, 0) along X, for {@code RoomGrid.placement}. */
    public int worldCellX(Room room) {
        return sectorX * grid + room.cellX();
    }

    /** The world cell of the room's module cell (0, 0) along Z, for {@code RoomGrid.placement}. */
    public int worldCellZ(Room room) {
        return sectorZ * grid + room.cellZ();
    }

    /** The doors between rooms, in the order they were made, unmodifiable. */
    public List<Connection> connections() {
        return connections;
    }

    /** The four doors out of the sector, by side (+Z, +X, -Z, -X), unmodifiable. */
    public List<Exit> exits() {
        return exits;
    }

    /** The unused sockets, by room and socket, unmodifiable. */
    public List<Cap> caps() {
        return caps;
    }

    /** The keys of locked doors and the rooms they lie in, unmodifiable. */
    public List<Key> keys() {
        return keys;
    }

    /** The room's save key, {@code "s<sectorX>_<sectorZ>r<index>"} (F3-040). */
    public String roomKey(int index) {
        if (index < 0 || index >= rooms.size()) {
            throw new IndexOutOfBoundsException("room " + index + " of " + rooms.size());
        }
        return "s" + sectorX + "_" + sectorZ + "r" + index;
    }

    /** A 64-bit FNV-1a hash of everything in the layout, for golden tests and device comparisons. */
    public long hash() {
        return hash;
    }

    private long computeHash() {
        Fnv h = new Fnv();
        h.add(worldSeed).add(sectorX).add(sectorZ).add(version).add(attempt).add(grid).add(rooms.size()).add(safeRoom);
        for (Room r : rooms) {
            h.add(r.module().asset()).add(r.cellX()).add(r.cellZ()).add(r.turns()).add(r.role()).add(r.depth());
        }
        h.add(connections.size());
        for (Connection c : connections) {
            h.add(c.roomA()).add(c.socketA()).add(c.roomB()).add(c.socketB()).add(c.lock());
        }
        h.add(exits.size());
        for (Exit e : exits) {
            h.add(e.room()).add(e.socket()).add(e.side()).add(e.edgeCell()).add(e.neighbourX()).add(e.neighbourZ());
        }
        h.add(caps.size());
        for (Cap c : caps) {
            h.add(c.room()).add(c.socket());
        }
        h.add(keys.size());
        for (Key k : keys) {
            h.add(k.room()).add(k.tag());
        }
        return h.value;
    }

    @Override
    public String toString() {
        return "SectorLayout[" + sectorX + ", " + sectorZ + ", seed " + worldSeed + ", " + rooms.size() + " rooms, hash "
                + Long.toHexString(hash) + "]";
    }

    /** FNV-1a over bytes of numbers and characters; independent of the JVM's string hashing. */
    private static final class Fnv {
        long value = 0xcbf29ce484222325L;

        Fnv add(long v) {
            for (int i = 0; i < 8; i++) {
                value = (value ^ ((v >>> (i * 8)) & 0xff)) * 0x100000001b3L;
            }
            return this;
        }

        Fnv add(String s) {
            if (s == null) {
                return add(-1L);
            }
            add(s.length());
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                value = (value ^ (c & 0xff)) * 0x100000001b3L;
                value = (value ^ (c >>> 8)) * 0x100000001b3L;
            }
            return this;
        }
    }
}
