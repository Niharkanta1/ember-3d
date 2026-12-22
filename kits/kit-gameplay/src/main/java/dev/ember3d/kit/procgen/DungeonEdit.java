package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Changes a dungeon by hand (F3-112): makes another {@link DungeonLayout} of one that stays as it is.
 *
 * <pre>{@code
 * DungeonEdit edit = new DungeonEdit(rules);
 * int hall = edit.addRoom(0, 4, 4, 8, 6, "start");
 * int crypt = edit.addRoom(0, 20, 6, 6, 6, "boss");
 * edit.join(hall, crypt);
 * DungeonLayout layout = edit.done();
 * }</pre>
 *
 * <p>Corridors belong to what they join: when a room moves or goes, those of its storey are dug again, and doors that
 * still lead somewhere stay. A change that cannot be made throws an {@link IllegalArgumentException} that says why, and
 * leaves the dungeon unchanged. {@link DungeonCheck} says what is wrong with the result. For tools, not each frame.
 */
@PublicApi
public final class DungeonEdit {

    private final DungeonPlan plan;
    private final long seed;
    private final int attempt;

    /** Begins with rock. */
    public DungeonEdit(DungeonRules rules) {
        plan = new DungeonPlan(rules);
        seed = 0L;
        attempt = 0;
    }

    /** Begins with a layout. */
    public DungeonEdit(DungeonLayout from) {
        this(from.rules(), from);
    }

    /**
     * Begins with a layout, under rules that were changed since.
     *
     * @throws IllegalArgumentException if the rules have another size or fewer storeys than the layout needs
     */
    public DungeonEdit(DungeonRules rules, DungeonLayout from) {
        if (rules.width() != from.width() || rules.depth() != from.depth() || rules.storeys() != from.storeys()) {
            throw new IllegalArgumentException("The layout has another size than the rules");
        }
        plan = new DungeonPlan(rules);
        for (DungeonLayout.Room room : from.rooms()) {
            plan.copy(from, room.index());
        }
        for (int storey = 0; storey < from.storeys(); storey++) {
            for (int z = 0; z < plan.depth; z++) {
                for (int x = 0; x < plan.width; x++) {
                    plan.cells[plan.index(x, z, storey)] = from.at(x, z, storey);
                }
            }
        }
        plan.stairs.addAll(from.stairs());
        plan.corridors.addAll(from.corridors());
        plan.doors.addAll(from.doors());
        plan.keys.addAll(from.keys());
        plan.start = from.start();
        seed = from.seed();
        attempt = from.attempt();
    }

    /** The dungeon as it is now. */
    public DungeonLayout done() {
        findStart();
        for (DungeonPlan.Placed room : plan.rooms) {
            room.distance = -1;
        }
        DungeonLayout layout = plan.layout(seed, attempt);
        if (plan.start < 0) {
            return layout;
        }
        DungeonWays ways = new DungeonWays(layout);
        DungeonPlan.walk(ways, layout.room(plan.start));
        for (int i = 0; i < plan.rooms.size(); i++) {
            plan.rooms.get(i).distance = ways.steps(layout.room(i));
        }
        return plan.layout(seed, attempt);
    }

    private void findStart() {
        plan.start = -1;
        for (DungeonRules.Role role : plan.rules.roles()) {
            if (role.place() == DungeonRules.Place.START) {
                plan.start = plan.having(role.role());
            }
        }
    }

    // ---- Rooms ----

    /**
     * Adds a room and returns its index.
     *
     * @throws IllegalArgumentException if it is smaller than 3 x 3 cells or meets another room, stairs or the edge
     */
    public int addRoom(int storey, int x, int z, int width, int depth, String role) {
        if (width < DungeonRules.MIN_ROOM || depth < DungeonRules.MIN_ROOM) {
            throw new IllegalArgumentException("A room has at least " + DungeonRules.MIN_ROOM + " x "
                    + DungeonRules.MIN_ROOM + " cells");
        }
        return add(new DungeonPlan.Placed(storey, x, z, width, depth, null, 0, known(role)));
    }

