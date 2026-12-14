package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomModules;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Generates sectors of a world from a seed (F3-038, ADR3-006). Each sector is a grid of cells with a safe room in its
 * middle, paths to one door on each of its four edges, more rooms up to a count drawn from the rules, then the special
 * rooms (a locked one gets a key elsewhere in the sector), joins and caps.
 *
 * <p>Deterministic by construction: integers only, lists in insertion order, and every random draw from one
 * {@link RandomXS128} seeded from the world seed, the sector and {@link #VERSION}. The door on an edge is chosen from
 * that edge's own seed, so neighbouring sectors agree whatever order they are generated in. Change {@link #VERSION}
 * whenever a change alters any layout (the golden tests fail until it is changed).
 *
 * <p>Keeps scratch arrays between calls: one generator per world, used on the game thread.
 */
@PublicApi
public final class SectorGenerator {

    /** The generator version, kept in saves; bump it whenever generation changes any layout. */
    public static final int VERSION = 1;
    /** Attempts per sector before {@link #generate} gives up. */
    public static final int MAX_ATTEMPTS = 16;

    private static final int OPEN = -1;
    private static final int CAPPED = -2;
    private static final int EXIT = -3;

    private final ProcgenRules rules;
    private final int grid;
    private final List<RoomModule> modules;
    private final int[] weights;
    private final int[] safe;
    private final int[] fill;
    private final int[][] special;

    // per attempt
    private RandomXS128 random;
    private final int[] occupied;
    private final boolean[] reserved;
    private final List<Placed> rooms = new ArrayList<>();
    private final List<int[]> connections = new ArrayList<>();   // {roomA, socketA, roomB, socketB, lockIndex}
    private final List<String> locks = new ArrayList<>();
    private final IntArray frontier = new IntArray();
    private final IntArray scratch = new IntArray();
    private final IntArray queue = new IntArray();
    private int[] depth = new int[0];
    private String failure;

    /** A room being placed; {@code links[s]} is OPEN, CAPPED, EXIT or the other end (room << 8 | socket). */
    private static final class Placed {
        final int module;
        final int x;
        final int z;
        final int turns;
        final String role;
        final int[] links;
        boolean locked;

        Placed(int module, int x, int z, int turns, String role, int sockets) {
            this.module = module;
            this.x = x;
            this.z = z;
            this.turns = turns;
            this.role = role;
            this.links = new int[sockets];
            Arrays.fill(links, OPEN);
        }
    }

    /**
     * A generator for these rules, with every listed module read from {@code roomModules}.
     *
     * @throws ProcgenException if the rules name a role no listed module has, or a listed module cannot be read
     */
    public SectorGenerator(ProcgenRules rules, RoomModules roomModules) {
        this(rules, read(rules, roomModules));
    }

    /**
     * A generator for these rules with modules made in code (tests, tools); every module the rules list must be here.
     *
     * @throws ProcgenException if a listed module is missing or a role has no module
     */
    public SectorGenerator(ProcgenRules rules, List<RoomModule> roomModules) {
        this.rules = rules;
        this.grid = rules.grid();
        List<String> problems = new ArrayList<>();
        List<RoomModule> ordered = new ArrayList<>();
        for (String id : rules.modules()) {
            RoomModule found = null;
            for (RoomModule m : roomModules) {
                if (m.asset().equals(id)) {
                    found = m;
                }
            }
            if (found == null) {
                problems.add("module \"" + id + "\" is listed in the rules but not given");
            } else {
                ordered.add(found);
            }
        }
        this.modules = List.copyOf(ordered);
        this.weights = new int[modules.size()];
        for (int i = 0; i < weights.length; i++) {
            weights[i] = Math.max(1, Math.round(modules.get(i).weight() * 1000f));
        }
        this.safe = role(rules.safeRole(), "the safe role", problems);
        this.fill = role(rules.fillRole(), "the fill role", problems);
        this.special = new int[rules.specials().size()][];
        for (int i = 0; i < special.length; i++) {
            ProcgenRules.Special s = rules.specials().get(i);
            special[i] = role(s.role(), "special " + i, problems);
            if (s.lock() != null) {
                for (int m : special[i]) {
                    if (modules.get(m).socketCount() != 1) {
                        problems.add("special " + i + " (\"" + s.role() + "\") is locked, so its module \""
                                + modules.get(m).asset() + "\" must have exactly one socket (has "
                                + modules.get(m).socketCount() + ")");
                    }
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Cannot generate with these rules", problems);
        }
        this.occupied = new int[grid * grid];
        this.reserved = new boolean[grid * grid];
    }

    private static List<RoomModule> read(ProcgenRules rules, RoomModules roomModules) {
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
            throw new ProcgenException("Cannot read the rules' room modules", problems);
        }
        return out;
    }

    private int[] role(String role, String what, List<String> problems) {
        IntArray found = new IntArray();
        for (int i = 0; i < modules.size(); i++) {
            if (modules.get(i).role().equals(role)) {
                found.add(i);
            }
        }
        if (found.size == 0) {
            problems.add(what + " \"" + role + "\" has no module among the rules' modules");
        }
        return found.toArray();
    }

    /** The rules this generator uses. */
    public ProcgenRules rules() {
        return rules;
    }

    /** One SplitMix64 finalising step. */
    static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** The seed of sector (sx, sz) for a world seed and generator version. */
    public static long sectorSeed(long worldSeed, int sx, int sz, int version) {
        long s = mix(worldSeed);
        s = mix(s ^ (sx & 0xffffffffL));
        s = mix(s ^ ((long) sz << 32));
        return mix(s ^ version);
    }

    /**
     * The cell index (1 to grid - 2, never a corner) along the edge on {@code side} of sector (sx, sz) where the door
     * between it and its neighbour is. Both sectors of an edge get the same value: it is computed from the edge, not
     * from either sector.
     */
    public static int edgeDoorCell(long worldSeed, int sx, int sz, int side, int grid) {
        if (grid < ProcgenRules.MIN_GRID) {
            throw new IllegalArgumentException("grid must be at least " + ProcgenRules.MIN_GRID + " (was " + grid + ")");
        }
        // An edge is named by its orientation and the sector on its +X or +Z side.
        long vertical = (side & 1) == 1 ? 1L : 0L;
        int ex = side == 1 ? sx + 1 : sx;
        int ez = side == 0 ? sz + 1 : sz;
        long s = mix(worldSeed ^ 0x45444745L);   // "EDGE"
        s = mix(s ^ vertical);
        s = mix(s ^ (ex & 0xffffffffL));
        s = mix(s ^ ((long) ez << 32));
        s = mix(s ^ VERSION);
        return 1 + (int) Long.remainderUnsigned(s, grid - 2);
    }

    /**
     * Generates sector (sx, sz) of the world with that seed.
     *
     * @throws ProcgenException if no attempt of {@link #MAX_ATTEMPTS} succeeds
     */
    public SectorLayout generate(long worldSeed, int sx, int sz) {
        long seed = sectorSeed(worldSeed, sx, sz, VERSION);
        List<String> failures = new ArrayList<>();
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            random = new RandomXS128(attempt == 0 ? seed : mix(seed + attempt));
            if (attempt(worldSeed, sx, sz)) {
                return build(worldSeed, sx, sz, attempt);
            }
            failures.add("attempt " + attempt + ": " + failure);
        }
        throw new ProcgenException("Sector " + sx + ", " + sz + " of world " + worldSeed + " could not be generated",
                failures);
    }

    // ---- one attempt ----

    private boolean attempt(long worldSeed, int sx, int sz) {
        Arrays.fill(occupied, -1);
        Arrays.fill(reserved, false);
        rooms.clear();
        connections.clear();
        locks.clear();
        frontier.clear();
        failure = null;
        int[] doorX = new int[4];
        int[] doorZ = new int[4];
        for (int side = 0; side < 4; side++) {
            int k = edgeDoorCell(worldSeed, sx, sz, side, grid);
            doorX[side] = side == 1 ? grid - 1 : side == 3 ? 0 : k;
            doorZ[side] = side == 0 ? grid - 1 : side == 2 ? 0 : k;
            reserved[doorZ[side] * grid + doorX[side]] = true;
        }
        if (!placeSafe()) {
            failure = "the safe room does not fit in the middle";
            return false;
        }
        for (int side = 0; side < 4; side++) {
            if (!path(side, doorX[side], doorZ[side])) {
                failure = "no path reached the edge door on side " + side + " (cell " + doorX[side] + ", "
                        + doorZ[side] + ")";
                return false;
            }
        }
        int target = rules.minRooms() + random.nextInt(rules.maxRooms() - rules.minRooms() + 1);
        fillTo(target - special.length);
        for (int i = 0; i < special.length; i++) {
            if (!placeSpecial(i)) {
                failure = "special " + i + " (\"" + rules.specials().get(i).role() + "\") found no place";
                return false;
            }
        }
        closeOpenSockets();
        computeDepths();
        return true;
    }

    private boolean placeSafe() {
        int[] order = weightedOrder(safe);
        int c = grid / 2;
        for (int m : order) {
            int r0 = random.nextInt(4);
            for (int dr = 0; dr < 4; dr++) {
                int r = (r0 + dr) & 3;
                if (fits(modules.get(m), c, c, r, -1)) {
                    place(m, c, c, r, rules.safeRole());
                    return true;
                }
            }
        }
        return false;
    }

    /** Grows rooms from the open socket nearest the door cell until a room has a socket there facing out. */
    private boolean path(int side, int dx, int dz) {
        String tag = rules.edgeTag();
        for (int guard = 0; guard < grid * grid * 4; guard++) {
            int existing = socketAtDoor(side, dx, dz, tag);
            if (existing >= 0) {
                exit(existing);
                return true;
            }
            scratch.clear();
            int best = Integer.MAX_VALUE;
            for (int r = 0; r < rooms.size(); r++) {
                Placed p = rooms.get(r);
                for (int s = 0; s < p.links.length; s++) {
                    if (p.links[s] != OPEN || p.locked) {
                        continue;
                    }
                    int tx = targetX(p, s);
                    int tz = targetZ(p, s);
                    if (!inside(tx, tz) || occupied[tz * grid + tx] >= 0) {
                        continue;
                    }
                    if (reserved[tz * grid + tx] && !(tx == dx && tz == dz)) {
                        continue;
                    }
                    int d = Math.abs(tx - dx) + Math.abs(tz - dz);
                    if (d < best) {
                        best = d;
                        scratch.clear();
                    }
                    if (d == best) {
                        scratch.add(r << 8 | s);
                    }
                }
            }
            if (scratch.size == 0) {
                return false;
            }
            int f = scratch.get(random.nextInt(scratch.size));
            Placed from = rooms.get(f >> 8);
            boolean atDoor = targetX(from, f & 0xff) == dx && targetZ(from, f & 0xff) == dz;
            boolean placed = atDoor ? placeAtDoor(f, side, dx, dz, tag) : placeToward(f, dx, dz);
            if (!placed) {
                from.links[f & 0xff] = CAPPED;
            }
        }
        return false;
    }

    /**
     * Places the fill module, turn and socket joined at f that leaves an open socket nearest the door cell (dx, dz);
     * ties go to the first in weighted random order. False if nothing fits.
     */
    private boolean placeToward(int f, int dx, int dz) {
        Placed from = rooms.get(f >> 8);
        int fsocket = f & 0xff;
        String tag = modules.get(from.module).socket(fsocket).tag();
        int tx = targetX(from, fsocket);
        int tz = targetZ(from, fsocket);
        int want = RoomGrid.opposite(sideOf(from, fsocket));
        int door = dz * grid + dx;
        int best = Integer.MAX_VALUE;
        int bestModule = -1;
        int bestX = 0;
        int bestZ = 0;
        int bestTurns = 0;
        int bestSocket = 0;
        for (int m : weightedOrder(fill)) {
            RoomModule module = modules.get(m);
            int r0 = random.nextInt(4);
            for (int dr = 0; dr < 4; dr++) {
                int r = (r0 + dr) & 3;
                for (int k = 0; k < module.socketCount(); k++) {
                    RoomSocket s = module.socket(k);
                    if (RoomGrid.turnSide(s.side(), r) != want || !s.tag().equals(tag)) {
                        continue;
                    }
                    int ax = tx - RoomGrid.turnX(s.cellX(), s.cellZ(), r);
                    int az = tz - RoomGrid.turnZ(s.cellX(), s.cellZ(), r);
                    if (!fits(module, ax, az, r, -1)) {
                        continue;
                    }
                    int d = nearestOpenSocket(module, ax, az, r, k, dx, dz, door);
                    if (d < best) {
                        best = d;
                        bestModule = m;
                        bestX = ax;
                        bestZ = az;
                        bestTurns = r;
                        bestSocket = k;
                    }
                }
            }
        }
        if (bestModule < 0 || best == Integer.MAX_VALUE) {
            return false;
        }
        int room = place(bestModule, bestX, bestZ, bestTurns, rules.fillRole());
        connect(f, room << 8 | bestSocket, null);
        return true;
    }

    /** The distance to (dx, dz) from the nearest usable cell a new room's other sockets lead to. */
    private int nearestOpenSocket(RoomModule module, int ax, int az, int r, int except, int dx, int dz, int door) {
        int best = Integer.MAX_VALUE;
        for (int k = 0; k < module.socketCount(); k++) {
            if (k == except) {
                continue;
            }
            RoomSocket s = module.socket(k);
            int side = RoomGrid.turnSide(s.side(), r);
            int x = ax + RoomGrid.turnX(s.cellX(), s.cellZ(), r) + RoomGrid.stepX(side);
            int z = az + RoomGrid.turnZ(s.cellX(), s.cellZ(), r) + RoomGrid.stepZ(side);
            if (!inside(x, z) || occupied[z * grid + x] >= 0 || (reserved[z * grid + x] && z * grid + x != door)
                    || covers(module, ax, az, r, x, z)) {
                continue;
            }
            best = Math.min(best, Math.abs(x - dx) + Math.abs(z - dz));
        }
        return best;
    }

    private static boolean covers(RoomModule module, int ax, int az, int r, int x, int z) {
        for (int i = 0; i < module.width(); i++) {
            for (int j = 0; j < module.depth(); j++) {
                if (ax + RoomGrid.turnX(i, j, r) == x && az + RoomGrid.turnZ(i, j, r) == z) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A room's open socket on the door cell facing out with the edge tag, or -1. */
    private int socketAtDoor(int side, int dx, int dz, String tag) {
        int r = occupied[dz * grid + dx];
        if (r < 0) {
            return -1;
        }
        Placed p = rooms.get(r);
        RoomModule m = modules.get(p.module);
        for (int s = 0; s < p.links.length; s++) {
            if (p.links[s] == OPEN && socketX(p, s) == dx && socketZ(p, s) == dz && sideOf(p, s) == side
                    && m.socket(s).tag().equals(tag)) {
                return r << 8 | s;
            }
        }
        return -1;
    }

    private void exit(int f) {
        rooms.get(f >> 8).links[f & 0xff] = EXIT;
    }

    /** Places a fill module joined at socket f that also has a socket on the door cell facing out with the tag. */
    private boolean placeAtDoor(int f, int side, int dx, int dz, String tag) {
        Placed from = rooms.get(f >> 8);
        RoomSocket fs = modules.get(from.module).socket(f & 0xff);
        int want = RoomGrid.opposite(sideOf(from, f & 0xff));
        for (int m : weightedOrder(fill)) {
            RoomModule module = modules.get(m);
            int r0 = random.nextInt(4);
            for (int dr = 0; dr < 4; dr++) {
                int r = (r0 + dr) & 3;
                for (int k = 0; k < module.socketCount(); k++) {
                    RoomSocket s = module.socket(k);
                    if (RoomGrid.turnSide(s.side(), r) != want || !s.tag().equals(fs.tag())) {
                        continue;
                    }
                    int ax = dx - RoomGrid.turnX(s.cellX(), s.cellZ(), r);
                    int az = dz - RoomGrid.turnZ(s.cellX(), s.cellZ(), r);
                    if (!fits(module, ax, az, r, dz * grid + dx) || !hasDoorSocket(module, ax, az, r, side, dx, dz,
                            tag, k)) {
                        continue;
                    }
                    int room = place(m, ax, az, r, rules.fillRole());
                    connect(f, room << 8 | k, null);
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasDoorSocket(RoomModule module, int ax, int az, int r, int side, int dx, int dz,
            String tag, int except) {
        for (int k = 0; k < module.socketCount(); k++) {
            RoomSocket s = module.socket(k);
            if (k != except && RoomGrid.turnSide(s.side(), r) == side && s.tag().equals(tag)
                    && ax + RoomGrid.turnX(s.cellX(), s.cellZ(), r) == dx
                    && az + RoomGrid.turnZ(s.cellX(), s.cellZ(), r) == dz) {
                return true;
            }
        }
        return false;
    }

    /** Adds rooms at random open sockets until the sector has {@code count} rooms or no socket can take one. */
    private void fillTo(int count) {
        frontier.clear();
        for (int r = 0; r < rooms.size(); r++) {
            Placed p = rooms.get(r);
            for (int s = 0; s < p.links.length; s++) {
                if (p.links[s] == OPEN) {
                    frontier.add(r << 8 | s);
                }
            }
        }
        while (rooms.size() < count && frontier.size > 0) {
            int f = frontier.removeIndex(random.nextInt(frontier.size));
            Placed from = rooms.get(f >> 8);
            if (from.links[f & 0xff] != OPEN) {
                continue;
            }
            if (joinOrCapNeighbour(f)) {
                continue;
            }
            int before = rooms.size();
            if (!tryPlace(f, fill, rules.fillRole(), null)) {
                from.links[f & 0xff] = CAPPED;
            } else {
                Placed added = rooms.get(before);
                for (int s = 0; s < added.links.length; s++) {
                    if (added.links[s] == OPEN) {
                        frontier.add(before << 8 | s);
                    }
                }
            }
        }
    }

    private boolean placeSpecial(int i) {
        ProcgenRules.Special rule = rules.specials().get(i);
        computeDepths();
        scratch.clear();
        for (int r = 0; r < rooms.size(); r++) {
            Placed p = rooms.get(r);
            if (p.locked) {
                continue;
            }
            if (rule.place() == ProcgenRules.Placement.LEAF && doors(p) != 1) {
                continue;
            }
            for (int s = 0; s < p.links.length; s++) {
                int tx = targetX(p, s);
                int tz = targetZ(p, s);
                if (p.links[s] == OPEN && inside(tx, tz) && occupied[tz * grid + tx] < 0 && !reserved[tz * grid + tx]) {
                    scratch.add(r << 8 | s);
                }
            }
        }
        shuffle(scratch);
        if (rule.place() == ProcgenRules.Placement.DEEPEST) {
            // a stable sort by depth, deepest first, over the shuffled order
            int[] items = scratch.toArray();
            Integer[] boxed = new Integer[items.length];
            for (int k = 0; k < items.length; k++) {
                boxed[k] = items[k];
            }
            Arrays.sort(boxed, (a, b) -> Integer.compare(depth[b >> 8], depth[a >> 8]));
            scratch.clear();
            for (Integer b : boxed) {
                scratch.add(b);
            }
        }
        for (int k = 0; k < scratch.size; k++) {
            int f = scratch.get(k);
            int before = rooms.size();
            if (tryPlace(f, special[i], rule.role(), rule.lock())) {
                if (rule.lock() != null) {
                    Placed room = rooms.get(before);
                    room.locked = true;
                    for (int s = 0; s < room.links.length; s++) {
                        if (room.links[s] == OPEN) {
                            room.links[s] = CAPPED;
                        }
                    }
                }
                return true;
            }
        }
        return false;
    }

    private static int doors(Placed p) {
        int n = 0;
        for (int link : p.links) {
            if (link >= 0) {
                n++;
            }
        }
        return n;
    }

    /** Joins, caps or leaves every open socket: joined when a neighbour's open socket faces it with the same tag. */
    private void closeOpenSockets() {
        for (int r = 0; r < rooms.size(); r++) {
            Placed p = rooms.get(r);
            for (int s = 0; s < p.links.length; s++) {
                if (p.links[s] == OPEN && !joinOrCapNeighbour(r << 8 | s)) {
                    p.links[s] = CAPPED;
                }
            }
        }
    }

    /**
     * For an open socket whose target cell is outside the sector, reserved or taken: joins it to a facing open socket
     * of the same tag (not into a locked room), or caps it, and returns true. Returns false when the cell is free.
     */
    private boolean joinOrCapNeighbour(int f) {
        Placed p = rooms.get(f >> 8);
        int s = f & 0xff;
        int tx = targetX(p, s);
        int tz = targetZ(p, s);
        if (!inside(tx, tz)) {
            p.links[s] = CAPPED;
            return true;
        }
        int other = occupied[tz * grid + tx];
        if (other < 0) {
            if (reserved[tz * grid + tx]) {
                p.links[s] = CAPPED;
                return true;
            }
            return false;
        }
        Placed o = rooms.get(other);
        String tag = modules.get(p.module).socket(s).tag();
        int want = RoomGrid.opposite(sideOf(p, s));
        if (!p.locked && !o.locked) {
            for (int k = 0; k < o.links.length; k++) {
                if (o.links[k] == OPEN && socketX(o, k) == tx && socketZ(o, k) == tz && sideOf(o, k) == want
                        && modules.get(o.module).socket(k).tag().equals(tag)) {
                    connect(f, other << 8 | k, null);
                    return true;
                }
            }
        }
        p.links[s] = CAPPED;
        return true;
    }

    /** Tries the modules of {@code pool} in weighted random order, each turned and joined at socket f. */
    private boolean tryPlace(int f, int[] pool, String role, String lock) {
        Placed from = rooms.get(f >> 8);
        int fsocket = f & 0xff;
        String tag = modules.get(from.module).socket(fsocket).tag();
        int tx = targetX(from, fsocket);
        int tz = targetZ(from, fsocket);
        int want = RoomGrid.opposite(sideOf(from, fsocket));
        for (int m : weightedOrder(pool)) {
            RoomModule module = modules.get(m);
            int r0 = random.nextInt(4);
            int k0 = random.nextInt(module.socketCount());
            for (int dr = 0; dr < 4; dr++) {
                int r = (r0 + dr) & 3;
                for (int dk = 0; dk < module.socketCount(); dk++) {
                    int k = (k0 + dk) % module.socketCount();
                    RoomSocket s = module.socket(k);
                    if (RoomGrid.turnSide(s.side(), r) != want || !s.tag().equals(tag)) {
                        continue;
                    }
                    int ax = tx - RoomGrid.turnX(s.cellX(), s.cellZ(), r);
                    int az = tz - RoomGrid.turnZ(s.cellX(), s.cellZ(), r);
                    if (fits(module, ax, az, r, -1)) {
                        int room = place(m, ax, az, r, role);
                        connect(f, room << 8 | k, lock);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** Whether the module fits there: inside the sector, on free cells, on no reserved cell but {@code allowed}. */
    private boolean fits(RoomModule module, int ax, int az, int r, int allowed) {
        for (int i = 0; i < module.width(); i++) {
            for (int j = 0; j < module.depth(); j++) {
                int x = ax + RoomGrid.turnX(i, j, r);
                int z = az + RoomGrid.turnZ(i, j, r);
                if (!inside(x, z)) {
                    return false;
                }
                int cell = z * grid + x;
                if (occupied[cell] >= 0 || (reserved[cell] && cell != allowed)) {
                    return false;
                }
            }
        }
        return true;
    }

    private int place(int m, int ax, int az, int r, String role) {
        RoomModule module = modules.get(m);
        int index = rooms.size();
        rooms.add(new Placed(m, ax, az, r, role, module.socketCount()));
        for (int i = 0; i < module.width(); i++) {
            for (int j = 0; j < module.depth(); j++) {
                occupied[(az + RoomGrid.turnZ(i, j, r)) * grid + ax + RoomGrid.turnX(i, j, r)] = index;
            }
        }
        return index;
    }

    private void connect(int a, int b, String lock) {
        rooms.get(a >> 8).links[a & 0xff] = b;
        rooms.get(b >> 8).links[b & 0xff] = a;
        connections.add(new int[] {a >> 8, a & 0xff, b >> 8, b & 0xff, lock == null ? -1 : indexOfLock(lock)});
    }

    private int indexOfLock(String lock) {
        int i = locks.indexOf(lock);
        if (i < 0) {
            locks.add(lock);
            i = locks.size() - 1;
        }
        return i;
    }

    /** Door counts from the safe room (room 0), breadth-first; -1 for rooms not reached. */
    private void computeDepths() {
        if (depth.length < rooms.size()) {
            depth = new int[Math.max(rooms.size(), depth.length * 2)];
        }
        Arrays.fill(depth, -1);
        queue.clear();
        depth[0] = 0;
        queue.add(0);
        for (int q = 0; q < queue.size; q++) {
            Placed p = rooms.get(queue.get(q));
            int d = depth[queue.get(q)];
            for (int link : p.links) {
                if (link >= 0 && depth[link >> 8] < 0) {
                    depth[link >> 8] = d + 1;
                    queue.add(link >> 8);
                }
            }
        }
    }

    // ---- results ----

    private SectorLayout build(long worldSeed, int sx, int sz, int attempt) {
        List<SectorLayout.Room> out = new ArrayList<>(rooms.size());
        for (int r = 0; r < rooms.size(); r++) {
            Placed p = rooms.get(r);
            if (depth[r] < 0) {
                throw new IllegalStateException("room " + r + " is not reachable from the safe room");
            }
            out.add(new SectorLayout.Room(r, modules.get(p.module), p.x, p.z, p.turns, p.role, depth[r]));
        }
        List<SectorLayout.Connection> joined = new ArrayList<>(connections.size());
        for (int[] c : connections) {
            joined.add(new SectorLayout.Connection(c[0], c[1], c[2], c[3], c[4] < 0 ? null : locks.get(c[4])));
        }
        List<SectorLayout.Exit> exits = new ArrayList<>(4);
        List<SectorLayout.Cap> caps = new ArrayList<>();
        SectorLayout.Exit[] bySide = new SectorLayout.Exit[4];
        for (int r = 0; r < rooms.size(); r++) {
            Placed p = rooms.get(r);
            for (int s = 0; s < p.links.length; s++) {
                if (p.links[s] == CAPPED) {
                    caps.add(new SectorLayout.Cap(r, s));
                } else if (p.links[s] == EXIT) {
                    int side = sideOf(p, s);
                    int edgeCell = (side & 1) == 1 ? socketZ(p, s) : socketX(p, s);
                    bySide[side] = new SectorLayout.Exit(r, s, side, edgeCell, sx + RoomGrid.stepX(side),
                            sz + RoomGrid.stepZ(side));
                } else if (p.links[s] == OPEN) {
                    throw new IllegalStateException("room " + r + " socket " + s + " was left open");
                }
            }
        }
        exits.addAll(Arrays.asList(bySide));
        List<SectorLayout.Key> keys = placeKeys();
        return new SectorLayout(worldSeed, sx, sz, VERSION, attempt, grid, out, 0, joined, exits, caps, keys);
    }

    /** One key per locked door, in a room reachable without it: among the deeper half, not the safe or a locked room. */
    private List<SectorLayout.Key> placeKeys() {
        List<SectorLayout.Key> keys = new ArrayList<>();
        for (int[] c : connections) {
            if (c[4] < 0) {
                continue;
            }
            scratch.clear();
            for (int r = 1; r < rooms.size(); r++) {
                if (!rooms.get(r).locked) {
                    scratch.add(r);
                }
            }
            if (scratch.size == 0) {
                throw new IllegalStateException("no room for the key of a locked door");
            }
            int[] items = scratch.toArray();
            Integer[] boxed = new Integer[items.length];
            for (int k = 0; k < items.length; k++) {
                boxed[k] = items[k];
            }
            Arrays.sort(boxed, (a, b) -> depth[b] != depth[a] ? Integer.compare(depth[b], depth[a])
                    : Integer.compare(a, b));
            int half = (boxed.length + 1) / 2;
            keys.add(new SectorLayout.Key(boxed[random.nextInt(half)], locks.get(c[4])));
        }
        return keys;
    }

    // ---- helpers ----

    private int[] weightedOrder(int[] pool) {
        int[] left = pool.clone();
        int[] order = new int[pool.length];
        int n = left.length;
        for (int k = 0; k < order.length; k++) {
            int total = 0;
            for (int i = 0; i < n; i++) {
                total += weights[left[i]];
            }
            int pick = random.nextInt(total);
            int i = 0;
            while (pick >= weights[left[i]]) {
                pick -= weights[left[i]];
                i++;
            }
            order[k] = left[i];
            left[i] = left[n - 1];
            n--;
        }
        return order;
    }

    private void shuffle(IntArray a) {
        for (int i = a.size - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = a.get(i);
            a.set(i, a.get(j));
            a.set(j, t);
        }
    }

    private boolean inside(int x, int z) {
        return x >= 0 && z >= 0 && x < grid && z < grid;
    }

    private int socketX(Placed p, int s) {
        RoomSocket socket = modules.get(p.module).socket(s);
        return p.x + RoomGrid.turnX(socket.cellX(), socket.cellZ(), p.turns);
    }

    private int socketZ(Placed p, int s) {
        RoomSocket socket = modules.get(p.module).socket(s);
        return p.z + RoomGrid.turnZ(socket.cellX(), socket.cellZ(), p.turns);
    }

    private int sideOf(Placed p, int s) {
        return RoomGrid.turnSide(modules.get(p.module).socket(s).side(), p.turns);
    }

    private int targetX(Placed p, int s) {
        return socketX(p, s) + RoomGrid.stepX(sideOf(p, s));
    }

    private int targetZ(Placed p, int s) {
        return socketZ(p, s) + RoomGrid.stepZ(sideOf(p, s));
    }
}
