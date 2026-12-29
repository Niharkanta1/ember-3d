package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.LongMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Keeps the world around the player loaded (F3-039): sectors are generated as the player approaches, their rooms
 * loaded nearest first within a per-frame time budget, and rooms far behind unloaded. Each socket's opening gets one
 * piece (door, locked door, cap or exit), shared by the rooms on both sides and kept while either is loaded.
 *
 * <pre>{@code
 * WorldStreamer streamer = new WorldStreamer(world, events, generator, seed, builder, StreamSettings.defaults(12f));
 * streamer.prime(x, z);          // behind the loading screen
 * streamer.update(x, z);         // every frame, UPDATE phase
 * }</pre>
 *
 * With a {@link StagedRoomBuilder} a room is built over several frames, one room at a time, at least one step a
 * frame; its doors and {@link RoomLoaded} are a step of their own after its last, and a
 * room dropped while it is built is cancelled (F3-078).
 * Publishes {@link SectorGenerated}, {@link RoomLoaded} and {@link RoomUnloading} synchronously. Single-threaded;
 * {@code update} allocates nothing when no room loads or unloads.
 */
@PublicApi
public final class WorldStreamer {

    /** Loading and memory figures for the debug overlay and device runs. */
    public record Stats(int loadedRooms, int waitingRooms, int keptLayouts, int pieces, float lastMillis,
            float worstMillis) {
    }

    /** A generated sector and which of its rooms are loaded. */
    private static final class Sector {
        final SectorLayout layout;
        final LoadedRoom[] rooms;
        int loaded;

        Sector(SectorLayout layout) {
            this.layout = layout;
            this.rooms = new LoadedRoom[layout.roomCount()];
        }
    }

    /** A loaded room: its entities, its caps and the shared openings it holds. */
    private static final class LoadedRoom {
        final Sector sector;
        final int index;
        final IntArray entities = new IntArray();
        final IntArray caps = new IntArray();
        final List<Edge> openings = new ArrayList<>(4);
        final int[] pieces;

        LoadedRoom(Sector sector, int index) {
            this.sector = sector;
            this.index = index;
            this.pieces = new int[sector.layout.room(index).module().socketCount()];
        }
    }

    /** A room being built over several frames by a {@link StagedRoomBuilder} (F3-078). */
    private static final class Building {
        final LoadedRoom room;
        final StagedRoomBuilder.RoomJob job;
        /** Its last step is done; the doors are still to come. */
        boolean built;

        Building(LoadedRoom room, StagedRoomBuilder.RoomJob job) {
            this.room = room;
            this.job = job;
        }
    }

    /** A world cell edge, named by the cell on its -X or -Z side and side +Z (0) or +X (1). */
    private record Edge(int x, int z, int side) {
    }

    /** A shared opening's piece and how many loaded rooms use it. */
    private static final class Opening {
        final int piece;
        int users;

        Opening(int piece) {
            this.piece = piece;
        }
    }

    private final World world;
    private final EventBus events;
    private final SectorGenerator generator;
    private final long worldSeed;
    private final RoomBuilder builder;
    private final StreamSettings settings;
    private final LongSupplier clock;
    private final float cell;
    private final int grid;
    private final float sectorSize;

    private final LongMap<Sector> sectors = new LongMap<>();
    private final List<LoadedRoom> loaded = new ArrayList<>();
    private final Map<Edge, Opening> openings = new HashMap<>();
    private final Matrix4 placement = new Matrix4();
    private final Vector3 position = new Vector3();
    private final IntArray scratch = new IntArray();
    private Building building;

    // the nearest wanted room or missing sector, found by scan
    private Sector bestSector;
    private int bestRoom;
    private int bestSx;
    private int bestSz;
    private int waiting;

    private float lastMillis;
    private float worstMillis;

