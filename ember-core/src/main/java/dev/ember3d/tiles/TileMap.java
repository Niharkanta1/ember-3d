package dev.ember3d.tiles;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelCopy;
import dev.ember3d.collision.Collider;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.data.SolidParts;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * Floors, walls and blocks painted on a grid (F3-109). A map names its tile maps, and loading it draws them and makes
 * them solid, so most games need no call; {@code level.tiles("house")} finds one to ask or to change:
 *
 * <pre>{@code
 * TileMap house = level.tiles("house");
 * int x = house.cellX(hit.x, hit.z);
 * int z = house.cellZ(hit.x, hit.z);
 * house.setWall(x, z, TileSide.PLUS_X, 0, 0);          // the wall is gone after the next update
 * house.update(System.nanoTime() + 2_000_000L);        // every frame
 * }</pre>
 *
 * <p>Cells are whole numbers and may be below 0; cell (0, 0) lies between the map's origin and one cell along its +X
 * and +Z. Storey 0 stands on the origin's height. Groups are the numbers {@link #group} gives for the names in the tile
 * set, 0 for nothing. Cells are drawn by chunks of 16 x 16 and one storey, each a draw call for each material.
 *
 * <p>Solid are, where the tile set does not say otherwise: a box under each floor, and one for each wall and block,
 * joined where they touch. Walls and blocks get a {@link Collider}; with {@code ember-physics}, everything is one
 * static body a chunk. Pieces with the collider {@code mesh}, such as stairs and doors, are solid for physics and navmeshes
 * only. Render thread.
 */
@PublicApi
public final class TileMap {

    /** What a chunk has become. */
    private static final class Built {
        int entity = World.NONE;
        final IntArray colliders = new IntArray();
        String model;
        TileSolids solids;
        int version;
        /** What pieces with a prefab have spawned, by place (layer * 256 + cell); or null. */
        IntMap<Spawned> spawned;
    }

    private record Spawned(String prefab, int turn, int entity) {
    }

    /** Is told each entity a placed map makes, with a name for it that no other of the map has. */
    @FunctionalInterface
    @PublicApi
    public interface Made {
        void made(int entity, String name);
    }

    /** Takes the solid parts of {@link #solids}. */
    @FunctionalInterface
    @PublicApi
    public interface Visitor {
        /**
         * @param nav what the parts are to a navmesh, as the tile set says: {@code "walk"}, {@code "block"}, ...
         * @param pose turns them into the world; valid during the call
         */
        void solid(String nav, SolidParts parts, Matrix4 pose);
    }

    private final Assets assets;
    private final String id;
    private final TileSet set;
    private final TileGrid grid;
    private final TileRules rules;
    private final Vector3 origin = new Vector3();
    private final Quaternion rotation = new Quaternion();
    /** The cosine and sine of the turn. */
    private final float cos;
    private final float sin;
    private final List<TileGrid.Chunk> dirty = new ArrayList<>();
    private final Matrix4 pose = new Matrix4();
    private final Vector3 point = new Vector3();
    private World world;
    /** Null while it is not placed. */
    private TileSystem system;
    private ComponentRegistry registry;
    /** Null: pieces spawn nothing. */
    private PrefabLibrary prefabs;
    private Made made = (entity, name) -> { };
    private int reloads;
    private int models;

    private TileMap(Assets assets, String id, TileMapFile file, Matrix4 pose) {
        this.assets = assets;
        this.id = id;
        set = file.set;
        grid = file.grid;
        rules = new TileRules(set, grid);
        cos = pose == null ? 1f : pose.val[Matrix4.M00];
        sin = pose == null ? 0f : pose.val[Matrix4.M02];
        if (pose != null) {
            pose.getTranslation(origin);
            pose.getRotation(rotation);
        }
        reloads = assets.generation();
    }

    /**
     * Reads a tile map without placing it, for tools; the level loader does it for a map's own.
     *
     * @param pose where it stands: moved and turned about the upright, not tilted or scaled; null for the origin
     * @return the map, or null with the reasons added to {@code problems}
     */
    public static TileMap read(Assets assets, String id, Matrix4 pose, List<String> problems) {
        return read(assets, id, null, null, pose, problems);
    }

