package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.event.Subscription;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The walking grid of streamed rooms (F3-177): a square around the player, which moves along. A loaded room's footprint
 * is open but for its solid colliders, grown by {@value #AGENT_RADIUS} m; everything else is closed. A collider that is
 * gone, such as a broken barrel's, or that has sunk out of the way, such as an open {@link Door}'s, opens its cells
 * again. {@link Mover}s and triggers never close any.
 *
 * <pre>{@code
 * RoomNav nav = new RoomNav(world, events, 12f, 56f, 0.5f);   // before the streamer loads its first room
 * world.addSystem(new SwarmSystem(world, collision, nav.grid()).spreadFields());
 * streamer.prime(x, z);
 * nav.updateAll(x, z);
 * ...
 * nav.update(player.x, player.z);                             // each frame, after the streamer and the rooms
 * }</pre>
 *
 * What is solid is looked up once, in an {@link #update} after the room was loaded, so what a {@link RoomLoaded}
 * handler puts into the room counts too; what comes later does not. Enemies farther away than the
 * grid reaches find no way: take twice the longest room and 8 m more.
 */
@PublicApi
public final class RoomNav {

    /** Enemies of up to about this radius find ways they fit through, metres. */
    public static final float AGENT_RADIUS = 0.4f;
    /** How far the player goes from the middle before the grid moves, metres. */
    private static final float SLACK = 4f;
    /** The height above the floor at which colliders are in the way, metres, as in {@code NavGridBuilder}. */
    private static final float HEIGHT = 0.5f;
    /** Solid things looked at in a frame, besides the doors. */
    private static final int PER_FRAME = 64;
    /** Solid things of a new room whose cells are found in a frame. */
    private static final int SOLIDS_PER_FRAME = 4;

    /** A loaded room's floor in cells counted from the world's origin, ends excluded. */
    private static final class Floor {
        final SectorLayout layout;
        final int room;
        final int x0;
        final int z0;
        final int x1;
        final int z1;
        boolean marked;

        Floor(SectorLayout layout, int room, int x0, int z0, int x1, int z1) {
            this.layout = layout;
            this.room = room;
            this.x0 = x0;
            this.z0 = z0;
            this.x1 = x1;
            this.z1 = z1;
        }
    }

    /** A solid collider and the cells it closes, as x, z pairs counted from the world's origin. */
    private static final class Solid {
        final int entity;
        final boolean door;
        final IntArray cells = new IntArray();
        /** The bounds of its cells, ends included. */
        int x0;
        int z0;
        int x1;
        int z1;
        boolean closes;

        Solid(int entity, boolean door) {
            this.entity = entity;
            this.door = door;
        }
    }

    private final World world;
    private final NavGrid grid;
    private final Family colliders;
    private final float roomCell;
    private final float cell;
    private final int width;
    /** The grid's corner in cells from the world's origin. */
    private int cornerX;
    private int cornerZ;
    private final boolean[] floor;
    /** How many solid things close each cell; as {@link #floor} kept by {@link #index}. */
    private final short[] shut;
    private final List<Floor> floors = new ArrayList<>();
    private final List<Solid> solids = new ArrayList<>();
    private final IntSet known = new IntSet();
    private final List<Subscription> subscriptions = new ArrayList<>(2);
    private final FloatArray outline = new FloatArray();
    private final Vector3 at = new Vector3();
    private int next;
    /** The room being marked, null for none, and what of it is still to be taken in. */
    private Floor marking;
    private final IntArray found = new IntArray();

    /**
     * @param roomCell the rooms' cell size, as in {@link StreamSettings#cellSize()}, in metres
     * @param size the grid's side in metres
     * @param cell the side of a cell in metres
     * @throws IllegalArgumentException if a number is not positive or {@code size} is no multiple of {@code cell}
     */
    public RoomNav(World world, EventBus events, float roomCell, float size, float cell) {
        this.world = Objects.requireNonNull(world, "world");
        Objects.requireNonNull(events, "events");
        if (!(roomCell > 0f)) {
            throw new IllegalArgumentException("room cell must be > 0 m (was " + roomCell + ")");
        }
        int cells = Math.round(size / cell);
        if (!(cell > 0f) || cells < 1 || Math.abs(cells * cell - size) > 1e-3f) {
            throw new IllegalArgumentException("size must be a multiple of the cell (was " + size + " m with cells of "
                    + cell + " m)");
        }
        this.roomCell = roomCell;
        this.cell = cell;
        width = cells;
        cornerX = -cells / 2;
        cornerZ = -cells / 2;
        grid = new NavGrid(cells, cells, cell, cornerX * cell, cornerZ * cell);
        grid.fill(false);
        floor = new boolean[cells * cells];
        shut = new short[cells * cells];
        colliders = world.family(Collider.class, Transform.class);
        subscriptions.add(events.on(RoomLoaded.class, this::loaded));
        subscriptions.add(events.on(RoomUnloading.class, this::unloading));
    }

    /** The grid, always the same one; its origin moves. It is written here only: read it, do not change it. */
    public NavGrid grid() {
        return grid;
    }

    /** Ends the subscriptions; the grid stays as it is. */
    public void dispose() {
        for (Subscription s : subscriptions) {
            s.cancel();
        }
        subscriptions.clear();
    }

    /**
     * Follows the player at world (x, z): opens and closes what changed, moves the grid when the player is 4 m from its
     * middle, or goes on with marking the rooms loaded since, one at a time over several frames. Allocates only when it
     * marks one.
     *
     * @return whether rooms are still to be marked
     */
    public boolean update(float x, float z) {
        int middleX = Math.round(x / cell) - width / 2;
        int middleZ = Math.round(z / cell) - width / 2;
        if (Math.max(Math.abs(middleX - cornerX), Math.abs(middleZ - cornerZ)) * cell >= SLACK) {
            moveTo(middleX, middleZ);
            return firstUnmarked() != null;   // enough for one frame
        }
        lookAtSolids();
        return markOn();
    }

    /** Does all there is to do now, behind a loading screen or after a teleport. */
    public void updateAll(float x, float z) {
        while (update(x, z)) {
            // once for each room
        }
    }

    // ---- rooms

    private void loaded(RoomLoaded e) {
        SectorLayout.Room room = e.layout().room(e.room());
        int minX = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int corner = 0; corner < 4; corner++) {
            int i = (corner & 1) == 0 ? 0 : room.module().width() - 1;
            int j = (corner & 2) == 0 ? 0 : room.module().depth() - 1;
            int cx = e.layout().worldCellX(room) + RoomGrid.turnX(i, j, room.turns());
            int cz = e.layout().worldCellZ(room) + RoomGrid.turnZ(i, j, room.turns());
            minX = Math.min(minX, cx);
            minZ = Math.min(minZ, cz);
            maxX = Math.max(maxX, cx);
            maxZ = Math.max(maxZ, cz);
        }
        floors.add(new Floor(e.layout(), e.room(), edge(minX), edge(minZ), edge(maxX + 1), edge(maxZ + 1)));
    }

    /** The first grid cell on the +X or +Z side of a room cell's lower edge. */
    private int edge(int worldCell) {
        return Math.round((worldCell - 0.5f) * roomCell / cell);
    }

    private void unloading(RoomUnloading e) {
        for (int i = 0; i < floors.size(); i++) {
            Floor f = floors.get(i);
            if (f.layout == e.layout() && f.room == e.room()) {
                floors.remove(i);   // its solid things are found dead
                if (f == marking) {
                    marking = null;
                    found.clear();
                }
                if (f.marked) {
                    lay(f, false, cornerX, cornerZ, cornerX + width, cornerZ + width);
                    apply(f.x0, f.z0, f.x1, f.z1);
                }
                return;
            }
        }
    }

    /** The next piece of marking a room: finding what stands in it, a few of those, and at last the floor. */
    private boolean markOn() {
        if (marking == null) {
            marking = firstUnmarked();
            if (marking == null) {
                return false;
            }
            IntArray entities = colliders.entities();
            for (int i = 0; i < entities.size; i++) {
                if (standsIn(entities.get(i), marking)) {
                    found.add(entities.get(i));
                }
            }
            return true;
        }
        for (int left = SOLIDS_PER_FRAME; left > 0 && found.size > 0; left--) {
            addSolid(found.pop());
        }
        if (found.size > 0) {
            return true;
        }
        Floor done = marking;
        marking = null;
        done.marked = true;
        lay(done, true, cornerX, cornerZ, cornerX + width, cornerZ + width);
        apply(done.x0, done.z0, done.x1, done.z1);
        return firstUnmarked() != null;
    }

    private Floor firstUnmarked() {
        for (int i = 0; i < floors.size(); i++) {
            if (!floors.get(i).marked) {
                return floors.get(i);
            }
        }
        return null;
    }

    /** Sets the floor's cells within an area of the grid, ends excluded. */
    private void lay(Floor f, boolean on, int x0, int z0, int x1, int z1) {
        int toX = Math.min(x1, f.x1);
        int toZ = Math.min(z1, f.z1);
        for (int z = Math.max(z0, f.z0); z < toZ; z++) {
            for (int x = Math.max(x0, f.x0); x < toX; x++) {
                floor[index(x, z)] = on;
            }
        }
    }

    // ---- solid things

    /** Whether a collider is solid, stands on or at the edge of the floor and is not known yet. */
    private boolean standsIn(int entity, Floor f) {
        if (known.contains(entity) || world.get(entity, Collider.class).trigger || world.has(entity, Mover.class)) {
            return false;
        }
        world.transforms().getWorldPosition(entity, at);
        int cx = (int) Math.floor(at.x / cell);
        int cz = (int) Math.floor(at.z / cell);
        return cx >= f.x0 - 1 && cz >= f.z0 - 1 && cx <= f.x1 && cz <= f.z1;
    }

    private void addSolid(int entity) {
        if (!world.isAlive(entity) || !known.add(entity)) {
            return;
        }
        Solid s = new Solid(entity, world.has(entity, Door.class));
        Collision.outline(world, entity, outline);
        cover(s);
        solids.add(s);
        s.closes = inTheWay(s);
        if (s.closes) {
            count(s, 1);
        }
    }

    /** The cells whose centre is less than the agents' radius from the outline, or in it. */
    private void cover(Solid s) {
        float minX = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (int i = 0; i < outline.size; i += 2) {
            minX = Math.min(minX, outline.get(i));
            maxX = Math.max(maxX, outline.get(i));
            minZ = Math.min(minZ, outline.get(i + 1));
            maxZ = Math.max(maxZ, outline.get(i + 1));
        }
        if (outline.isEmpty()) {
            return;
        }
        s.x0 = (int) Math.floor((minX - AGENT_RADIUS) / cell);
        s.z0 = (int) Math.floor((minZ - AGENT_RADIUS) / cell);
        s.x1 = (int) Math.floor((maxX + AGENT_RADIUS) / cell);
        s.z1 = (int) Math.floor((maxZ + AGENT_RADIUS) / cell);
        for (int cz = s.z0; cz <= s.z1; cz++) {
            for (int cx = s.x0; cx <= s.x1; cx++) {
                if (touches((cx + 0.5f) * cell, (cz + 0.5f) * cell)) {
                    s.cells.add(cx, cz);
                }
            }
        }
    }

    private boolean touches(float x, float z) {
        boolean in = false;
        for (int i = 0, j = outline.size - 2; i < outline.size; j = i, i += 2) {
            float ax = outline.get(j);
            float az = outline.get(j + 1);
            float bx = outline.get(i);
            float bz = outline.get(i + 1);
            if (az > z != bz > z && x < (bx - ax) * (z - az) / (bz - az) + ax) {
                in = !in;
            }
            float ex = bx - ax;
            float ez = bz - az;
            float length2 = ex * ex + ez * ez;
            float t = length2 == 0f ? 0f : Math.max(0f, Math.min(1f, ((x - ax) * ex + (z - az) * ez) / length2));
            float dx = ax + ex * t - x;
            float dz = az + ez * t - z;
            if (dx * dx + dz * dz < AGENT_RADIUS * AGENT_RADIUS) {
                return true;
            }
        }
        return in;
    }

    private boolean inTheWay(Solid s) {
        Collider c = world.isAlive(s.entity) ? world.get(s.entity, Collider.class) : null;
        if (c == null || c.trigger || !world.has(s.entity, Transform.class)) {
            return false;
        }
        world.transforms().getWorldPosition(s.entity, at);
        return at.y + c.minY <= HEIGHT && at.y + c.maxY >= HEIGHT;
    }

    /** Every door, and some of the others in turn. */
    private void lookAtSolids() {
        for (int i = solids.size() - 1; i >= 0; i--) {
            if (solids.get(i).door) {
                look(i);
            }
        }
        for (int left = Math.min(PER_FRAME, solids.size()); left > 0 && !solids.isEmpty(); left--) {
            next = next < solids.size() ? next : 0;
            if (look(next)) {
                next++;
            }
        }
    }

    /** Opens or closes a solid thing's cells as it is now; false when it is gone and another took its place. */
    private boolean look(int index) {
        Solid s = solids.get(index);
        boolean closes = inTheWay(s);
        if (closes != s.closes) {
            s.closes = closes;
            count(s, closes ? 1 : -1);
            for (int i = 0; i < s.cells.size; i += 2) {
                int x = s.cells.get(i);
                int z = s.cells.get(i + 1);
                apply(x, z, x + 1, z + 1);
            }
        }
        if (world.isAlive(s.entity)) {
            return true;
        }
        known.remove(s.entity);
        Solid last = solids.remove(solids.size() - 1);
        if (last != s) {
            solids.set(index, last);
        }
        return false;
    }

    private void count(Solid s, int change) {
        count(s, change, cornerX, cornerZ, cornerX + width, cornerZ + width);
    }

    /** Counts a solid thing in, or out, on its cells within an area of the grid, ends excluded. */
    private void count(Solid s, int change, int x0, int z0, int x1, int z1) {
        if (s.x1 < x0 || s.z1 < z0 || s.x0 >= x1 || s.z0 >= z1) {
            return;
        }
        for (int i = 0; i < s.cells.size; i += 2) {
            int x = s.cells.get(i);
            int z = s.cells.get(i + 1);
            if (x >= x0 && z >= z0 && x < x1 && z < z1) {
                shut[index(x, z)] += (short) change;
            }
        }
    }

    // ---- the grid

    /** Where a cell counted from the world's origin is kept: the same place for as long as it is on the grid. */
    private int index(int x, int z) {
        return Math.floorMod(z, width) * width + Math.floorMod(x, width);
    }

    private void moveTo(int x, int z) {
        int dx = x - cornerX;
        int dz = z - cornerZ;
        grid.moveBy(dx, dz);
        cornerX = x;
        cornerZ = z;
        // the columns that are new, then what is left of the new rows
        int newX = Math.min(width, Math.abs(dx));
        int newZ = Math.min(width, Math.abs(dz));
        int x0 = dx > 0 ? x + width - newX : x;
        int z0 = dz > 0 ? z + width - newZ : z;
        fillIn(x0, z, x0 + newX, z + width);
        int restX = dx > 0 ? x : x + newX;
        fillIn(restX, z0, restX + width - newX, z0 + newZ);
    }

    /** Works out an area that has just come onto the grid. */
    private void fillIn(int x0, int z0, int x1, int z1) {
        if (x0 >= x1 || z0 >= z1) {
            return;
        }
        for (int z = z0; z < z1; z++) {
            for (int x = x0; x < x1; x++) {
                int i = index(x, z);
                floor[i] = false;
                shut[i] = 0;
            }
        }
        for (int i = 0; i < floors.size(); i++) {
            if (floors.get(i).marked) {
                lay(floors.get(i), true, x0, z0, x1, z1);
            }
        }
        for (int i = 0; i < solids.size(); i++) {
            if (solids.get(i).closes) {
                count(solids.get(i), 1, x0, z0, x1, z1);
            }
        }
        apply(x0, z0, x1, z1);
    }

    /** Writes the cells of an area, counted from the world's origin and ends excluded, into the grid. */
    private void apply(int x0, int z0, int x1, int z1) {
        int toX = Math.min(cornerX + width, x1);
        int toZ = Math.min(cornerZ + width, z1);
        for (int z = Math.max(cornerZ, z0); z < toZ; z++) {
            for (int x = Math.max(cornerX, x0); x < toX; x++) {
                int i = index(x, z);
                grid.setWalkable(x - cornerX, z - cornerZ, floor[i] && shut[i] == 0);
            }
        }
    }
}