    public WorldStreamer(World world, EventBus events, SectorGenerator generator, long worldSeed, RoomBuilder builder,
            StreamSettings settings) {
        this(world, events, generator, worldSeed, builder, settings, System::nanoTime);
    }

    /** With a clock in nanoseconds, for tests. */
    WorldStreamer(World world, EventBus events, SectorGenerator generator, long worldSeed, RoomBuilder builder,
            StreamSettings settings, LongSupplier clock) {
        this.world = world;
        this.events = events;
        this.generator = generator;
        this.worldSeed = worldSeed;
        this.builder = builder;
        this.settings = settings;
        this.clock = clock;
        this.cell = settings.cellSize();
        this.grid = generator.rules().grid();
        this.sectorSize = grid * cell;
    }

    public long worldSeed() {
        return worldSeed;
    }

    public StreamSettings settings() {
        return settings;
    }

    /** The sector containing world x (cell centres sit at whole multiples of the cell size). */
    public int sectorX(float x) {
        return (int) Math.floor((x + cell / 2f) / sectorSize);
    }

    /** The sector containing world z. */
    public int sectorZ(float z) {
        return (int) Math.floor((z + cell / 2f) / sectorSize);
    }

    /** The kept layout of that sector, or null. */
    public SectorLayout layout(int sx, int sz) {
        Sector s = sectors.get(key(sx, sz));
        return s == null ? null : s.layout;
    }

    /**
     * The piece at that socket of a loaded room (a shared door or exit piece, or the room's cap), or
     * {@link World#NONE} when the room is not loaded or the rules give that kind no prefab (F3-041).
     */
    public int piece(SectorLayout layout, int room, int socket) {
        Sector s = sectors.get(key(layout.sectorX(), layout.sectorZ()));
        if (s == null || s.layout != layout || room < 0 || room >= s.rooms.length || s.rooms[room] == null) {
            return World.NONE;
        }
        int[] pieces = s.rooms[room].pieces;
        return socket < 0 || socket >= pieces.length ? World.NONE : pieces[socket];
    }

    /** The generator, for layouts of sectors not kept (F3-041's safe rooms). */
    SectorGenerator generator() {
        return generator;
    }

    /** Whether that room of that sector is loaded. */
    public boolean isLoaded(int sx, int sz, int room) {
        Sector s = sectors.get(key(sx, sz));
        return s != null && room >= 0 && room < s.rooms.length && s.rooms[room] != null;
    }

    /**
     * Streams for one frame around the player at (x, z): unloads far rooms (for at most half of the frame's budget),
     * generates at most one sector, then loads the nearest wanted rooms until the budget is used (at least one, or one
     * step of one, when any is waiting). A further step of a room is begun only when the longest
     * of this frame would still fit.
     */
    public void update(float x, float z) {
        long start = clock.getAsLong();
        long budget = (long) (settings.budgetMillis() * 1_000_000f);
        unloadFar(x, z, start + budget / 2);
        dropFarLayouts(x, z);
        if (findMissingSector(x, z)) {
            generate(bestSx, bestSz);
        }
        boolean first = true;
        long longest = 0L;
        while (first || clock.getAsLong() - start + longest < budget) {
            if (building == null) {
                if (!findWantedRoom(x, z)) {
                    break;
                }
                load(bestSector, bestRoom);
            }
            if (building != null) {
                long before = clock.getAsLong();
                stepBuilding();   // a staged room's first step goes with its start
                longest = Math.max(longest, clock.getAsLong() - before);
            }
            first = false;
        }
        findWantedRoom(x, z);   // for stats().waitingRooms
        lastMillis = (clock.getAsLong() - start) / 1e6f;
        worstMillis = Math.max(worstMillis, lastMillis);
    }

    /** Generates and loads everything wanted around (x, z) now, without a budget: a world's start or a teleport. */
    public void prime(float x, float z) {
        unloadFar(x, z, Long.MAX_VALUE);
        dropFarLayouts(x, z);
        while (findMissingSector(x, z)) {
            generate(bestSx, bestSz);
        }
        while (building != null || findWantedRoom(x, z)) {
            if (building != null) {
                stepBuilding();
            } else {
                load(bestSector, bestRoom);
            }
        }
        waiting = 0;
    }