    /** Adds a room made by hand with its lowest cell at (x, z), and returns its index. */
    public int addModule(int storey, int x, int z, int turns, RoomModule module) {
        boolean across = (turns & 1) == 0;
        return add(new DungeonPlan.Placed(storey, x, z, across ? module.width() : module.depth(),
                across ? module.depth() : module.width(), module, turns & 3, known(module.role())));
    }

    private int add(DungeonPlan.Placed room) {
        int index = plan.rooms.size();
        for (int z = room.z; z < room.z + room.depth; z++) {
            for (int x = room.x; x < room.x + room.width; x++) {
                free(x, z, room.storey, -1);
            }
        }
        plan.take(room.x, room.z, room.width, room.depth, room.storey, DungeonLayout.cellOf(index));
        DungeonRules.Role role = plan.rules.role(room.role);
        room.lock = role == null ? null : role.lock();
        plan.rooms.add(room);
        digAgain(room.storey);
        return index;
    }

    private void free(int x, int z, int storey, int own) {
        if (storey < 0 || storey >= plan.rules.storeys()) {
            throw new IllegalArgumentException("There is no storey " + storey);
        }
        if (!plan.inside(x, z)) {
            throw new IllegalArgumentException("That is outside of the dungeon");
        }
        int cell = plan.cells[plan.index(x, z, storey)];
        if (cell != DungeonLayout.NOTHING && cell != DungeonLayout.CORRIDOR
                && (own < 0 || cell != DungeonLayout.cellOf(own))) {
            throw new IllegalArgumentException(cell < 0 ? "There are stairs at " + x + ", " + z
                    : "Room " + (cell - DungeonLayout.cellOf(0)) + " is at " + x + ", " + z);
        }
    }

    private String known(String role) {
        if (!role.equals(plan.rules.fill()) && plan.rules.role(role) == null) {
            throw new IllegalArgumentException("The rules have no role \"" + role + "\"");
        }
        return role;
    }

    /** Moves a room with what is in it. */
    public void moveRoom(int room, int byX, int byZ) {
        DungeonPlan.Placed r = plan.rooms.get(room);
        List<int[]> its = cells(room);
        for (int[] c : its) {
            free(c[0] + byX, c[1] + byZ, r.storey, room);
        }
        its.forEach(c -> plan.cells[plan.index(c[0], c[1], r.storey)] = DungeonLayout.NOTHING);
        its.forEach(c -> plan.cells[plan.index(c[0] + byX, c[1] + byZ, r.storey)] = DungeonLayout.cellOf(room));
        r.x += byX;
        r.z += byZ;
        r.middleX += byX;
        r.middleZ += byZ;
        plan.doors.replaceAll(d -> d.room() != room ? d : new DungeonLayout.Door(d.index(), room, d.storey(),
                d.x() + byX, d.z() + byZ, d.side(), d.lock()));
        plan.keys.replaceAll(k -> k.room() != room ? k : new DungeonLayout.Key(room, k.x() + byX, k.z() + byZ,
                k.tag()));
        plan.contents.replaceAll(c -> c.room() != room ? c : new DungeonLayout.Content(room, c.x() + byX,
                c.z() + byZ, c.turns(), c.prefab(), c.loot(), c.seed()));
        digAgain(r.storey);
    }

    private List<int[]> cells(int room) {
        DungeonPlan.Placed r = plan.rooms.get(room);
        List<int[]> out = new ArrayList<>();
        for (int z = r.z; z < r.z + r.depth; z++) {
            for (int x = r.x; x < r.x + r.width; x++) {
                if (plan.in(room, x, z)) {
                    out.add(new int[] {x, z});
                }
            }
        }
        return out;
    }