    /**
     * The same from JSON in place of the files, for an editor that shows changes before they are saved.
     *
     * @param map what the tile map's file would say, or null for the asset {@code id}
     * @param set what its tile set's file would say, or null for the asset the map names
     */
    public static TileMap read(Assets assets, String id, JsonValue map, JsonValue set, Matrix4 pose,
            List<String> problems) {
        Objects.requireNonNull(assets, "assets");
        Objects.requireNonNull(id, "id");
        if (pose != null) {
            float[] v = pose.val;
            float length = v[Matrix4.M00] * v[Matrix4.M00] + v[Matrix4.M02] * v[Matrix4.M02];
            if (Math.abs(length - 1f) > 1e-3f || Math.abs(v[Matrix4.M11] - 1f) > 1e-3f || pose.det3x3() < 0f) {
                problems.add("tile map '" + id + "': can be moved and turned about the upright, not tilted or scaled");
                return null;
            }
        }
        TileMapFile file = TileMapFile.read(assets, id, map, set, problems);
        return file == null ? null : new TileMap(assets, id, file, pose);
    }

    /** The asset ID of the file. */
    public String asset() {
        return id;
    }

    /** The number of a group of the tile set, or 0 if it has none of this name. */
    public int group(String name) {
        return set.number(name);
    }

    /** The name of a group; null for 0. */
    public String groupName(int group) {
        return group == 0 ? null : set.group(group).name;
    }

    /**
     * How many cells a piece reaches from its own towards -Z at turn 0, such as the length of stairs; 0 if the group
     * has no piece of this name.
     */
    public int pieceDepth(int group, String piece) {
        TileSet.Piece found = group == 0 ? null : set.group(group).named(piece);
        return found == null ? 0 : found.cellsZ;
    }

    /** The floor or block of a cell, 0 for none. */
    public int floor(int x, int z, int storey) {
        return grid.get(TileGrid.CELLS, x, z, storey);
    }

    /**
     * Paints a cell with a floor or block, 0 for nothing. It shows after the next {@link #update}.
     *
     * @throws IllegalArgumentException if the group is a wall or none of the set's
     */
    public void setFloor(int x, int z, int storey, int group) {
        check(group, false);
        grid.set(TileGrid.CELLS, x, z, storey, group);
    }

    /** The wall on a side of a cell, 0 for none; the neighbour's opposite side is the same wall. */
    public int wall(int x, int z, TileSide side, int storey) {
        return grid.get(layer(side), x + (side == TileSide.PLUS_X ? 1 : 0), z + (side == TileSide.PLUS_Z ? 1 : 0),
                storey);
    }

    /**
     * Puts up a wall on a side of a cell, 0 to take it away. It shows after the next {@link #update}.
     *
     * @throws IllegalArgumentException if the group is no wall or none of the set's
     */
    public void setWall(int x, int z, TileSide side, int storey, int group) {
        check(group, true);
        grid.set(layer(side), x + (side == TileSide.PLUS_X ? 1 : 0), z + (side == TileSide.PLUS_Z ? 1 : 0), storey,
                group);
    }

    /**
     * Sets a piece by its name in place of the one the rules choose, such as a door; it stays when neighbours change
     * and goes when its place is painted again. It shows after the next {@link #update}.
     *
     * @param side of the cell for a piece of a wall, or null for the cell's own
     * @param turn quarter turns
     * @throws IllegalArgumentException if nothing is painted there, or its group has no piece of this name
     */
    public void setPiece(int x, int z, TileSide side, int storey, String piece, int turn) {
        int layer = side == null ? TileGrid.CELLS : layer(side);
        int cellX = x + (side == TileSide.PLUS_X ? 1 : 0);
        int cellZ = z + (side == TileSide.PLUS_Z ? 1 : 0);
        int group = grid.get(layer, cellX, cellZ, storey);
        TileSet.Piece found = group == 0 ? null : set.group(group).named(piece);
        if (found == null) {
            throw new IllegalArgumentException(group == 0 ? "Nothing is painted at " + x + ", " + z + ", storey "
                    + storey : "The group \"" + groupName(group) + "\" has no piece \"" + piece + "\"");
        }
        grid.fix(layer, cellX, cellZ, storey, set.group(group).pieces.indexOf(found), turn & 3);
    }

    /** The prefabs its painted pieces spawn, such as doors. */
    public Set<String> prefabs() {
        Set<String> out = new TreeSet<>();
        for (TileGrid.Chunk chunk : grid.chunks.values()) {
            each(chunk, (layer, at) -> {
                if (rules.piece.prefab != null) {
                    out.add(rules.piece.prefab);
                }
            });
        }
        return out;
    }

    private static int layer(TileSide side) {
        return side == TileSide.PLUS_Z || side == TileSide.MINUS_Z ? TileGrid.WALLS_X : TileGrid.WALLS_Z;
    }

