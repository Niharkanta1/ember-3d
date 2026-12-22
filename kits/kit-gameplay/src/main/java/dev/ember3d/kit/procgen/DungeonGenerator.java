package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.RandomXS128;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomModules;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;

/**
 * Makes a dungeon from a seed and rules (F3-111): the same on every device, for the editor and for games.
 *
 * <pre>{@code
 * DungeonRules rules = DungeonRules.parse(assets.get("dungeon.crypt", JsonValue.class), "dungeon.crypt");
 * DungeonLayout layout = new DungeonGenerator(rules, new RoomModules(assets, 2f)).generate(seed);
 * }</pre>
 *
 * <p>It places stairs and rooms, joins the rooms of each storey by the shortest tree and some more ways, digs the
 * corridors, gives out the roles by how far rooms are from the start, puts keys where they are reached without them,
 * and fills the rooms. Each of these has random numbers of its own, so that other contents leave the rooms as they
 * are. All of it is whole numbers. {@link DungeonCheck} looks at each result; a bad one is thrown away.
 *
 * <p>Raise {@link #VERSION} whenever a change alters any layout; the golden tests fail until then. {@link #generate}
 * takes some milliseconds: call it while loading, not each frame. Without state, so any thread may call it.
 */
@PublicApi
public final class DungeonGenerator {

    /** The generator's version, for saves. */
    public static final int VERSION = 1;
    /** Attempts before {@link #generate} gives up. */
    public static final int MAX_ATTEMPTS = 16;

    private static final int TRIES = 60;
    private static final int NEW_DOOR = 12;
    private static final int NEAREST = 4;

    /** The steps with random numbers of their own. */
    private enum Step {
        STAIRS, ROOMS, JOINS, ROLES, LOCKS, CONTENTS
    }

    private final DungeonRules rules;
    private final List<RoomModule> modules;

    /** A room to be placed. */
    private record Wish(DungeonRules.Role role, RoomModule module, int width, int depth) {
        boolean must() {
            return role != null;
        }
    }

    /** A room that is placed. */
    private static final class Placed {
        final int storey;
        final int x;
        final int z;
        final int width;
        final int depth;
        final RoomModule module;
        final int turns;
        String role;
        int distance;

        Placed(int storey, int x, int z, int width, int depth, RoomModule module, int turns, String role) {
            this.storey = storey;
            this.x = x;
            this.z = z;
            this.width = width;
            this.depth = depth;
            this.module = module;
            this.turns = turns;
            this.role = role;
        }

        DungeonLayout.Room room(int index) {
            return new DungeonLayout.Room(index, storey, x, z, width, depth, role, module, turns, distance);
        }
    }

    /**
     * A generator that reads the rules' rooms made by hand.
     *
     * @param roomModules reads them, with the tile set's cell as its cell size; may be null if the rules name none
     * @throws ProcgenException if one cannot be read, or its role is not in the rules
     */
    public DungeonGenerator(DungeonRules rules, RoomModules roomModules) {
        this(rules, read(rules, roomModules));
    }

    /**
     * A generator with rooms made in code, for tests and tools.
     *
     * @throws ProcgenException if one that the rules name is missing, or its role is not in the rules
     */
    public DungeonGenerator(DungeonRules rules, List<RoomModule> roomModules) {
        this.rules = rules;
        List<String> problems = new ArrayList<>();
        List<RoomModule> found = new ArrayList<>();
        for (String id : rules.modules()) {
            RoomModule module = null;
            for (RoomModule each : roomModules) {
                module = each.asset().equals(id) ? each : module;
            }
            if (module == null) {
                problems.add("module \"" + id + "\" is in the rules but not given");
                continue;
            }
            if (!module.role().equals(rules.fill()) && rules.role(module.role()) == null) {
                problems.add("module \"" + id + "\" has the role \"" + module.role()
                        + "\", which the rules do not have");
            }
            if (module.socketCount() == 0) {
                problems.add("module \"" + id + "\" has no door socket");
            }
            found.add(module);
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Cannot use the rooms of '" + rules.source() + "'", problems);
        }
        modules = List.copyOf(found);
    }

