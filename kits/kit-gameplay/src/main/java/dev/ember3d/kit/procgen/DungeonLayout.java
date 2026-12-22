package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import java.util.ArrayList;
import java.util.List;

/**
 * A dungeon as data (F3-111): which cell belongs to what, and the rooms, corridors, doors, stairs, keys and contents.
 * It has no entities; {@link DungeonBuilder} makes those. Rooms, doors and all others keep their numbers for a seed and
 * a {@link DungeonGenerator#VERSION}, so a save can name them. Immutable.
 *
 * <p>Cells are (x, z) from 0 on, storey 0 is the lowest. Sides are those of {@link RoomGrid}: 0 = +Z, 1 = +X, 2 = -Z,
 * 3 = -X.
 */
@PublicApi
public final class DungeonLayout {

    /** What {@link #at} says of a cell of rock. */
    public static final int NOTHING = 0;
    /** What {@link #at} says of a cell of a corridor. */
    public static final int CORRIDOR = 1;
    private static final int ROOMS = 2;

    /** What is between two cells. */
    public enum Edge {
        /** Nothing: the same room, the same corridor, or rock on both sides. */
        OPEN,
        WALL,
        /** A wall with a doorway. */
        DOOR
    }

    /**
     * A room.
     *
     * @param x        the lowest cell of its box, along X
     * @param z        the lowest cell of its box, along Z
     * @param width    cells of its box along X
     * @param depth    cells of its box along Z
     * @param module   the room made by hand that stands here, or null
     * @param turns    quarter turns of the module about +Y
     * @param distance steps from the middle of the start to its own; -1 if it is not reached
     * @param name     given by hand, or null
     * @param lock     the tag of the key that opens its doors, or null
     * @param middleX  the cell of the room that is nearest to the middle of its box
     * @param middleZ  see {@code middleX}
     */
    public record Room(int index, int storey, int x, int z, int width, int depth, String role, RoomModule module,
            int turns, int distance, String name, String lock, int middleX, int middleZ) {

        /** A room that fills its box, without a name or lock. */
        Room(int index, int storey, int x, int z, int width, int depth, String role, RoomModule module, int turns,
                int distance) {
            this(index, storey, x, z, width, depth, role, module, turns, distance, null, null, x + width / 2,
                    z + depth / 2);
        }

        /** The cell where the module's own cell (0, 0) is, for {@link RoomGrid}. */
        public int moduleX() {
            return x + ((turns & 3) == 2 || (turns & 3) == 3 ? width - 1 : 0);
        }

        /** The cell where the module's own cell (0, 0) is, for {@link RoomGrid}. */
        public int moduleZ() {
            return z + ((turns & 3) == 1 || (turns & 3) == 2 ? depth - 1 : 0);
        }
    }

    /**
     * A way dug from one place to another; an end is a room's index, or -1 - the index of stairs.
     *
     * @param length steps along it, also through corridors that were there before
     */
    public record Corridor(int storey, int from, int to, int length) {
    }

    /** A doorway on a side of the room's cell (x, z); {@code lock} is the tag of its key, or null. */
    public record Door(int index, int room, int storey, int x, int z, int side, String lock) {
    }

    /**
     * Stairs from {@code storey} to the next. Their foot is the cell (x, z), and they rise towards {@link #side} over
     * {@code length} cells, which both storeys leave free.
     *
     * @param turns quarter turns; at 0 they rise towards -Z, as pieces of tile sets do
     */
    public record Stairs(int index, int storey, int x, int z, int turns, int length) {

        /** The side they rise to. */
        public int side() {
            return RoomGrid.turnSide(RoomGrid.MINUS_Z, turns);
        }

        /** The cell {@code step} steps up from the foot; -1 is where one gets on, {@code length} where one gets off. */
        public int cellX(int step) {
            return x + RoomGrid.stepX(side()) * step;
        }

        /** See {@link #cellX}. */
        public int cellZ(int step) {
            return z + RoomGrid.stepZ(side()) * step;
        }
    }

    /** A key with that tag lies in that cell of that room. */
    public record Key(int room, int x, int z, String tag) {
    }

    /**
     * Something in a room.
     *
     * @param prefab what it is, or null if {@code loot} says it
     * @param loot   the table to roll, or null
     * @param turns  quarter turns; at 0 it faces +Z
     * @param seed   its own, for the roll and whatever else differs
     */
    public record Content(int room, int x, int z, int turns, String prefab, String loot, long seed) {
    }

