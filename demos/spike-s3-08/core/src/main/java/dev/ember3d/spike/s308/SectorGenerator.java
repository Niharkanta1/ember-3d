package dev.ember3d.spike.s308;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.IntArray;
import java.util.List;

/**
 * Spike S3-08 (throwaway): the prototype of {@code kit.procgen}'s generator (ADR3-006). Places room modules on an 8 x 8
 * grid of 12 m cells and joins their sockets into a room graph: a start room, normal rooms grown from random open
 * sockets, then the boss room at the deepest open socket (its door locked) and a treasure room. Sockets that lead out
 * of the sector become up to two exits; the rest are capped.
 *
 * <p>Deterministic by construction: integers only, lists in insertion order, and every random draw from one
 * {@link RandomXS128} seeded from the world seed, the sector's coordinates and the generator version.
 */
final class SectorGenerator {

    static final int VERSION = 1;
    static final int GRID = 8;
    static final int MAX_EXITS = 2;
    /** Socket sides: 0 = +Z, 1 = +X, 2 = -Z, 3 = -X. */
    static final int[] DX = {0, 1, 0, -1};
    static final int[] DZ = {1, 0, -1, 0};

    static final int OPEN = -1;
    static final int CAPPED = -2;
    static final int EXIT = -3;
    static final int EXIT_CANDIDATE = -4;

    private final ModuleSet modules;
    private final int[] normal;
    private final int start;
    private final int boss;
    private final int treasure;

    // per generation
    private RandomXS128 random;
    private SectorLayout layout;
    private final int[] occupied = new int[GRID * GRID];
    private final IntArray frontier = new IntArray();
    private final IntArray exitCandidates = new IntArray();

    SectorGenerator(ModuleSet modules) {
        this.modules = modules;
        IntArray n = new IntArray();
        for (int i = 0; i < modules.size(); i++) {
            if ("normal".equals(modules.get(i).tag)) {
                n.add(i);
            }
        }
        normal = n.toArray();
        start = modules.indexOf("room.start");
        boss = modules.indexOf("room.boss");
        treasure = modules.indexOf("room.treasure");
    }

    /** One 64-bit mixing step (SplitMix64's finaliser). */
    static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    static long sectorSeed(long worldSeed, int sx, int sz, int version) {
        long s = mix(worldSeed);
        s = mix(s ^ (sx & 0xffffffffL));
        s = mix(s ^ ((long) sz << 32));
        return mix(s ^ version);
    }

    /** Generates one sector of {@code roomCount} rooms (fewer if the grid fills). */
    SectorLayout generate(long worldSeed, int sx, int sz, int roomCount) {
        random = new RandomXS128(sectorSeed(worldSeed, sx, sz, VERSION));
        layout = new SectorLayout(worldSeed, sx, sz, VERSION);
        java.util.Arrays.fill(occupied, -1);
        frontier.clear();
        exitCandidates.clear();

        place(start, GRID / 2, GRID / 2, random.nextInt(4), 0, SectorLayout.START);
        while (layout.rooms.size() < roomCount - 2 && frontier.size > 0) {
            int f = frontier.removeIndex(random.nextInt(frontier.size));
            if (layout.link(f) != OPEN) {
                continue;
            }
            if (!resolveNeighbour(f)) {
                tryPlace(f, normal, SectorLayout.NORMAL);
                if (layout.link(f) == OPEN) {
                    layout.setLink(f, CAPPED);
                }
            }
        }
        // the boss at the deepest open socket that fits it
        boolean bossPlaced = false;
        IntArray open = openSockets();
        for (int depth = maxDepth(open); depth >= 0 && !bossPlaced; depth--) {
            for (int k = 0; k < open.size && !bossPlaced; k++) {
                int f = open.get(k);
                if (layout.room(f >> 8).depth == depth && layout.link(f) == OPEN && !resolveNeighbour(f)) {
                    bossPlaced = tryPlace(f, new int[] {boss}, SectorLayout.BOSS);
                }
            }
        }
        if (bossPlaced) {
            layout.connections.get(layout.connections.size() - 1)[4] = 1;   // the door into the boss room is locked
        } else {
            layout.bossFallbacks = 1;
        }
        // the treasure room at a random open socket
        open = openSockets();
        boolean treasurePlaced = false;
        while (open.size > 0 && !treasurePlaced) {
            int f = open.removeIndex(random.nextInt(open.size));
            if (layout.link(f) == OPEN && !resolveNeighbour(f)) {
                treasurePlaced = tryPlace(f, new int[] {treasure}, SectorLayout.TREASURE);
            }
        }
        // everything still open: join, cap or offer as an exit
        open = openSockets();
        for (int k = 0; k < open.size; k++) {
            int f = open.get(k);
            if (layout.link(f) == OPEN && !resolveNeighbour(f)) {
                layout.setLink(f, CAPPED);
            }
        }
        for (int e = 0; e < MAX_EXITS && exitCandidates.size > 0; e++) {
            int f = exitCandidates.removeIndex(random.nextInt(exitCandidates.size));
            layout.setLink(f, EXIT);
            layout.exits.add(f);
        }
        for (int k = 0; k < exitCandidates.size; k++) {
            layout.setLink(exitCandidates.get(k), CAPPED);
        }
        layout.finish();
        return layout;
    }

    private IntArray openSockets() {
        IntArray out = new IntArray();
        for (int r = 0; r < layout.rooms.size(); r++) {
            int[] links = layout.rooms.get(r).links;
            for (int s = 0; s < links.length; s++) {
                if (links[s] == OPEN) {
                    out.add(r << 8 | s);
                }
            }
        }
        return out;
    }