    private static List<RoomModule> read(DungeonRules rules, RoomModules roomModules) {
        List<RoomModule> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (String id : rules.modules()) {
            try {
                out.add(roomModules.get(id));
            } catch (RuntimeException e) {
                problems.add("module \"" + id + "\": " + e.getMessage());
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Cannot read the rooms of '" + rules.source() + "'", problems);
        }
        return out;
    }

    /** The rules this generator uses. */
    public DungeonRules rules() {
        return rules;
    }

    /**
     * Makes the dungeon of that seed.
     *
     * @throws ProcgenException if none of {@link #MAX_ATTEMPTS} attempts met the rules; it says what was in the way
     */
    public DungeonLayout generate(long seed) {
        List<String> failures = new ArrayList<>();
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Attempt a = new Attempt(seed, attempt);
            DungeonLayout layout = a.run();
            if (layout != null) {
                return layout;
            }
            if (!failures.contains(a.failure)) {
                failures.add(a.failure);
            }
        }
        throw new ProcgenException("No dungeon of '" + rules.source() + "' with seed " + seed + " meets its rules, in "
                + MAX_ATTEMPTS + " attempts", failures);
    }

    /** One attempt. */
    private final class Attempt {

        private final long seed;
        private final int attempt;
        private final long mixed;
        private final int width = rules.width();
        private final int depth = rules.depth();
        private final int[] cells = new int[width * depth * rules.storeys()];
        private final List<DungeonLayout.Stairs> stairs = new ArrayList<>();
        private final List<Placed> rooms = new ArrayList<>();
        private final List<DungeonLayout.Corridor> corridors = new ArrayList<>();
        private final List<DungeonLayout.Door> doors = new ArrayList<>();
        private final List<DungeonLayout.Key> keys = new ArrayList<>();
        private final List<DungeonLayout.Content> contents = new ArrayList<>();
        private int start = -1;
        private String failure;

        Attempt(long seed, int attempt) {
            this.seed = seed;
            this.attempt = attempt;
            mixed = SectorGenerator.mix(SectorGenerator.mix(SectorGenerator.mix(seed) ^ VERSION) + attempt);
        }

        private RandomXS128 random(Step step, int part) {
            return new RandomXS128(SectorGenerator.mix(mixed ^ ((long) (step.ordinal() + 1) << 40) ^ part));
        }

        DungeonLayout run() {
            if (!placeStairs() || !placeRooms() || !join() || !giveRoles() || !lock()) {
                return null;
            }
            fill();
            DungeonLayout layout = layout();
            List<DungeonCheck.Problem> problems = DungeonCheck.check(layout);
            if (!problems.isEmpty()) {
                failure = problems.get(0).text();
                return null;
            }
            return layout;
        }

        private boolean fail(String text) {
            failure = text;
            return false;
        }

        private DungeonLayout layout() {
            List<DungeonLayout.Room> list = new ArrayList<>();
            for (int i = 0; i < rooms.size(); i++) {
                list.add(rooms.get(i).room(i));
            }
            return new DungeonLayout(rules, seed, attempt, cells, start, list, corridors, doors, stairs, keys,
                    contents);
        }

        private int index(int x, int z, int storey) {
            return (storey * depth + z) * width + x;
        }

        /** Whether the box and the border round it are free. */
        private boolean free(int x, int z, int across, int along, int storey) {
            int border = rules.border();
            if (x < border || z < border || x + across + border > width || z + along + border > depth) {
                return false;
            }
            for (int j = z - border; j < z + along + border; j++) {
                for (int i = x - border; i < x + across + border; i++) {
                    if (cells[index(i, j, storey)] != DungeonLayout.NOTHING) {
                        return false;
                    }
                }
            }
            return true;
        }

        private void take(int x, int z, int across, int along, int storey, int cell) {
            for (int j = z; j < z + along; j++) {
                for (int i = x; i < x + across; i++) {
                    cells[index(i, j, storey)] = cell;
                }
            }
        }

        // ---- Stairs and rooms ----

        private boolean placeStairs() {
            RandomXS128 random = random(Step.STAIRS, 0);
            int length = rules.stairsLength();
            for (int storey = 0; storey + 1 < rules.storeys(); storey++) {
                int count = pick(random, rules.stairs());
                for (int n = 0; n < count; n++) {
                    boolean placed = false;
                    for (int i = 0; i < TRIES * 4 && !placed; i++) {
                        int turns = random.nextInt(4);
                        boolean alongX = (turns & 1) == 1;
                        int across = alongX ? length : 1;
                        int along = alongX ? 1 : length;
                        int x = random.nextInt(width);
                        int z = random.nextInt(depth);
                        if (!free(x, z, across, along, storey) || !free(x, z, across, along, storey + 1)) {
                            continue;
                        }
                        int side = RoomGrid.turnSide(RoomGrid.MINUS_Z, turns);
                        int footX = side == RoomGrid.MINUS_X ? x + length - 1 : x;
                        int footZ = side == RoomGrid.MINUS_Z ? z + length - 1 : z;
                        int cell = DungeonLayout.cellOfStairs(stairs.size());
                        take(x, z, across, along, storey, cell);
                        take(x, z, across, along, storey + 1, cell);
                        stairs.add(new DungeonLayout.Stairs(stairs.size(), storey, footX, footZ, turns, length));
                        placed = true;
                    }
                    if (!placed && n < rules.stairs().min()) {
                        return fail("\"stairs\": only " + n + " of " + rules.stairs().min()
                                + " from storey " + storey + " found a place");
                    }
                }
            }
            return true;
        }