    private void check(int group, boolean wall) {
        if (group < 0 || group > set.groups.size()) {
            throw new IllegalArgumentException("The tile set '" + set.id + "' has the groups 1 to " + set.groups.size()
                    + " (was " + group + ")");
        }
        if (group != 0 && (set.group(group).kind == TileSet.Kind.WALL) != wall) {
            throw new IllegalArgumentException("The group \"" + set.group(group).name + "\" is "
                    + (wall ? "no wall" : "a wall; use setWall"));
        }
    }

    /** The cell over or under a place in the world, with {@link #cellZ}; both numbers, as maps can be turned. */
    public int cellX(float worldX, float worldZ) {
        float dx = worldX - origin.x;
        float dz = worldZ - origin.z;
        return (int) Math.floor((dx * cos - dz * sin) / set.cell);
    }

    public int cellZ(float worldX, float worldZ) {
        float dx = worldX - origin.x;
        float dz = worldZ - origin.z;
        return (int) Math.floor((dx * sin + dz * cos) / set.cell);
    }

    /** The storey a height is in. Feet on a floor may be a hair under it: add a little. */
    public int storey(float worldY) {
        return (int) Math.floor((worldY - origin.y) / set.storey);
    }

    /** The middle of a cell's floor in the world. */
    public Vector3 centre(int x, int z, int storey, Vector3 out) {
        return toWorld((x + 0.5f) * set.cell, storey * set.storey, (z + 0.5f) * set.cell, out);
    }

    /** The side of a cell in metres. */
    public float cellSize() {
        return set.cell;
    }

    /** The height of a storey in metres. */
    public float storeyHeight() {
        return set.storey;
    }

    private Vector3 toWorld(float x, float y, float z, Vector3 out) {
        return out.set(origin.x + x * cos + z * sin, origin.y + y, origin.z - x * sin + z * cos);
    }

    /**
     * Places the map in a world. Its entities come with {@link #update}: a chunk each time, or all with
     * {@code update(Long.MAX_VALUE)}. The level loader calls it for the maps a map names.
     *
     * @param registry of the game, whose level words make the chunks solid for other modules; or null
     * @param made is told every entity made, now and later; or null
     * @throws IllegalStateException if it is placed already
     */
    public void place(World world, ComponentRegistry registry, Made made) {
        place(world, registry, null, made);
    }

    /**
     * The same with the prefabs of pieces that have one: each is spawned where its piece stands, turned as it is, and
     * lives until another piece takes the place.
     */
    public void place(World world, ComponentRegistry registry, PrefabLibrary prefabs, Made made) {
        if (this.world != null) {
            throw new IllegalStateException("The tile map '" + id + "' is placed already");
        }
        this.world = Objects.requireNonNull(world, "world");
        this.registry = registry;
        this.prefabs = prefabs;
        this.made = made == null ? this.made : made;
        system = TileSystem.of(world);
        system.maps.add(this);
    }

    /** How many chunks {@link #update} has still to make or change. */
    public int waiting() {
        collect();
        return dirty.size();
    }

    /**
     * Draws and makes solid what was painted since the last call: at least one chunk, and more until the deadline. A
     * chunk of full rooms takes about 3 ms on a phone (F3-109). Without changes it costs next to
     * nothing. Call it every frame if tiles are changed while playing.
     *
     * @param untilNanos the {@link System#nanoTime()} after which no further chunk is begun
     * @return whether chunks are left for the next call
     */
    public boolean update(long untilNanos) {
        if (world == null) {
            return false;
        }
        if (reloads != assets.generation()) {   // the pieces may look different
            reloads = assets.generation();
            for (TileGrid.Chunk chunk : grid.chunks.values()) {
                chunk.dirty = true;
            }
        }
        collect();
        if (dirty.isEmpty()) {
            return false;
        }
        do {
            build(dirty.remove(dirty.size() - 1));
        } while (!dirty.isEmpty() && (untilNanos == Long.MAX_VALUE || System.nanoTime() - untilNanos < 0L));
        return !dirty.isEmpty();
    }

    private void collect() {
        dirty.clear();
        Array<TileGrid.Chunk> all = all();
        for (int i = 0; i < all.size; i++) {
            if (all.get(i).dirty) {
                dirty.add(all.get(i));
            }
        }
    }

    private final Array<TileGrid.Chunk> chunks = new Array<>(true, 16);