    private final DungeonRules rules;
    private final long seed;
    private final int attempt;
    private final int width;
    private final int depth;
    private final int storeys;
    private final int[] cells;
    private final int start;
    private final List<Room> rooms;
    private final List<Corridor> corridors;
    private final List<Door> doors;
    private final List<Stairs> stairs;
    private final List<Key> keys;
    private final List<Content> contents;
    /** For each cell, a door's index + 1 on its +Z side, and on its +X side. */
    private final int[] doorEdges;
    private final long hash;

    DungeonLayout(DungeonRules rules, long seed, int attempt, int[] cells, int start, List<Room> rooms,
            List<Corridor> corridors, List<Door> doors, List<Stairs> stairs, List<Key> keys, List<Content> contents) {
        this.rules = rules;
        this.seed = seed;
        this.attempt = attempt;
        this.width = rules.width();
        this.depth = rules.depth();
        this.storeys = rules.storeys();
        this.cells = cells.clone();
        this.start = start;
        this.rooms = List.copyOf(rooms);
        this.corridors = List.copyOf(corridors);
        this.doors = List.copyOf(doors);
        this.stairs = List.copyOf(stairs);
        this.keys = List.copyOf(keys);
        this.contents = List.copyOf(contents);
        doorEdges = new int[cells.length * 2];
        for (Door d : this.doors) {
            int edge = edgeIndex(d.x, d.z, d.side, d.storey);
            if (edge >= 0) {
                doorEdges[edge] = d.index + 1;
            }
        }
        hash = computeHash();
    }

    /** The number a room's cells have in {@link #at}. */
    static int cellOf(int room) {
        return ROOMS + room;
    }

    /** The number the cells of stairs have, on both their storeys. */
    static int cellOfStairs(int stairs) {
        return -1 - stairs;
    }

    /** The place of an edge in a table of two for each cell; -1 for the low edges of the dungeon. */
    private int edgeIndex(int x, int z, int side, int storey) {
        if (side >= 2) {   // the high side of the neighbour
            x += RoomGrid.stepX(side);
            z += RoomGrid.stepZ(side);
        }
        return inside(x, z, storey) ? 2 * ((storey * depth + z) * width + x) + (side & 1) : -1;
    }

    private boolean inside(int x, int z, int storey) {
        return x >= 0 && z >= 0 && storey >= 0 && x < width && z < depth && storey < storeys;
    }

    // ---- Cells ----

    /**
     * What a cell belongs to: {@link #NOTHING}, {@link #CORRIDOR}, 2 + a room's index, or -1 - the index of stairs.
     * Cells outside the dungeon are nothing.
     */
    public int at(int x, int z, int storey) {
        return inside(x, z, storey) ? cells[(storey * depth + z) * width + x] : NOTHING;
    }

    /** The room a cell belongs to, or -1. */
    public int roomAt(int x, int z, int storey) {
        return Math.max(-1, at(x, z, storey) - ROOMS);
    }

    /** What is on that side of a cell. */
    public Edge edge(int x, int z, int side, int storey) {
        int here = at(x, z, storey);
        int there = at(x + RoomGrid.stepX(side), z + RoomGrid.stepZ(side), storey);
        if (doorAt(x, z, side, storey) >= 0) {
            return Edge.DOOR;
        }
        return here == there || opens(here, x, z, side, storey)
                || opens(there, x + RoomGrid.stepX(side), z + RoomGrid.stepZ(side), RoomGrid.opposite(side), storey)
                ? Edge.OPEN : Edge.WALL;
    }

    /** Whether stairs are entered through that side of one of their cells: at the foot below, at the top above. */
    private boolean opens(int cell, int x, int z, int side, int storey) {
        if (cell >= 0) {
            return false;
        }
        Stairs s = stairs.get(-1 - cell);
        return storey == s.storey ? x == s.x && z == s.z && side == RoomGrid.opposite(s.side())
                : x == s.cellX(s.length - 1) && z == s.cellZ(s.length - 1) && side == s.side();
    }

    /** The index of the door on that side of a cell, from either of its sides, or -1. */
    public int doorAt(int x, int z, int side, int storey) {
        int edge = edgeIndex(x, z, side, storey);
        return edge < 0 ? -1 : doorEdges[edge] - 1;
    }

    /** One storey as text, for logs and tests: # wall, letters by role, + door, * locked door, = stairs. */
    public String plan(int storey) {
        StringBuilder out = new StringBuilder();
        for (int row = -1; row < depth * 2; row++) {
            for (int column = -1; column < width * 2; column++) {
                out.append(sign(column, row, storey));
            }
            out.append('\n');
        }
        return out.toString();
    }