        private boolean placeRooms() {
            RandomXS128 random = random(Step.ROOMS, 0);
            List<Wish> wishes = wishes(random);
            int missed = 0;
            for (int i = 0; i < wishes.size(); i++) {
                Wish wish = wishes.get(i);
                int only = wish.role == null ? -1 : wish.role.storey();
                boolean placed = false;
                for (int k = 0; k < rules.storeys() && !placed; k++) {
                    int storey = only >= 0 ? only : (i + k) % rules.storeys();
                    placed = place(random, wish, storey);
                }
                if (!placed && !wish.must()) {   // a smaller one may fit
                    int least = rules.roomSize().min();
                    for (int k = 0; k < rules.storeys() && !placed; k++) {
                        placed = place(random, new Wish(null, null, least, least), (i + k) % rules.storeys());
                    }
                }
                if (!placed && wish.must()) {
                    return fail("\"rooms\": the room for \"" + wish.role.role() + "\", " + wish.width + " x "
                            + wish.depth + " cells, found no place");
                }
                missed += placed ? 0 : 1;
            }
            if (rooms.size() < rules.rooms().min()) {
                return fail("\"rooms\": only " + rooms.size() + " of at least " + rules.rooms().min()
                        + " found a place in " + width + " x " + depth + " cells, " + missed + " did not");
            }
            return true;
        }

        /** The rooms wanted: those that must be some way first, as they are the hardest to place. */
        private List<Wish> wishes(RandomXS128 random) {
            List<Wish> out = new ArrayList<>();
            int total = pick(random, rules.rooms());
            int others = total;
            for (DungeonRules.Role role : rules.roles()) {
                List<RoomModule> own = modules(role.role());
                int count = pick(random, role.count());
                if (role.size() == null && own.isEmpty() && role.storey() < 0) {
                    continue;   // finds one among the others
                }
                for (int i = 0; i < count; i++) {
                    out.add(own.isEmpty() ? sized(random, role, role.size() == null ? rules.roomSize() : role.size())
                            : new Wish(role, pick(random, own), 0, 0));
                    others--;
                }
            }
            List<RoomModule> made = modules(rules.fill());
            for (int i = 0; i < others; i++) {
                out.add(!made.isEmpty() && random.nextInt(1000) < rules.moduleShare()
                        ? new Wish(null, pick(random, made), 0, 0) : sized(random, null, rules.roomSize()));
            }
            return out;
        }

        private Wish sized(RandomXS128 random, DungeonRules.Role role, DungeonRules.Range size) {
            return new Wish(role, null, pick(random, size), pick(random, size));
        }

        private List<RoomModule> modules(String role) {
            List<RoomModule> out = new ArrayList<>();
            for (RoomModule each : modules) {
                if (each.role().equals(role)) {
                    out.add(each);
                }
            }
            return out;
        }

        private RoomModule pick(RandomXS128 random, List<RoomModule> list) {
            int all = 0;
            for (RoomModule each : list) {
                all += weight(each);
            }
            int at = random.nextInt(all);
            for (RoomModule each : list) {
                at -= weight(each);
                if (at < 0) {
                    return each;
                }
            }
            throw new IllegalStateException("weights");
        }

        private int weight(RoomModule module) {
            return Math.max(1, Math.round(module.weight() * 1000f));
        }