    /** Unloads every room ({@link RoomUnloading} for each) and forgets every layout. */
    public void unloadAll() {
        cancelBuilding();
        while (!loaded.isEmpty()) {
            unload(loaded.get(loaded.size() - 1));
        }
        sectors.clear();
        waiting = 0;
    }

    public Stats stats() {
        return new Stats(loaded.size(), waiting, sectors.size, openings.size() + capCount(), lastMillis,
                worstMillis);
    }

    /** Starts a new worst-frame measurement. */
    public void resetStats() {
        worstMillis = 0f;
    }

    // ---- streaming ----

    private void unloadFar(float x, float z, long deadline) {
        float limit = settings.unloadDistance() * settings.unloadDistance();
        if (building != null) {
            LoadedRoom r = building.room;
            if (roomDistance2(r.sector.layout, r.sector.layout.room(r.index), x, z) > limit) {
                cancelBuilding();
            }
        }
        for (int i = loaded.size() - 1; i >= 0; i--) {
            LoadedRoom r = loaded.get(i);
            if (roomDistance2(r.sector.layout, r.sector.layout.room(r.index), x, z) > limit) {
                unload(r);
                if (clock.getAsLong() >= deadline) {
                    return;   // the rest in the next frames
                }
            }
        }
    }

    private void dropFarLayouts(float x, float z) {
        int px = sectorX(x);
        int pz = sectorZ(z);
        scratch.clear();
        for (LongMap.Entry<Sector> e : sectors.entries()) {
            Sector s = e.value;
            int d = Math.max(Math.abs(s.layout.sectorX() - px), Math.abs(s.layout.sectorZ() - pz));
            if (d > settings.keepSectors() && s.loaded == 0 && (building == null || building.room.sector != s)) {
                scratch.add(s.layout.sectorX());
                scratch.add(s.layout.sectorZ());
            }
        }
        for (int i = 0; i < scratch.size; i += 2) {
            sectors.remove(key(scratch.get(i), scratch.get(i + 1)));
        }
    }

    /** Finds the nearest sector within the load distance that has no layout yet; false if none. */
    private boolean findMissingSector(float x, float z) {
        float load = settings.loadDistance();
        int x0 = sectorX(x - load);
        int x1 = sectorX(x + load);
        int z0 = sectorZ(z - load);
        int z1 = sectorZ(z + load);
        float best = Float.MAX_VALUE;
        boolean found = false;
        for (int sz = z0; sz <= z1; sz++) {
            for (int sx = x0; sx <= x1; sx++) {
                if (sectors.containsKey(key(sx, sz))) {
                    continue;
                }
                float lo = -cell / 2f;
                float d = rectDistance2(sx * sectorSize + lo, sz * sectorSize + lo, (sx + 1) * sectorSize + lo,
                        (sz + 1) * sectorSize + lo, x, z);
                if (d < load * load && d < best) {
                    best = d;
                    bestSx = sx;
                    bestSz = sz;
                    found = true;
                }
            }
        }
        return found;
    }

    /** Finds the nearest wanted room that is not loaded (ties: sector z, sector x, room); false if none. */
    private boolean findWantedRoom(float x, float z) {
        float limit = settings.loadDistance() * settings.loadDistance();
        float best = Float.MAX_VALUE;
        bestSector = null;
        waiting = 0;
        for (LongMap.Entry<Sector> e : sectors.entries()) {
            Sector s = e.value;
            SectorLayout layout = s.layout;
            for (int r = 0; r < s.rooms.length; r++) {
                if (s.rooms[r] != null || (building != null && building.room.sector == s && building.room.index == r)) {
                    continue;
                }
                float d = roomDistance2(layout, layout.room(r), x, z);
                if (d >= limit) {
                    continue;
                }
                waiting++;
                if (d < best || (d == best && before(s, r, bestSector, bestRoom))) {
                    best = d;
                    bestSector = s;
                    bestRoom = r;
                }
            }
        }
        return bestSector != null;
    }