    /**
     * Adds a cell to a room, or takes one from it. {@link #dig} then once, after the last cell.
     *
     * @throws IllegalArgumentException for a room made by hand, a cell that is not beside the room, and one without
     * which the room would be in two parts or too small
     */
    public void setCell(int room, int x, int z, boolean of) {
        DungeonPlan.Placed r = plan.rooms.get(room);
        if (r.module != null) {
            throw new IllegalArgumentException("A room made by hand keeps its shape");
        }
        if (plan.in(room, x, z) == of) {
            return;
        }
        int before = DungeonLayout.NOTHING;
        if (of) {
            free(x, z, r.storey, room);
            before = plan.cells[plan.index(x, z, r.storey)];
            if (!plan.in(room, x - 1, z) && !plan.in(room, x + 1, z) && !plan.in(room, x, z - 1)
                    && !plan.in(room, x, z + 1)) {
                throw new IllegalArgumentException("That cell is not beside the room");
            }
        }
        plan.cells[plan.index(x, z, r.storey)] = of ? DungeonLayout.cellOf(room) : DungeonLayout.NOTHING;
        if (of) {
            int right = Math.max(r.x + r.width, x + 1);
            int far = Math.max(r.z + r.depth, z + 1);
            r.x = Math.min(r.x, x);
            r.z = Math.min(r.z, z);
            r.width = right - r.x;
            r.depth = far - r.z;
        }
        List<int[]> its = cells(room);
        if (its.size() < DungeonRules.MIN_ROOM * DungeonRules.MIN_ROOM || !whole(room, its)) {
            plan.cells[plan.index(x, z, r.storey)] = of ? before : DungeonLayout.cellOf(room);
            box(r, cells(room));
            throw new IllegalArgumentException(its.size() < DungeonRules.MIN_ROOM * DungeonRules.MIN_ROOM
                    ? "A room has at least " + DungeonRules.MIN_ROOM * DungeonRules.MIN_ROOM + " cells"
                    : "The room would be in two parts");
        }
        box(r, its);
        plan.contents.removeIf(c -> c.room() == room && !plan.in(room, c.x(), c.z()));
        plan.keys.replaceAll(k -> k.room() != room || plan.in(room, k.x(), k.z()) ? k
                : new DungeonLayout.Key(room, r.middleX, r.middleZ, k.tag()));
    }

    private static void box(DungeonPlan.Placed r, List<int[]> its) {
        int x0 = Integer.MAX_VALUE;
        int z0 = Integer.MAX_VALUE;
        int x1 = 0;
        int z1 = 0;
        for (int[] c : its) {
            x0 = Math.min(x0, c[0]);
            z0 = Math.min(z0, c[1]);
            x1 = Math.max(x1, c[0]);
            z1 = Math.max(z1, c[1]);
        }
        r.x = x0;
        r.z = z0;
        r.width = x1 - x0 + 1;
        r.depth = z1 - z0 + 1;
        int best = Integer.MAX_VALUE;
        for (int[] c : its) {
            int away = Math.abs(c[0] - (x0 + r.width / 2)) + Math.abs(c[1] - (z0 + r.depth / 2));
            if (away < best) {
                best = away;
                r.middleX = c[0];
                r.middleZ = c[1];
            }
        }
    }

    private boolean whole(int room, List<int[]> its) {
        List<int[]> seen = new ArrayList<>();
        boolean[] known = new boolean[plan.width * plan.depth];
        seen.add(its.get(0));
        known[plan.index(its.get(0)[0], its.get(0)[1], 0)] = true;
        for (int i = 0; i < seen.size(); i++) {
            for (int side = 0; side < 4; side++) {
                int x = seen.get(i)[0] + RoomGrid.stepX(side);
                int z = seen.get(i)[1] + RoomGrid.stepZ(side);
                if (plan.in(room, x, z) && !known[plan.index(x, z, 0)]) {
                    known[plan.index(x, z, 0)] = true;
                    seen.add(new int[] {x, z});
                }
            }
        }
        return seen.size() == its.size();
    }