        private boolean place(RandomXS128 random, Wish wish, int storey) {
            for (int i = 0; i < TRIES; i++) {
                int turns = wish.module == null ? 0 : random.nextInt(4);
                int across = wish.module == null ? wish.width
                        : (turns & 1) == 0 ? wish.module.width() : wish.module.depth();
                int along = wish.module == null ? wish.depth
                        : (turns & 1) == 0 ? wish.module.depth() : wish.module.width();
                int spanX = width - 2 * rules.border() - across + 1;
                int spanZ = depth - 2 * rules.border() - along + 1;
                if (spanX <= 0 || spanZ <= 0) {
                    return false;
                }
                int x = rules.border() + random.nextInt(spanX);
                int z = rules.border() + random.nextInt(spanZ);
                if (free(x, z, across, along, storey)) {
                    take(x, z, across, along, storey, DungeonLayout.cellOf(rooms.size()));
                    // Only what was made for a role has it already; a module is of the role it says.
                    rooms.add(new Placed(storey, x, z, across, along, wish.module, turns,
                            wish.module != null ? wish.module.role() : null));
                    return true;
                }
            }
            return false;
        }

        // ---- Ways ----

        private boolean join() {
            RandomXS128 random = random(Step.JOINS, 0);
            DungeonDigger digger = new DungeonDigger(cells, width, depth, rules.corridor());
            for (int storey = 0; storey < rules.storeys(); storey++) {
                List<Integer> nodes = new ArrayList<>();
                for (int i = 0; i < rooms.size(); i++) {
                    if (rooms.get(i).storey == storey) {
                        nodes.add(i);
                    }
                }
                for (DungeonLayout.Stairs s : stairs) {
                    if (s.storey() == storey || s.storey() + 1 == storey) {
                        nodes.add(-1 - s.index());
                    }
                }
                for (int[] pair : pairs(nodes, storey, random)) {
                    if (!dig(digger, storey, nodes.get(pair[0]), nodes.get(pair[1]))) {
                        return fail("no corridor fits on storey " + storey);
                    }
                }
            }
            return true;
        }

        /** The shortest tree over the nodes, then some of the short ways that it left out. */
        private List<int[]> pairs(List<Integer> nodes, int storey, RandomXS128 random) {
            int n = nodes.size();
            List<int[]> out = new ArrayList<>();
            if (n < 2) {
                return out;
            }
            int[][] away = new int[n][n];
            for (int a = 0; a < n; a++) {
                for (int b = 0; b < n; b++) {
                    away[a][b] = Math.abs(twiceX(nodes.get(a), storey) - twiceX(nodes.get(b), storey))
                            + Math.abs(twiceZ(nodes.get(a), storey) - twiceZ(nodes.get(b), storey));
                }
            }
            boolean[][] joined = new boolean[n][n];
            boolean[] in = new boolean[n];
            in[0] = true;
            for (int k = 1; k < n; k++) {
                int bestA = -1;
                int bestB = -1;
                for (int a = 0; a < n; a++) {
                    for (int b = 0; in[a] && b < n; b++) {
                        if (!in[b] && (bestA < 0 || away[a][b] < away[bestA][bestB])) {
                            bestA = a;
                            bestB = b;
                        }
                    }
                }
                in[bestB] = true;
                joined[bestA][bestB] = true;
                joined[bestB][bestA] = true;
                out.add(new int[] {bestA, bestB});
            }
            List<int[]> more = new ArrayList<>();
            for (int a = 0; a < n; a++) {
                for (int b = a + 1; b < n; b++) {
                    if (!joined[a][b] && (nearer(away[a], away[a][b]) <= NEAREST
                            || nearer(away[b], away[a][b]) <= NEAREST)) {
                        more.add(new int[] {a, b});
                    }
                }
            }
            int loops = (rules.loops() * (n - 1) + 500) / 1000;
            for (int k = 0; k < loops && !more.isEmpty(); k++) {
                out.add(more.remove(random.nextInt(more.size())));
            }
            return out;
        }

        /** How many are nearer than that, itself included. */
        private int nearer(int[] away, int than) {
            int count = 0;
            for (int each : away) {
                count += each < than ? 1 : 0;
            }
            return count;
        }

        private int twiceX(int node, int storey) {
            if (node >= 0) {
                return rooms.get(node).x * 2 + rooms.get(node).width;
            }
            DungeonLayout.Stairs s = stairs.get(-1 - node);
            return s.cellX(s.storey() == storey ? 0 : s.length() - 1) * 2 + 1;
        }

        private int twiceZ(int node, int storey) {
            if (node >= 0) {
                return rooms.get(node).z * 2 + rooms.get(node).depth;
            }
            DungeonLayout.Stairs s = stairs.get(-1 - node);
            return s.cellZ(s.storey() == storey ? 0 : s.length() - 1) * 2 + 1;
        }

