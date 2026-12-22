package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;

/** A dungeon that is being made, by the generator or by hand (F3-111, F3-112). */
class DungeonPlan {

    private static final int NEW_DOOR = 12;

    /** A room that is placed. */
    static final class Placed {
        final int storey;
        int x;
        int z;
        int width;
        int depth;
        final RoomModule module;
        final int turns;
        String role;
        String name;
        String lock;
        int distance;
        int middleX;
        int middleZ;

        Placed(int storey, int x, int z, int width, int depth, RoomModule module, int turns, String role) {
            this.storey = storey;
            this.x = x;
            this.z = z;
            this.width = width;
            this.depth = depth;
            this.module = module;
            this.turns = turns;
            this.role = role;
            middleX = x + width / 2;
            middleZ = z + depth / 2;
        }

        DungeonLayout.Room room(int index) {
            return new DungeonLayout.Room(index, storey, x, z, width, depth, role, module, turns, distance, name, lock,
                    middleX, middleZ);
        }
    }

    final DungeonRules rules;
    final int width;
    final int depth;
    final int[] cells;
    final List<DungeonLayout.Stairs> stairs = new ArrayList<>();
    final List<Placed> rooms = new ArrayList<>();
    final List<DungeonLayout.Corridor> corridors = new ArrayList<>();
    final List<DungeonLayout.Door> doors = new ArrayList<>();
    final List<DungeonLayout.Key> keys = new ArrayList<>();
    final List<DungeonLayout.Content> contents = new ArrayList<>();
    int start = -1;

    DungeonPlan(DungeonRules rules) {
        this.rules = rules;
        width = rules.width();
        depth = rules.depth();
        cells = new int[width * depth * rules.storeys()];
    }

    final DungeonLayout layout(long seed, int attempt) {
        List<DungeonLayout.Room> list = new ArrayList<>();
        for (int i = 0; i < rooms.size(); i++) {
            list.add(rooms.get(i).room(i));
        }
        return new DungeonLayout(rules, seed, attempt, cells, start, list, corridors, doors, stairs, keys, contents);
    }

    final int index(int x, int z, int storey) {
        return (storey * depth + z) * width + x;
    }

    final boolean inside(int x, int z) {
        return x >= 0 && z >= 0 && x < width && z < depth;
    }

    /** Whether a cell of the room's storey is one of the room. */
    final boolean in(int room, int x, int z) {
        return inside(x, z) && cells[index(x, z, rooms.get(room).storey)] == DungeonLayout.cellOf(room);
    }

    final void take(int x, int z, int across, int along, int storey, int cell) {
        for (int j = z; j < z + along; j++) {
            for (int i = x; i < x + across; i++) {
                cells[index(i, j, storey)] = cell;
            }
        }
    }

    /** Adds a room of another layout, with its shape and contents. */
    final void copy(DungeonLayout from, int index) {
        DungeonLayout.Room r = from.room(index);
        Placed room = new Placed(r.storey(), r.x(), r.z(), r.width(), r.depth(), r.module(), r.turns(), r.role());
        room.name = r.name();
        room.lock = r.lock();
        room.distance = r.distance();
        room.middleX = r.middleX();
        room.middleZ = r.middleZ();
        int its = rooms.size();
        rooms.add(room);
        for (int z = r.z(); z < r.z() + r.depth(); z++) {
            for (int x = r.x(); x < r.x() + r.width(); x++) {
                if (from.roomAt(x, z, r.storey()) == index) {
                    cells[index(x, z, r.storey())] = DungeonLayout.cellOf(its);
                }
            }
        }
        for (DungeonLayout.Content c : from.contents()) {
            if (c.room() == index) {
                contents.add(new DungeonLayout.Content(its, c.x(), c.z(), c.turns(), c.prefab(), c.loot(), c.seed()));
            }
        }
    }

    // ---- Ways ----

    /** Digs a corridor between two rooms or stairs (a room's index, or -1 - that of stairs). */
    final boolean dig(DungeonDigger digger, int storey, int a, int b) {
        List<DungeonDigger.Port> from = ports(a, storey);
        List<DungeonDigger.Port> to = ports(b, storey);
        if (!digger.dig(storey, from, to)) {
            return false;
        }
        corridors.add(new DungeonLayout.Corridor(storey, a, b, digger.length));
        door(a, from.get(digger.begin), storey);
        door(b, to.get(digger.end), storey);
        return true;
    }

    private void door(int node, DungeonDigger.Port port, int storey) {
        if (node < 0 || port.cost() == 0) {
            return;   // stairs have none, and one that is there stays
        }
        doors.add(new DungeonLayout.Door(doors.size(), node, storey, port.x(), port.z(), port.side(),
                rooms.get(node).lock));
    }