    /** Takes a room away with its doors, corridors and contents; the rooms after it count one less. */
    public void removeRoom(int room) {
        int storey = plan.rooms.get(room).storey;
        plan.rooms.remove(room);
        int its = DungeonLayout.cellOf(room);
        for (int i = 0; i < plan.cells.length; i++) {
            plan.cells[i] = plan.cells[i] == its ? DungeonLayout.NOTHING
                    : plan.cells[i] > its ? plan.cells[i] - 1 : plan.cells[i];
        }
        plan.doors.removeIf(d -> d.room() == room);
        plan.keys.removeIf(k -> k.room() == room);
        plan.contents.removeIf(c -> c.room() == room);
        plan.corridors.removeIf(c -> c.from() == room || c.to() == room);
        plan.doors.replaceAll(d -> d.room() < room ? d : new DungeonLayout.Door(d.index(), d.room() - 1, d.storey(),
                d.x(), d.z(), d.side(), d.lock()));
        plan.keys.replaceAll(k -> k.room() < room ? k : new DungeonLayout.Key(k.room() - 1, k.x(), k.z(), k.tag()));
        plan.contents.replaceAll(c -> c.room() < room ? c : new DungeonLayout.Content(c.room() - 1, c.x(), c.z(),
                c.turns(), c.prefab(), c.loot(), c.seed()));
        plan.corridors.replaceAll(c -> new DungeonLayout.Corridor(c.storey(), c.from() > room ? c.from() - 1 : c.from(),
                c.to() > room ? c.to() - 1 : c.to(), c.length()));
        digAgain(storey);
    }

    /** Gives a room another role, with that role's lock. A role that starts is taken from the room that had it. */
    public void setRole(int room, String role) {
        DungeonRules.Role its = plan.rules.role(known(role));
        if (its != null && its.place() == DungeonRules.Place.START) {
            for (DungeonPlan.Placed other : plan.rooms) {
                if (role.equals(other.role)) {
                    other.role = plan.rules.fill();
                }
            }
        }
        plan.rooms.get(room).role = role;
        setLock(room, its == null ? null : its.lock());
    }

    /** @param name null for none */
    public void setName(int room, String name) {
        plan.rooms.get(room).name = name == null || name.isBlank() ? null : name;
    }

    /** Locks all doors of a room. @param tag of the key that opens them, or null */
    public void setLock(int room, String tag) {
        plan.rooms.get(room).lock = tag == null || tag.isBlank() ? null : tag;
        plan.doors.replaceAll(d -> d.room() != room ? d : new DungeonLayout.Door(d.index(), room, d.storey(), d.x(),
                d.z(), d.side(), plan.rooms.get(room).lock));
    }

    // ---- Ways ----

    /**
     * Digs a corridor between two rooms or stairs.
     *
     * @param from a room's index, or -1 - the index of stairs
     * @throws IllegalArgumentException if they are not on one storey, or there is no way
     */
    public void join(int from, int to) {
        if (from == to) {
            throw new IllegalArgumentException("A corridor joins two rooms");
        }
        for (int storey = 0; storey < plan.rules.storeys(); storey++) {
            if (isOn(from, storey) && isOn(to, storey)) {
                if (!plan.dig(digger(), storey, from, to)) {
                    throw new IllegalArgumentException("There is no way for a corridor of " + plan.rules.corridor()
                            + " cells between them");
                }
                return;
            }
        }
        throw new IllegalArgumentException("They are not on the same storey: stairs join storeys");
    }

    private boolean isOn(int node, int storey) {
        int its = node >= 0 ? plan.rooms.get(node).storey : plan.stairs.get(-1 - node).storey();
        return its == storey || node < 0 && its + 1 == storey;
    }

    private DungeonDigger digger() {
        return new DungeonDigger(plan.cells, plan.width, plan.depth, plan.rules.corridor());
    }

    /** Takes a corridor away, by its place in {@link DungeonLayout#corridors}; others that use its cells keep them. */
    public void removeCorridor(int index) {
        DungeonLayout.Corridor gone = plan.corridors.remove(index);
        int storey = gone.storey();
        plan.doors.removeIf(d -> d.storey() == storey && (d.room() == gone.from() || d.room() == gone.to()));
        digAgain(storey);
    }