        private boolean dig(DungeonDigger digger, int storey, int a, int b) {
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
            doors.add(new DungeonLayout.Door(doors.size(), node, storey, port.x(), port.z(), port.side(), null));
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
            for (int side = 0; side < 4; side++) {   // no corner, and no two doors side by side
                boolean alongX = (side & 1) == 0;
                for (int i = 1; i < (alongX ? room.width : room.depth) - 1; i++) {
                    int x = alongX ? room.x + i : side == RoomGrid.PLUS_X ? room.x + room.width - 1 : room.x;
                    int z = !alongX ? room.z + i : side == RoomGrid.PLUS_Z ? room.z + room.depth - 1 : room.z;
                    DungeonDigger.Port port = port(node, x, z, side);
                    if (port != null) {
                        out.add(port);
                    }
                }
            }
            return out;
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

        // ---- Roles, locks and contents ----

        private boolean giveRoles() {
            RandomXS128 random = random(Step.ROLES, 0);
            DungeonLayout layout = layout();
            DungeonWays ways = new DungeonWays(layout);
            DungeonRules.Role first = null;
            DungeonRules.Role far = null;
            for (DungeonRules.Role role : rules.roles()) {
                first = role.place() == DungeonRules.Place.START ? role : first;
                far = far == null && role.place() == DungeonRules.Place.FAR ? role : far;
            }
            start = having(first.role());
            if (start < 0) {
                List<Integer> fit = fitting(first);
                if (fit.isEmpty()) {
                    return fail("no room fits the role \"" + first.role() + "\"");
                }
                int end = far == null ? -1 : having(far.role());
                if (end >= 0) {   // a room made by hand stands already: begin far from it
                    walk(ways, layout.room(end));
                    start = farthest(ways, layout, fit);
                } else {
                    start = fit.get(random.nextInt(fit.size()));
                }
                rooms.get(start).role = first.role();
            }
            walk(ways, layout.room(start));
            for (int i = 0; i < rooms.size(); i++) {
                rooms.get(i).distance = ways.steps(layout.room(i));
                if (rooms.get(i).distance < 0) {
                    return fail(DungeonCheck.name(layout.room(i)) + " cannot be reached");
                }
            }
            for (DungeonRules.Role role : rules.roles()) {
                if (role.place() == DungeonRules.Place.FAR && !give(role, random, ways, layout, null)) {
                    return false;
                }
            }
            int end = far == null ? -1 : having(far.role());
            boolean[] main = ways.through(layout.room(end >= 0 ? end : farthest(ways, layout, all())), layout.rooms());
            for (DungeonRules.Role role : rules.roles()) {
                if (role.place() != DungeonRules.Place.FAR && role != first
                        && !give(role, random, ways, layout, main)) {
                    return false;
                }
            }
            for (Placed room : rooms) {
                room.role = room.role == null ? rules.fill() : room.role;
            }
            return true;
        }

        private boolean give(DungeonRules.Role role, RandomXS128 random, DungeonWays ways, DungeonLayout layout,
                boolean[] main) {
            int have = 0;
            for (Placed room : rooms) {
                have += role.role().equals(room.role) ? 1 : 0;
            }
            int count = pick(random, role.count());
            for (; have < count; have++) {
                List<Integer> fit = fitting(role);
                if (role.place() == DungeonRules.Place.ASIDE) {
                    fit.removeIf(i -> main[i]);
                }
                if (fit.isEmpty()) {
                    if (have >= role.count().min()) {
                        return true;
                    }
                    return fail("role \"" + role.role() + "\": only " + have + " of " + role.count().min()
                            + " found a room" + (role.place() == DungeonRules.Place.ASIDE ? " off the main way" : ""));
                }
                int room = switch (role.place()) {
                    case FAR -> farthest(ways, layout, fit);
                    case NEAR -> nearest(ways, layout, fit);
                    default -> fit.get(random.nextInt(fit.size()));
                };
                rooms.get(room).role = role.role();
            }
            return true;
        }

        private void walk(DungeonWays ways, DungeonLayout.Room from) {
            ways.walk(from.middleX(), from.middleZ(), from.storey(), lock -> true);
        }

        private int having(String role) {
            for (int i = 0; i < rooms.size(); i++) {
                if (role.equals(rooms.get(i).role)) {
                    return i;
                }
            }
            return -1;
        }

        private List<Integer> all() {
            List<Integer> out = new ArrayList<>();
            for (int i = 0; i < rooms.size(); i++) {
                out.add(i);
            }
            return out;
        }

        /** The rooms without a role that may have this one. */
        private List<Integer> fitting(DungeonRules.Role role) {
            List<Integer> out = all();
            out.removeIf(i -> {
                Placed room = rooms.get(i);
                return room.role != null || room.module != null || role.storey() >= 0 && room.storey != role.storey()
                        || role.size() != null && !(role.size().has(room.width) && role.size().has(room.depth));
            });
            return out;
        }

        private int farthest(DungeonWays ways, DungeonLayout layout, List<Integer> of) {
            int best = of.get(0);
            for (int each : of) {
                best = ways.steps(layout.room(each)) > ways.steps(layout.room(best)) ? each : best;
            }
            return best;
        }

        private int nearest(DungeonWays ways, DungeonLayout layout, List<Integer> of) {
            int best = of.get(0);
            for (int each : of) {
                best = ways.steps(layout.room(each)) < ways.steps(layout.room(best)) ? each : best;
            }
            return best;
        }

        private boolean lock() {
            List<String> tags = new ArrayList<>();
            for (int i = 0; i < doors.size(); i++) {
                DungeonLayout.Door d = doors.get(i);
                DungeonRules.Role role = rules.role(rooms.get(d.room()).role);
                if (role != null && role.lock() != null) {
                    doors.set(i, new DungeonLayout.Door(i, d.room(), d.storey(), d.x(), d.z(), d.side(), role.lock()));
                }
            }
            for (DungeonRules.Role role : rules.roles()) {
                if (role.lock() != null && having(role.role()) >= 0 && !tags.contains(role.lock())) {
                    tags.add(role.lock());
                }
            }
            if (tags.isEmpty()) {
                return true;
            }
            RandomXS128 random = random(Step.LOCKS, 0);
            DungeonLayout layout = layout();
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
                    return fail("no room is reached without " + tags.get(n) + " that could hold it");
                }
                fit.sort((a, b) -> rooms.get(b).distance != rooms.get(a).distance
                        ? rooms.get(b).distance - rooms.get(a).distance : a - b);
                int room = fit.get(random.nextInt((fit.size() + 1) / 2));   // of the farther half
                DungeonLayout.Room at = layout.room(room);
                keys.add(new DungeonLayout.Key(room, at.middleX(), at.middleZ(), tags.get(n)));
            }
            return true;
        }