    private static boolean before(Sector a, int ra, Sector b, int rb) {
        if (b == null) {
            return true;
        }
        if (a.layout.sectorZ() != b.layout.sectorZ()) {
            return a.layout.sectorZ() < b.layout.sectorZ();
        }
        if (a.layout.sectorX() != b.layout.sectorX()) {
            return a.layout.sectorX() < b.layout.sectorX();
        }
        return ra < rb;
    }

    private void generate(int sx, int sz) {
        SectorLayout layout = generator.generate(worldSeed, sx, sz);
        sectors.put(key(sx, sz), new Sector(layout));
        events.publish(new SectorGenerated(layout));
    }

    /** Builds a room now, or starts building it over the next frames with a {@link StagedRoomBuilder}. */
    private void load(Sector sector, int index) {
        SectorLayout layout = sector.layout;
        SectorLayout.Room room = layout.room(index);
        LoadedRoom r = new LoadedRoom(sector, index);
        int wx = layout.worldCellX(room);
        int wz = layout.worldCellZ(room);
        RoomGrid.placement(wx, wz, room.turns(), cell, placement);
        try {
            if (builder instanceof StagedRoomBuilder staged) {
                building = new Building(r, staged.start(world, layout, room, placement));
                return;
            }
            builder.buildRoom(world, layout, room, placement, r.entities);
        } catch (RuntimeException e) {
            destroy(r.entities);
            throw failed(r, e);
        }
        finish(r);
    }

    /** The next step of the room being built; the one after its last puts the doors, and the room is loaded. */
    private void stepBuilding() {
        Building b = building;
        if (b.built) {
            building = null;
            finish(b.room);
            return;
        }
        try {
            b.built = b.job.step(b.room.entities);
        } catch (RuntimeException e) {
            building = null;
            destroy(b.room.entities);
            b.job.cancel();
            throw failed(b.room, e);
        }
    }

    private void cancelBuilding() {
        if (building != null) {
            Building b = building;
            building = null;
            destroy(b.room.entities);
            b.job.cancel();
        }
    }

    private static IllegalStateException failed(LoadedRoom r, RuntimeException e) {
        SectorLayout layout = r.sector.layout;
        return new IllegalStateException("Room " + r.index + " (" + layout.room(r.index).module().asset()
                + ") of sector " + layout.sectorX() + ", " + layout.sectorZ() + " could not be built: "
                + e.getMessage(), e);
    }

    /** Puts the socket pieces of a built room, marks it loaded and publishes {@link RoomLoaded}. */
    private void finish(LoadedRoom r) {
        Sector sector = r.sector;
        int index = r.index;
        SectorLayout layout = sector.layout;
        SectorLayout.Room room = layout.room(index);
        int wx = layout.worldCellX(room);
        int wz = layout.worldCellZ(room);
        RoomModule module = room.module();
        for (int s = 0; s < module.socketCount(); s++) {
            RoomBuilder.Piece kind = kindOf(layout, index, s);
            RoomSocket socket = module.socket(s);
            int side = RoomGrid.socketPose(socket, wx, wz, room.turns(), cell, position);
            if (kind == RoomBuilder.Piece.CAP) {
                int piece = builder.buildPiece(world, kind, position.x, position.z, 90f * side);
                if (piece != World.NONE) {
                    r.caps.add(piece);
                }
                r.pieces[s] = piece;
                continue;
            }
            int cx = wx + RoomGrid.turnX(socket.cellX(), socket.cellZ(), room.turns());
            int cz = wz + RoomGrid.turnZ(socket.cellX(), socket.cellZ(), room.turns());
            Edge edge = side < 2 ? new Edge(cx, cz, side)
                    : new Edge(cx + RoomGrid.stepX(side), cz + RoomGrid.stepZ(side), RoomGrid.opposite(side));
            Opening o = openings.get(edge);
            if (o == null) {
                o = new Opening(builder.buildPiece(world, kind, position.x, position.z, 90f * edge.side()));
                openings.put(edge, o);
            }
            o.users++;
            r.openings.add(edge);
            r.pieces[s] = o.piece;
        }
        sector.rooms[index] = r;
        sector.loaded++;
        loaded.add(r);
        events.publish(new RoomLoaded(layout, index, r.entities));
    }