    private List<DungeonDigger.Port> ports(int node, int storey) {
        List<DungeonDigger.Port> out = new ArrayList<>();
        if (node < 0) {
            DungeonLayout.Stairs s = stairs.get(-1 - node);
            int step = s.storey() == storey ? 0 : s.length() - 1;
            out.add(new DungeonDigger.Port(s.cellX(step), s.cellZ(step),
                    s.storey() == storey ? RoomGrid.opposite(s.side()) : s.side(), 0));
            return out;
        }
        Placed room = rooms.get(node);
        if (room.module != null) {
            DungeonLayout.Room placed = room.room(node);
            for (int i = 0; i < room.module.socketCount(); i++) {
                RoomSocket socket = room.module.socket(i);
                out.add(port(node, placed.moduleX() + RoomGrid.turnX(socket.cellX(), socket.cellZ(), room.turns),
                        placed.moduleZ() + RoomGrid.turnZ(socket.cellX(), socket.cellZ(), room.turns),
                        RoomGrid.turnSide(socket.side(), room.turns)));
            }
            return out;
        }
        for (int side = 0; side < 4; side++) {
            for (int z = room.z; z < room.z + room.depth; z++) {
                for (int x = room.x; x < room.x + room.width; x++) {
                    DungeonDigger.Port port = isWall(node, x, z, side) ? port(node, x, z, side) : null;
                    if (port != null) {
                        out.add(port);
                    }
                }
            }
        }
        return out;
    }

    /** Whether a door fits on that side of the cell: a wall that goes on to both sides, so no corner. */
    final boolean isWall(int room, int x, int z, int side) {
        int alongX = Math.abs(RoomGrid.stepZ(side));
        int alongZ = Math.abs(RoomGrid.stepX(side));
        for (int i = -1; i <= 1; i++) {
            int cx = x + alongX * i;
            int cz = z + alongZ * i;
            if (!in(room, cx, cz) || in(room, cx + RoomGrid.stepX(side), cz + RoomGrid.stepZ(side))) {
                return false;
            }
        }
        return true;
    }

    /** Null beside a door that is there. */
    private DungeonDigger.Port port(int node, int x, int z, int side) {
        for (DungeonLayout.Door d : doors) {
            if (d.room() == node && d.side() == side) {
                int away = Math.abs(d.x() - x) + Math.abs(d.z() - z);
                if (away == 0) {
                    return new DungeonDigger.Port(x, z, side, 0);
                }
                if (away == 1 && rooms.get(node).module == null) {
                    return null;
                }
            }
        }
        return new DungeonDigger.Port(x, z, side, NEW_DOOR);
    }

    // ---- Locks and contents ----

    final int having(String role) {
        for (int i = 0; i < rooms.size(); i++) {
            if (role.equals(rooms.get(i).role)) {
                return i;
            }
        }
        return -1;
    }

