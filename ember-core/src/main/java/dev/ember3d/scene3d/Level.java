package dev.ember3d.scene3d;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.shapes.LevelShape;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.tiles.TileMap;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The entities one {@link LevelLoader#load} call created (F3-021). Entities belong to the world: destroying the world
 * destroys them; {@link #unload()} destroys only this level's.
 */
@PublicApi
public final class Level {

    private final World world;
    private final String asset;
    private final String environment;
    private final IntArray entities;
    private final List<LevelNode> markers;
    private final ObjectIntMap<String> byNode;
    private final Map<String, String> parents;   // of map objects, by name
    private final Map<String, TileMap> tiles;
    private final Terrain terrain;
    private final ShapeModels shapes;   // null without any
    private final List<String> problems;
    /** How many entities {@link #unload(long)} has been through. */
    private int gone;

    Level(World world, String asset, String environment, IntArray entities, List<LevelNode> markers,
            ObjectIntMap<String> byNode, Map<String, String> parents, Map<String, TileMap> tiles,
            Terrain terrain, ShapeModels shapes, List<String> problems) {
        this.world = world;
        this.asset = asset;
        this.environment = environment;
        this.entities = entities;
        this.markers = markers;
        this.byNode = byNode;
        this.parents = parents;
        this.tiles = tiles;
        this.terrain = terrain;
        this.shapes = shapes;
        this.problems = List.copyOf(problems);
        for (LevelNode marker : markers) {
            marker.owner = this;
        }
    }

    /**
     * The level whose load made the entity (F3-063), or null: with {@link #find} an entity finds its neighbours by name
     * also when the level was loaded several times. Null for entities made by code or by a prefab's spawn.
     */
    public static Level of(World world, int entity) {
        LevelNode marker = world.isAlive(entity) ? world.get(entity, LevelNode.class) : null;
        return marker == null ? null : marker.owner;
    }

    /** The world its entities are in. */
    public World world() {
        return world;
    }

    /** The manifest ID of the level: its model asset, or its map (F3-057). */
    public String asset() {
        return asset;
    }

    /**
     * The asset ID of the environment the level names (F3-072), for {@code renderer.environment().show(...)}: the key
     * {@code environment} of its map, or that property of a node; null when it names none. Loading shows nothing.
     */
    public String environment() {
        return environment;
    }

    /** The created entities in the file's order (parents before children). Do not change the array. */
    public IntArray entities() {
        return entities;
    }

    /** The entity made from the node or map object with this name, or {@link World#NONE}; destroyed entities are NONE. */
    public int find(String nodeName) {
        int entity = byNode.get(Objects.requireNonNull(nodeName, "nodeName"), World.NONE);
        if (entity == World.NONE) {
            return World.NONE;
        }
        return mine(indexOf(entity)) ? entity : World.NONE;
    }

    /** Adds the level's live spawn points with this tag to {@code out}, in node order, and returns it. */
    public IntArray spawnPoints(String tag, IntArray out) {
        Objects.requireNonNull(out, "out");
        for (int i = 0; i < entities.size; i++) {
            if (!mine(i)) {
                continue;
            }
            SpawnPoint point = world.get(entities.get(i), SpawnPoint.class);
            if (point != null && Objects.equals(point.tag, tag)) {
                out.add(entities.get(i));
            }
        }
        return out;
    }

    /**
     * Adds the live entities of the map objects whose {@code parent} this entity's object was (F3-104),
     * attached or not, in the order they were made, and returns {@code out}. Goes through the
     * whole level; not for every frame.
     */
    public IntArray children(int entity, IntArray out) {
        Objects.requireNonNull(out, "out");
        int index = parents.isEmpty() ? -1 : indexOf(entity);
        if (mine(index)) {
            String name = markers.get(index).node;
            for (int i = 0; i < entities.size; i++) {
                if (name.equals(parents.get(markers.get(i).node)) && mine(i)) {
                    out.add(entities.get(i));
                }
            }
        }
        return out;
    }

    /** The simple solid that a live entity of this level is (F3-170), or null. */
    public LevelShape shape(int entity) {
        return shapes != null && mine(indexOf(entity)) ? shapes.shape(entity) : null;
    }

    /** Whether the level has a shape there that stops nothing ({@code "collider": "none"}). */
    public boolean isAir(int entity) {
        return shape(entity) != null && shapes.isAir(entity);
    }

    /** The terrain of the map (F3-113), or null if it has none. */
    public Terrain terrain() {
        return terrain;
    }

    /** The tile maps of the map (F3-109), in file order. */
    public Collection<TileMap> tileMaps() {
        return Collections.unmodifiableCollection(tiles.values());
    }

    /** The tile map with this name, which is its asset ID where the map gives it none; null if there is none. */
    public TileMap tiles(String name) {
        return tiles.get(name);
    }

    /** Problems with nodes that were skipped when the loader was not strict; empty otherwise. */
    public List<String> problems() {
        return problems;
    }

    /**
     * Unloads the level over several frames (F3-183): destroys entities until the deadline, a few at least. Call it
     * until it returns true, and do not use the level after the first call.
     *
     * @param deadline the {@link System#nanoTime()} after which it stops
     * @return whether all of it is gone
     */
    public boolean unload(long deadline) {
        while (gone < entities.size) {
            if (mine(gone)) {
                world.destroy(entities.get(gone));
            }
            if (++gone % 8 == 0 && System.nanoTime() - deadline >= 0L) {
                return false;
            }
        }
        unload();
        return true;
    }

    /** Destroys the level's entities that are still alive. */
    public void unload() {
        tiles.values().forEach(TileMap::release);
        if (terrain != null) {
            terrain.release();
        }
        for (int i = 0; i < entities.size; i++) {
            if (mine(i)) {
                world.destroy(entities.get(i));
            }
        }
        if (shapes != null) {
            shapes.release();
        }
        for (LevelNode marker : markers) {
            marker.owner = null;
        }
        gone = 0;
        entities.clear();
        byNode.clear();
    }

    private int indexOf(int entity) {
        return entities.indexOf(entity);
    }

    /** Whether the entity at index i is alive and still the one this level made (IDs are reused). */
    private boolean mine(int i) {
        if (i < 0 || i >= entities.size) {
            return false;
        }
        int entity = entities.get(i);
        return world.isAlive(entity) && world.get(entity, LevelNode.class) == markers.get(i);
    }
}