    private int maxDepth(IntArray open) {
        int max = -1;
        for (int k = 0; k < open.size; k++) {
            max = Math.max(max, layout.room(open.get(k) >> 8).depth);
        }
        return max;
    }

    /**
     * Handles a socket whose neighbour cell is outside the sector (an exit candidate) or taken (joined if that room
     * has a socket facing back, else capped). Returns false when the neighbour cell is free.
     */
    private boolean resolveNeighbour(int f) {
        SectorLayout.Room room = layout.room(f >> 8);
        int[] socket = modules.get(room.module).sockets[f & 0xff];
        int side = (socket[2] + room.rotation) & 3;
        int cx = room.x + rotX(socket[0], socket[1], room.rotation);
        int cz = room.z + rotZ(socket[0], socket[1], room.rotation);
        int tx = cx + DX[side];
        int tz = cz + DZ[side];
        if (tx < 0 || tz < 0 || tx >= GRID || tz >= GRID) {
            layout.setLink(f, EXIT_CANDIDATE);
            exitCandidates.add(f);
            return true;
        }
        int other = occupied[tz * GRID + tx];
        if (other < 0) {
            return false;
        }
        SectorLayout.Room o = layout.rooms.get(other);
        int[][] sockets = modules.get(o.module).sockets;
        for (int s = 0; s < sockets.length; s++) {
            if (o.links[s] != OPEN) {
                continue;
            }
            int ox = o.x + rotX(sockets[s][0], sockets[s][1], o.rotation);
            int oz = o.z + rotZ(sockets[s][0], sockets[s][1], o.rotation);
            if (ox == tx && oz == tz && ((sockets[s][2] + o.rotation) & 3) == ((side + 2) & 3)) {
                layout.connect(f, other << 8 | s, 0);
                return true;
            }
        }
        layout.setLink(f, CAPPED);
        return true;
    }

    /** Tries the modules of {@code pool} in a random order, each turned and joined at socket {@code f}. */
    private boolean tryPlace(int f, int[] pool, int tag) {
        SectorLayout.Room from = layout.room(f >> 8);
        int[] socket = modules.get(from.module).sockets[f & 0xff];
        int side = (socket[2] + from.rotation) & 3;
        int tx = from.x + rotX(socket[0], socket[1], from.rotation) + DX[side];
        int tz = from.z + rotZ(socket[0], socket[1], from.rotation) + DZ[side];
        int want = (side + 2) & 3;
        int[] order = pool.clone();
        for (int i = order.length - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        for (int m : order) {
            RoomModule module = modules.get(m);
            int r0 = random.nextInt(4);
            int k0 = random.nextInt(module.sockets.length);
            for (int dr = 0; dr < 4; dr++) {
                int r = (r0 + dr) & 3;
                for (int dk = 0; dk < module.sockets.length; dk++) {
                    int k = (k0 + dk) % module.sockets.length;
                    int[] s = module.sockets[k];
                    if (((s[2] + r) & 3) != want) {
                        continue;
                    }
                    int ax = tx - rotX(s[0], s[1], r);
                    int az = tz - rotZ(s[0], s[1], r);
                    if (fits(module, ax, az, r)) {
                        int room = place(m, ax, az, r, from.depth + 1, tag);
                        layout.connect(f, room << 8 | k, 0);
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean fits(RoomModule module, int ax, int az, int r) {
        for (int i = 0; i < module.width; i++) {
            for (int j = 0; j < module.depth; j++) {
                int x = ax + rotX(i, j, r);
                int z = az + rotZ(i, j, r);
                if (x < 0 || z < 0 || x >= GRID || z >= GRID || occupied[z * GRID + x] >= 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private int place(int m, int ax, int az, int r, int depth, int tag) {
        RoomModule module = modules.get(m);
        int index = layout.addRoom(m, ax, az, r, depth, tag, module.sockets.length);
        for (int i = 0; i < module.width; i++) {
            for (int j = 0; j < module.depth; j++) {
                occupied[(az + rotZ(i, j, r)) * GRID + ax + rotX(i, j, r)] = index;
            }
        }
        for (int s = 0; s < module.sockets.length; s++) {
            frontier.add(index << 8 | s);
        }
        return index;
    }

    /** Cell offset (i, j) turned by {@code r} quarter turns about +Y (right-handed: +Z goes to +X). */
    static int rotX(int i, int j, int r) {
        switch (r & 3) {
            case 0: return i;
            case 1: return j;
            case 2: return -i;
            default: return -j;
        }
    }

    static int rotZ(int i, int j, int r) {
        switch (r & 3) {
            case 0: return j;
            case 1: return -i;
            case 2: return -j;
            default: return i;
        }
    }

    /** Layout digests for many seeds, to compare desktop and Android. */
    static long digest(SectorGenerator generator, int seeds, int[][] sectors, int roomCount, List<Long> timesNanos) {
        long h = 0xcbf29ce484222325L;
        for (int seed = 1; seed <= seeds; seed++) {
            for (int[] s : sectors) {
                long t0 = System.nanoTime();
                SectorLayout layout = generator.generate(seed, s[0], s[1], roomCount);
                if (timesNanos != null) {
                    timesNanos.add(System.nanoTime() - t0);
                }
                h = (h ^ layout.hash) * 0x100000001b3L;
            }
        }
        return h;
    }
}