    final List<Integer> all() {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < rooms.size(); i++) {
            out.add(i);
        }
        return out;
    }

    /**
     * Locks the rooms whose role says so, and puts the keys where they can be reached. @return what is in the way, or
     * null
     */
    final String lock(RandomXS128 random) {
        for (Placed room : rooms) {
            DungeonRules.Role role = rules.role(room.role);
            room.lock = role == null ? null : role.lock();
        }
        return keys(random);
    }

    /** Puts a key for each lock where it is reached without it. @return what is in the way, or null */
    final String keys(RandomXS128 random) {
        keys.clear();
        for (int i = 0; i < doors.size(); i++) {
            DungeonLayout.Door d = doors.get(i);
            doors.set(i, new DungeonLayout.Door(i, d.room(), d.storey(), d.x(), d.z(), d.side(),
                    rooms.get(d.room()).lock));
        }
        List<String> tags = new ArrayList<>();
        for (DungeonRules.Role role : rules.roles()) {   // in the order of the rules, then those set by hand
            for (Placed room : rooms) {
                if (role.lock() != null && role.lock().equals(room.lock) && !tags.contains(room.lock)) {
                    tags.add(room.lock);
                }
            }
        }
        for (Placed room : rooms) {
            if (room.lock != null && !tags.contains(room.lock)) {
                tags.add(room.lock);
            }
        }
        if (tags.isEmpty()) {
            return null;
        }
        if (start < 0) {
            return "no room is the start";
        }
        DungeonLayout layout = layout(0L, 0);
        DungeonWays ways = new DungeonWays(layout);
        for (int n = 0; n < tags.size(); n++) {
            List<String> open = tags.subList(0, n);   // each key is reached with those before it
            DungeonLayout.Room first = layout.room(start);
            ways.walk(first.middleX(), first.middleZ(), first.storey(), open::contains);
            List<Integer> fit = all();
            fit.removeIf(i -> i == start || rooms.get(i).module != null || ways.steps(layout.room(i)) < 0
                    || holdsKey(i));
            List<Integer> plain = new ArrayList<>(fit);
            plain.removeIf(i -> !rooms.get(i).role.equals(rules.fill()));
            fit = plain.isEmpty() ? fit : plain;
            if (fit.isEmpty()) {
                return "no room is reached without " + tags.get(n) + " that could hold it";
            }
            fit.sort((a, b) -> rooms.get(b).distance != rooms.get(a).distance
                    ? rooms.get(b).distance - rooms.get(a).distance : a - b);
            int room = fit.get(random.nextInt((fit.size() + 1) / 2));   // of the farther half
            DungeonLayout.Room at = layout.room(room);
            keys.add(new DungeonLayout.Key(room, at.middleX(), at.middleZ(), tags.get(n)));
        }
        return null;
    }

    private boolean holdsKey(int room) {
        for (DungeonLayout.Key key : keys) {
            if (key.room() == room) {
                return true;
            }
        }
        return false;
    }

    /** Puts into a room what its role's table says. */
    final void fill(int index, RandomXS128 random) {
        DungeonLayout.Room room = rooms.get(index).room(index);
        List<DungeonRules.Content> table = rules.contents(room.role());
        if (table.isEmpty() || room.module() != null) {   // one made by hand has its own
            return;
        }
        boolean[] taken = new boolean[room.width() * room.depth()];
        int area = 0;
        for (int i = 0; i < taken.length; i++) {
            taken[i] = !in(index, room.x() + i % room.width(), room.z() + i / room.width());
            area += taken[i] ? 0 : 1;
        }
        for (DungeonLayout.Door d : doors) {
            if (d.room() == index) {   // the doorway and one step in
                for (int step = 0; step < 2; step++) {
                    take(taken, room, d.x() - RoomGrid.stepX(d.side()) * step,
                            d.z() - RoomGrid.stepZ(d.side()) * step);
                }
            }
        }
        if (index == start || holdsKey(index)) {
            take(taken, room, room.middleX(), room.middleZ());
        }
        for (DungeonRules.Content each : table) {
            int count = pick(random, each.count())
                    + (each.every() > 0 ? area / each.every() : 0);
            for (int n = 0; n < count; n++) {
                boolean there = random.nextInt(1000) < each.chance();
                long own = random.nextLong();
                String prefab = each.prefabs().isEmpty() ? null
                        : each.prefabs().get(random.nextInt(each.prefabs().size()));
                int cell = there ? spot(index, taken, room, each.at(), random) : -1;
                if (cell < 0) {
                    continue;
                }
                taken[cell] = true;
                int x = cell % room.width();
                int z = cell / room.width();
                int turns = each.at() == DungeonRules.Spot.WALL ? facing(index, room.x() + x, room.z() + z)
                        : random.nextInt(4);
                contents.add(new DungeonLayout.Content(index, room.x() + x, room.z() + z, turns, prefab,
                        each.loot(), own));
            }
        }
    }

    private void take(boolean[] taken, DungeonLayout.Room room, int x, int z) {
        if (x >= room.x() && z >= room.z() && x < room.x() + room.width() && z < room.z() + room.depth()) {
            taken[(z - room.z()) * room.width() + x - room.x()] = true;
        }
    }

    /** Away from the wall it stands at. */
    private int facing(int room, int x, int z) {
        return !in(room, x, z - 1) ? RoomGrid.PLUS_Z : !in(room, x - 1, z) ? RoomGrid.PLUS_X
                : !in(room, x, z + 1) ? RoomGrid.MINUS_Z : RoomGrid.MINUS_X;
    }

    /** A free cell, or -1. */
    private int spot(int index, boolean[] taken, DungeonLayout.Room room, DungeonRules.Spot at, RandomXS128 random) {
        List<Integer> free = new ArrayList<>();
        int nearest = Integer.MAX_VALUE;
        for (int i = 0; i < taken.length; i++) {
            int x = i % room.width();
            int z = i / room.width();
            boolean wall = !in(index, room.x() + x - 1, room.z() + z) || !in(index, room.x() + x + 1, room.z() + z)
                    || !in(index, room.x() + x, room.z() + z - 1) || !in(index, room.x() + x, room.z() + z + 1);
            if (taken[i] || at == DungeonRules.Spot.WALL && !wall) {
                continue;
            }
            if (at == DungeonRules.Spot.MIDDLE) {
                int away = Math.abs(x - room.width() / 2) + Math.abs(z - room.depth() / 2);
                if (away > nearest) {
                    continue;
                }
                if (away < nearest) {
                    free.clear();
                    nearest = away;
                }
            }
            free.add(i);
        }
        return free.isEmpty() ? -1 : free.get(random.nextInt(free.size()));
    }

    static void walk(DungeonWays ways, DungeonLayout.Room from) {
        ways.walk(from.middleX(), from.middleZ(), from.storey(), lock -> true);
    }

    static int pick(RandomXS128 random, DungeonRules.Range range) {
        return range.min() + random.nextInt(range.max() - range.min() + 1);
    }
}