    private void unload(LoadedRoom r) {
        events.publish(new RoomUnloading(r.sector.layout, r.index, r.entities));
        destroy(r.entities);
        destroy(r.caps);
        for (Edge edge : r.openings) {
            Opening o = openings.get(edge);
            if (--o.users == 0) {
                openings.remove(edge);
                if (o.piece != World.NONE && world.isAlive(o.piece)) {
                    world.destroy(o.piece);
                }
            }
        }
        r.sector.rooms[r.index] = null;
        r.sector.loaded--;
        loaded.remove(r);
        if (builder instanceof StagedRoomBuilder staged) {
            staged.roomUnloaded(r.sector.layout, r.index);
        }
    }

    private void destroy(IntArray entities) {
        for (int i = 0; i < entities.size; i++) {
            if (world.isAlive(entities.get(i))) {
                world.destroy(entities.get(i));
            }
        }
        entities.clear();
    }

    /** What the layout puts at a room socket: a connection's door, an exit, or a cap. */
    static RoomBuilder.Piece kindOf(SectorLayout layout, int room, int socket) {
        for (SectorLayout.Connection c : layout.connections()) {
            if ((c.roomA() == room && c.socketA() == socket) || (c.roomB() == room && c.socketB() == socket)) {
                return c.lock() == null ? RoomBuilder.Piece.DOOR : RoomBuilder.Piece.LOCKED;
            }
        }
        for (SectorLayout.Exit e : layout.exits()) {
            if (e.room() == room && e.socket() == socket) {
                return RoomBuilder.Piece.EXIT;
            }
        }
        return RoomBuilder.Piece.CAP;
    }

    private int capCount() {
        int n = 0;
        for (LoadedRoom r : loaded) {
            n += r.caps.size;
        }
        return n;
    }

    // ---- geometry ----

    /** Squared distance from (x, z) to the room's footprint, in metres. */
    private float roomDistance2(SectorLayout layout, SectorLayout.Room room, float x, float z) {
        RoomModule m = room.module();
        int wx = layout.worldCellX(room);
        int wz = layout.worldCellZ(room);
        int t = room.turns();
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int c = 0; c < 4; c++) {
            int i = (c & 1) == 0 ? 0 : m.width() - 1;
            int j = (c & 2) == 0 ? 0 : m.depth() - 1;
            int cx = wx + RoomGrid.turnX(i, j, t);
            int cz = wz + RoomGrid.turnZ(i, j, t);
            minX = Math.min(minX, cx);
            maxX = Math.max(maxX, cx);
            minZ = Math.min(minZ, cz);
            maxZ = Math.max(maxZ, cz);
        }
        float h = cell / 2f;
        return rectDistance2(minX * cell - h, minZ * cell - h, maxX * cell + h, maxZ * cell + h, x, z);
    }

    private static float rectDistance2(float x0, float z0, float x1, float z1, float x, float z) {
        float dx = Math.max(Math.max(x0 - x, 0f), x - x1);
        float dz = Math.max(Math.max(z0 - z, 0f), z - z1);
        return dx * dx + dz * dz;
    }

    private static long key(int sx, int sz) {
        return ((long) sx << 32) | (sz & 0xffffffffL);
    }
}