    private char sign(int column, int row, int storey) {
        int x = Math.floorDiv(column, 2);
        int z = Math.floorDiv(row, 2);
        boolean onX = (column & 1) != 0;
        boolean onZ = (row & 1) != 0;
        if (onX && onZ) {
            boolean wall = edge(x, z, 0, storey) == Edge.WALL || edge(x, z, 1, storey) == Edge.WALL
                    || edge(x + 1, z, 0, storey) == Edge.WALL || edge(x, z + 1, 1, storey) == Edge.WALL;
            return wall ? '#' : ' ';
        }
        if (onX || onZ) {
            int side = onX ? 1 : 0;
            Edge edge = edge(x, z, side, storey);
            return edge == Edge.OPEN ? ' ' : edge == Edge.WALL ? '#'
                    : doors.get(doorAt(x, z, side, storey)).lock == null ? '+' : '*';
        }
        int cell = at(x, z, storey);
        return cell == NOTHING ? ' ' : cell == CORRIDOR ? '.' : cell < 0 ? '='
                : rooms.get(cell - ROOMS).role.charAt(0);
    }

    // ---- What there is ----

    /** The rules it was made by. */
    public DungeonRules rules() {
        return rules;
    }

    public long seed() {
        return seed;
    }

    /** Which attempt succeeded, 0 for the first. */
    public int attempt() {
        return attempt;
    }

    public int width() {
        return width;
    }

    public int depth() {
        return depth;
    }

    public int storeys() {
        return storeys;
    }

    /** The room the player begins in, or -1. */
    public int start() {
        return start;
    }

    /** By their index, unmodifiable, as all lists here. */
    public List<Room> rooms() {
        return rooms;
    }

    public Room room(int index) {
        return rooms.get(index);
    }

    /** The first room with that role, or -1. */
    public int room(String role) {
        for (Room each : rooms) {
            if (each.role.equals(role)) {
                return each.index;
            }
        }
        return -1;
    }

    /** The corridors in the order they were dug. */
    public List<Corridor> corridors() {
        return corridors;
    }

    /** By their index. */
    public List<Door> doors() {
        return doors;
    }

    /** The doors of one room. */
    public List<Door> doorsOf(int room) {
        List<Door> out = new ArrayList<>();
        for (Door each : doors) {
            if (each.room == room) {
                out.add(each);
            }
        }
        return out;
    }

    /** By their index. */
    public List<Stairs> stairs() {
        return stairs;
    }

    public List<Key> keys() {
        return keys;
    }

    /** What stands in the rooms, room by room. */
    public List<Content> contents() {
        return contents;
    }

    /**
     * What a save calls a room, {@code "d<seed>r<index>"}: write it with {@link DungeonGenerator#VERSION}, and forget
     * what it says when the version has changed (F3-040).
     */
    public String roomKey(int room) {
        return "d" + seed + "r" + rooms.get(room).index;
    }

    /**
     * A number of everything in the layout except its rules and the names of rooms, the same on every device for the
     * same dungeon.
     */
    public long hash() {
        return hash;
    }

    private long computeHash() {
        Fnv h = new Fnv();
        h.add(seed).add(attempt).add(width).add(depth).add(storeys).add(start);
        for (int cell : cells) {
            h.add(cell);
        }
        h.add(rooms.size());
        for (Room r : rooms) {
            h.add(r.storey).add(r.x).add(r.z).add(r.width).add(r.depth).add(r.role)
                    .add(r.module == null ? null : r.module.asset()).add(r.turns).add(r.distance);
        }
        h.add(corridors.size());
        for (Corridor c : corridors) {
            h.add(c.storey).add(c.from).add(c.to).add(c.length);
        }
        h.add(doors.size());
        for (Door d : doors) {
            h.add(d.room).add(d.storey).add(d.x).add(d.z).add(d.side).add(d.lock);
        }
        h.add(stairs.size());
        for (Stairs s : stairs) {
            h.add(s.storey).add(s.x).add(s.z).add(s.turns).add(s.length);
        }
        h.add(keys.size());
        for (Key k : keys) {
            h.add(k.room).add(k.x).add(k.z).add(k.tag);
        }
        h.add(contents.size());
        for (Content c : contents) {
            h.add(c.room).add(c.x).add(c.z).add(c.turns).add(c.prefab).add(c.loot).add(c.seed);
        }
        return h.value;
    }

    @Override
    public String toString() {
        return "DungeonLayout[" + rules.source() + ", seed " + seed + ", " + rooms.size() + " rooms, hash "
                + Long.toHexString(hash) + "]";
    }
}