        private boolean holdsKey(int room) {
            for (DungeonLayout.Key key : keys) {
                if (key.room() == room) {
                    return true;
                }
            }
            return false;
        }

        private void fill() {
            for (int i = 0; i < rooms.size(); i++) {
                Placed room = rooms.get(i);
                List<DungeonRules.Content> table = rules.contents(room.role);
                if (!table.isEmpty() && room.module == null) {   // one made by hand has its own
                    fill(i, room.room(i), table, random(Step.CONTENTS, i));
                }
            }
        }

        private void fill(int index, DungeonLayout.Room room, List<DungeonRules.Content> table, RandomXS128 random) {
            boolean[] taken = new boolean[room.width() * room.depth()];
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
                        + (each.every() > 0 ? room.width() * room.depth() / each.every() : 0);
                for (int n = 0; n < count; n++) {
                    boolean there = random.nextInt(1000) < each.chance();
                    long own = random.nextLong();
                    String prefab = each.prefabs().isEmpty() ? null
                            : each.prefabs().get(random.nextInt(each.prefabs().size()));
                    int cell = there ? spot(taken, room, each.at(), random) : -1;
                    if (cell < 0) {
                        continue;
                    }
                    taken[cell] = true;
                    int x = cell % room.width();
                    int z = cell / room.width();
                    int turns = each.at() == DungeonRules.Spot.WALL ? facing(room, x, z) : random.nextInt(4);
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
        private int facing(DungeonLayout.Room room, int x, int z) {
            return z == 0 ? RoomGrid.PLUS_Z : x == 0 ? RoomGrid.PLUS_X : z == room.depth() - 1 ? RoomGrid.MINUS_Z
                    : RoomGrid.MINUS_X;
        }

        /** A free cell, or -1. */
        private int spot(boolean[] taken, DungeonLayout.Room room, DungeonRules.Spot at, RandomXS128 random) {
            List<Integer> free = new ArrayList<>();
            int nearest = Integer.MAX_VALUE;
            for (int i = 0; i < taken.length; i++) {
                int x = i % room.width();
                int z = i / room.width();
                boolean wall = x == 0 || z == 0 || x == room.width() - 1 || z == room.depth() - 1;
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

        private int pick(RandomXS128 random, DungeonRules.Range range) {
            return range.min() + random.nextInt(range.max() - range.min() + 1);
        }
    }
}