    /** Digs the corridors of a storey again, for {@link #setCell}. */
    public void dig(int storey) {
        digAgain(storey);
    }

    private void digAgain(int storey) {
        for (int z = 0; z < plan.depth; z++) {
            for (int x = 0; x < plan.width; x++) {
                int at = plan.index(x, z, storey);
                plan.cells[at] = plan.cells[at] == DungeonLayout.CORRIDOR ? DungeonLayout.NOTHING : plan.cells[at];
            }
        }
        plan.doors.removeIf(d -> d.storey() == storey && !fits(d));
        List<DungeonLayout.Corridor> its = new ArrayList<>(plan.corridors);
        plan.corridors.clear();
        for (DungeonLayout.Corridor c : its) {
            if (c.storey() != storey) {
                plan.corridors.add(c);
            } else if (!plan.dig(digger(), storey, c.from(), c.to())) {
                plan.corridors.add(new DungeonLayout.Corridor(storey, c.from(), c.to(), 0));   // for when there is room
            }
        }
        plan.doors.removeIf(d -> {
            int x = d.x() + RoomGrid.stepX(d.side());
            int z = d.z() + RoomGrid.stepZ(d.side());
            return d.storey() == storey && (!plan.inside(x, z)
                    || plan.cells[plan.index(x, z, storey)] <= DungeonLayout.NOTHING);
        });
        number();
    }

    private void number() {
        for (int i = 0; i < plan.doors.size(); i++) {
            DungeonLayout.Door d = plan.doors.get(i);
            plan.doors.set(i, new DungeonLayout.Door(i, d.room(), d.storey(), d.x(), d.z(), d.side(), d.lock()));
        }
    }