    /** The chunks in the order they were painted; a map's own iterator would follow its hashes. */
    private Array<TileGrid.Chunk> all() {
        if (chunks.size != grid.chunks.size) {
            chunks.clear();
            for (TileGrid.Chunk chunk : grid.chunks.values()) {
                chunks.add(chunk);
            }
            chunks.sort((a, b) -> a.storey != b.storey ? b.storey - a.storey : a.z != b.z ? b.z - a.z : b.x - a.x);
        }
        return chunks;
    }

    private void build(TileGrid.Chunk chunk) {
        chunk.dirty = false;
        Built built = built(chunk);
        built.solids = new TileSolids(assets, set, chunk);
        built.version++;
        List<ModelCopy> copies = copies(chunk);
        for (int i = 0; i < built.colliders.size; i++) {
            world.destroy(built.colliders.get(i));
        }
        built.colliders.clear();
        String name = chunk.storey + " " + chunk.x + "," + chunk.z;
        if (built.entity == World.NONE || !world.isAlive(built.entity)) {
            if (copies.isEmpty() && built.solids.all.isEmpty()) {
                return;
            }
            built.entity = entity(0f, 0f, chunk);
            world.add(built.entity, new TileSystem.ChunkMark());
            made.made(built.entity, name);
        }
        String old = built.model;
        built.model = null;
        if (copies.isEmpty()) {
            world.remove(built.entity, Model.class);
        } else {
            String model;
            do {
                model = "tiles/" + id + "/" + models++;
            } while (assets.contains(model));
            assets.createModel(model, copies, set.material != null);
            built.model = model;
            Model drawn = new Model(model);
            drawn.material = set.material;
            world.remove(built.entity, Model.class);
            world.add(built.entity, drawn);
        }
        if (old != null) {
            assets.unload(old);
        }
        if (registry != null) {
            for (String word : registry.levelWords()) {
                registry.levelWord(word).applySolid(world, built.entity, built.solids.all);
            }
        }
        FloatArray planar = built.solids.planar;
        for (int i = 0; i < planar.size; i += 5) {
            int entity = entity(planar.get(i), planar.get(i + 1), chunk);
            Collider c = new Collider();
            c.shape = Collider.Shape.BOX;
            c.halfX = planar.get(i + 2);
            c.halfZ = planar.get(i + 3);
            c.minY = 0f;
            c.maxY = planar.get(i + 4);
            world.add(entity, c);
            built.colliders.add(entity);
            made.made(entity, name + " solid " + i / 5);
        }
        if (prefabs != null) {
            spawn(chunk, built, name);
        }
    }

    /** What is there already stays as it is: a door that was opened. */
    private void spawn(TileGrid.Chunk chunk, Built built, String name) {
        IntMap<Spawned> before = built.spawned;
        IntMap<Spawned> now = new IntMap<>();
        each(chunk, (layer, at) -> {
            String prefab = rules.piece.prefab;
            if (prefab == null) {
                return;
            }
            int place = layer << 8 | at;
            Spawned there = before == null ? null : before.get(place);
            if (there != null && there.prefab.equals(prefab) && there.turn == rules.turn) {
                now.put(place, before.remove(place));
                return;
            }
            TileSolids.pose(set.cell, layer, at & 15, at >> 4, rules.turn, Vector3.Zero, pose).getTranslation(point);
            toWorld(chunk.x * size() + point.x, chunk.storey * set.storey, chunk.z * size() + point.z, point);
            int entity = prefabs.spawn(world, prefab, point.x, point.y, point.z);
            Transform t = world.get(entity, Transform.class);
            if (t != null) {
                t.rotation.mulLeft(new Quaternion(Vector3.Y, rules.turn * 90f)).mulLeft(rotation);
                t.skipInterpolation();
            }
            now.put(place, new Spawned(prefab, rules.turn, entity));
            made.made(entity, name + " " + prefab + " " + (at & 15) + "," + (at >> 4) + " " + layer);
        });
        if (before != null) {
            for (Spawned gone : before.values()) {
                world.destroy(gone.entity);
            }
        }
        built.spawned = now.size == 0 ? null : now;
    }

    private static Built built(TileGrid.Chunk chunk) {
        if (chunk.built == null) {
            chunk.built = new Built();
        }
        return (Built) chunk.built;
    }

    private float size() {
        return TileGrid.SIZE * set.cell;
    }