    private boolean fits(DungeonLayout.Door d) {
        DungeonPlan.Placed room = plan.rooms.get(d.room());
        if (room.module == null) {
            return plan.isWall(d.room(), d.x(), d.z(), d.side());
        }
        DungeonLayout.Room its = room.room(d.room());
        for (int i = 0; i < room.module.socketCount(); i++) {
            RoomSocket s = room.module.socket(i);
            if (its.moduleX() + RoomGrid.turnX(s.cellX(), s.cellZ(), room.turns) == d.x()
                    && its.moduleZ() + RoomGrid.turnZ(s.cellX(), s.cellZ(), room.turns) == d.z()
                    && RoomGrid.turnSide(s.side(), room.turns) == d.side()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Puts a door into the wall on that side of a cell, or takes it out.
     *
     * @throws IllegalArgumentException if no room has a wall there, in a corner, and where nothing is behind it
     */
    public void setDoor(int x, int z, int side, int storey, boolean there) {
        int beyondX = x + RoomGrid.stepX(side);
        int beyondZ = z + RoomGrid.stepZ(side);
        int before = plan.doors.size();
        plan.doors.removeIf(d -> d.storey() == storey && (d.x() == x && d.z() == z && d.side() == side
                || d.x() == beyondX && d.z() == beyondZ && d.side() == RoomGrid.opposite(side)));
        if (!there || plan.doors.size() < before) {
            number();
            if (!there) {
                return;
            }
        }
        int here = plan.inside(x, z) ? plan.cells[plan.index(x, z, storey)] : 0;
        int beyond = plan.inside(beyondX, beyondZ) ? plan.cells[plan.index(beyondX, beyondZ, storey)] : 0;
        boolean ofHere = here >= DungeonLayout.cellOf(0);
        if (!ofHere && beyond < DungeonLayout.cellOf(0)) {
            throw new IllegalArgumentException("A door belongs into the wall of a room");
        }
        if (here == beyond || here <= DungeonLayout.NOTHING || beyond <= DungeonLayout.NOTHING) {
            throw new IllegalArgumentException(here == beyond ? "There is no wall" : "Nothing is behind that wall");
        }
        int room = (ofHere ? here : beyond) - DungeonLayout.cellOf(0);
        DungeonLayout.Door door = new DungeonLayout.Door(plan.doors.size(), room, storey, ofHere ? x : beyondX,
                ofHere ? z : beyondZ, ofHere ? side : RoomGrid.opposite(side), plan.rooms.get(room).lock);
        if (!fits(door)) {
            throw new IllegalArgumentException(plan.rooms.get(room).module == null ? "A door does not fit into a corner"
                    : "A room made by hand has doors only at its sockets");
        }
        plan.doors.add(door);
    }

    /**
     * Adds stairs that begin in a cell and rise to the storey above, and returns their index.
     *
     * @param turns quarter turns; at 0 they rise towards -Z
     */
    public int addStairs(int storey, int x, int z, int turns) {
        if (storey + 1 >= plan.rules.storeys()) {
            throw new IllegalArgumentException("There is no storey above; the rules say how many there are");
        }
        DungeonLayout.Stairs s = new DungeonLayout.Stairs(plan.stairs.size(), storey, x, z, turns & 3,
                plan.rules.stairsLength());
        for (int i = 0; i < s.length(); i++) {
            free(s.cellX(i), s.cellZ(i), storey, -1);
            free(s.cellX(i), s.cellZ(i), storey + 1, -1);
        }
        for (int i = 0; i < s.length(); i++) {
            plan.cells[plan.index(s.cellX(i), s.cellZ(i), storey)] = DungeonLayout.cellOfStairs(s.index());
            plan.cells[plan.index(s.cellX(i), s.cellZ(i), storey + 1)] = DungeonLayout.cellOfStairs(s.index());
        }
        plan.stairs.add(s);
        digAgain(storey);
        digAgain(storey + 1);
        return s.index();
    }

    /** Takes stairs away with their corridors; those after them count one less. */
    public void removeStairs(int index) {
        int storey = plan.stairs.remove(index).storey();
        plan.stairs.replaceAll(s -> s.index() < index ? s : new DungeonLayout.Stairs(s.index() - 1, s.storey(), s.x(),
                s.z(), s.turns(), s.length()));
        int its = DungeonLayout.cellOfStairs(index);
        for (int i = 0; i < plan.cells.length; i++) {
            plan.cells[i] = plan.cells[i] == its ? DungeonLayout.NOTHING
                    : plan.cells[i] < its ? plan.cells[i] + 1 : plan.cells[i];
        }
        plan.corridors.removeIf(c -> c.from() == its || c.to() == its);
        plan.corridors.replaceAll(c -> new DungeonLayout.Corridor(c.storey(), c.from() < its ? c.from() + 1 : c.from(),
                c.to() < its ? c.to() + 1 : c.to(), c.length()));
        digAgain(storey);
        digAgain(storey + 1);
    }

    // ---- Keys and contents ----

    /** Puts a key into the middle of a room. @param tag null takes the room's keys away */
    public void setKey(int room, String tag) {
        plan.keys.removeIf(k -> tag == null ? k.room() == room : k.tag().equals(tag));
        if (tag != null) {
            DungeonPlan.Placed r = plan.rooms.get(room);
            plan.keys.add(new DungeonLayout.Key(room, r.middleX, r.middleZ, tag));
        }
    }

    /**
     * Puts a key for every lock where it is reached without it.
     *
     * @throws IllegalArgumentException if there is no such room; the keys are gone then
     */
    public void throwKeys(long seed) {
        findStart();
        String wrong = plan.keys(new RandomXS128(SectorGenerator.mix(seed)));
        if (wrong != null) {
            throw new IllegalArgumentException(Character.toUpperCase(wrong.charAt(0)) + wrong.substring(1));
        }
    }

    /** Fills a room again by its role's table; -1 for all rooms. */
    public void throwContents(int room, long seed) {
        Objects.checkIndex(room + 1, plan.rooms.size() + 1);
        plan.contents.removeIf(c -> room < 0 || c.room() == room);
        for (int i = 0; i < plan.rooms.size(); i++) {
            if (room < 0 || i == room) {
                plan.fill(i, new RandomXS128(SectorGenerator.mix(SectorGenerator.mix(seed) ^ i)));
            }
        }
    }
}