    private int entity(float x, float z, TileGrid.Chunk chunk) {
        int entity = world.create();
        Transform t = new Transform();
        t.teleport(toWorld(chunk.x * size() + x, chunk.storey * set.storey, chunk.z * size() + z, point));
        t.rotation.set(rotation);
        t.skipInterpolation();
        world.add(entity, t);
        return entity;
    }

    private List<ModelCopy> copies(TileGrid.Chunk chunk) {
        List<ModelCopy> out = new ArrayList<>();
        each(chunk, (layer, at) -> out.add(new ModelCopy(rules.piece.model, TileSolids.pose(set.cell, layer, at & 15,
                at >> 4, rules.turn, rules.piece.offset, new Matrix4()))));
        return out;
    }

    private interface Place {
        /** {@code layer} 3 is a post; the piece is in {@link #rules}. */
        void piece(int layer, int at);
    }

    /** Asks the rules about each place of a chunk that has a piece. */
    private void each(TileGrid.Chunk chunk, Place visitor) {
        for (int layer = 0; layer < 4; layer++) {
            for (int at = 0; at < TileGrid.SIZE * TileGrid.SIZE; at++) {
                int x = chunk.x * TileGrid.SIZE + (at & 15);
                int z = chunk.z * TileGrid.SIZE + (at >> 4);
                if (layer == TileGrid.CELLS) {
                    rules.cell(x, z, chunk.storey);
                } else if (layer == 3) {
                    rules.post(x, z, chunk.storey);
                } else {
                    rules.wall(layer, x, z, chunk.storey);
                }
                if (rules.piece != null) {
                    visitor.piece(layer, at);
                }
            }
        }
    }

    /**
     * Visits what is solid of the chunks that touch a rectangle of the world, as the last {@link #update} made it; of a
     * map that is not placed, as it is painted. For navmeshes and tools.
     */
    public void solids(float minX, float minZ, float maxX, float maxZ, Visitor visitor) {
        Array<TileGrid.Chunk> all = all();
        for (int i = 0; i < all.size; i++) {
            TileGrid.Chunk chunk = all.get(i);
            Built built = built(chunk);
            if (!touches(chunk, minX, minZ, maxX, maxZ)) {
                continue;
            }
            if (world == null && (built.solids == null || chunk.dirty)) {
                built.solids = new TileSolids(assets, set, chunk);
                built.version++;
                chunk.dirty = false;
            }
            if (built.solids == null) {
                continue;
            }
            toWorld(chunk.x * size(), chunk.storey * set.storey, chunk.z * size(), point);
            pose.set(point, rotation);
            for (Map.Entry<String, SolidParts> parts : built.solids.byNav.entrySet()) {
                visitor.solid(parts.getKey(), parts.getValue(), pose);
            }
        }
    }

    /** A number that changes when {@link #solids} of this rectangle does. */
    public int version(float minX, float minZ, float maxX, float maxZ) {
        int sum = 0;
        Array<TileGrid.Chunk> all = all();
        for (int i = 0; i < all.size; i++) {
            TileGrid.Chunk chunk = all.get(i);
            if (chunk.built != null && touches(chunk, minX, minZ, maxX, maxZ)) {
                sum += ((Built) chunk.built).version;
            }
        }
        return sum;
    }

    private boolean touches(TileGrid.Chunk chunk, float minX, float minZ, float maxX, float maxZ) {
        float half = size() / 2f;
        toWorld(chunk.x * size() + half, 0f, chunk.z * size() + half, point);
        float reach = half * (Math.abs(cos) + Math.abs(sin)) + set.cell;   // walls and stairs may lean over
        return point.x + reach >= minX && point.x - reach <= maxX && point.z + reach >= minZ
                && point.z - reach <= maxZ;
    }

    /**
     * Takes the map's entities out of its world and releases its models; its cells stay readable. Also done when the
     * level is unloaded and when the scene ends.
     */
    public void release() {
        if (world == null) {
            return;
        }
        for (TileGrid.Chunk chunk : grid.chunks.values()) {
            if (!(chunk.built instanceof Built built)) {
                continue;
            }
            world.destroy(built.entity);
            for (int i = 0; i < built.colliders.size; i++) {
                world.destroy(built.colliders.get(i));
            }
            if (built.spawned != null) {
                for (Spawned each : built.spawned.values()) {
                    world.destroy(each.entity);
                }
            }
            if (built.model != null && assets.contains(built.model)) {   // else the assets are gone already
                assets.unload(built.model);
            }
            chunk.built = null;
            chunk.dirty = true;
        }
        system.maps.remove(this);
        system = null;
        world = null;
    }
}
