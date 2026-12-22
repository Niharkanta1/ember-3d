package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelLoading;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.tiles.TileMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A dungeon in a world, or on its way there (F3-111); from {@link DungeonBuilder#begin}. Call {@link #step} until it
 * says true, then build the navmesh from {@link #tiles} and {@link #levels} ({@code NavLevelInput.add}).
 *
 * <p>A prefab in a doorway has a {@link Door} component that says its lock. Opening doors and taking keys is the
 * game's.
 */
@PublicApi
public final class DungeonBuild {

    private final World world;
    private final DungeonLayout layout;
    private final TileMap tiles;
    private final PrefabLibrary prefabs;
    private final LootRoller loot;
    private final LevelLoader loader;
    private final Matrix4 placement = new Matrix4();
    private final Quaternion turn = new Quaternion();
    private final Vector3 at = new Vector3();
    /** What {@link #unload} destroys: all but the tiles and what belongs to {@link #levels}. */
    private final IntArray entities = new IntArray();
    /** Everything that was made, and the storey of each. */
    private final IntArray made = new IntArray();
    private final IntArray storeys = new IntArray();
    private final List<Level> levels = new ArrayList<>();
    private final int[] doors;
    private final int[] keys;
    private final int[] contents;
    private LevelLoading loading;
    private boolean placed;
    private boolean tiled;
    private int room;
    private int next;
    private boolean done;
    private boolean gone;

    DungeonBuild(World world, DungeonLayout layout, TileMap tiles, Assets assets, PrefabLibrary prefabs,
            LootRoller loot,
            Matrix4 placement) {
        this.world = world;
        this.layout = layout;
        this.tiles = tiles;
        this.prefabs = prefabs;
        this.loot = loot;
        loader = new LevelLoader(assets, prefabs);
        if (placement != null) {
            this.placement.set(placement);
        }
        this.placement.getRotation(turn);
        doors = none(layout.doors().size());
        keys = none(layout.keys().size());
        contents = none(layout.contents().size());
    }

    private static int[] none(int size) {
        int[] out = new int[size];
        Arrays.fill(out, World.NONE);
        return out;
    }

    /**
     * Makes the next entities: at least one thing each call, and more until the deadline.
     *
     * @param deadline the {@link System#nanoTime()} after which nothing more is begun; {@link Long#MAX_VALUE} for all
     * @return whether the dungeon is complete
     * @throws RuntimeException if a room made by hand or a prefab cannot be made, with everything made so far destroyed
     * @throws IllegalStateException after {@link #unload}
     */
    public boolean step(long deadline) {
        if (gone) {
            throw new IllegalStateException("This dungeon is unloaded");
        }
        try {
            while (!done) {
                part(deadline);
                if (!done && deadline != Long.MAX_VALUE && System.nanoTime() - deadline >= 0L) {
                    return false;
                }
            }
        } catch (RuntimeException e) {
            unload();
            throw e;
        }
        return true;
    }

    private void part(long deadline) {
        if (!placed) {
            placed = true;
            tiles.place(world, prefabs.registry(), prefabs, (entity, name) -> {
                world.setName(entity, "tiles " + name);
                made(entity, Integer.parseInt(name.substring(0, name.indexOf(' '))));
                world.add(entity, new LevelNode(layout.rules().source(), "tiles " + name, "{}"));
            });
        } else if (!tiled) {
            tiled = !tiles.update(deadline);
        } else if (room < layout.rooms().size()) {
            module(deadline);
        } else {
            int at = next++;
            if (at < doors.length) {
                door(at);
            } else if (at < doors.length + keys.length) {
                key(at - doors.length);
            } else if (at < doors.length + keys.length + contents.length) {
                content(at - doors.length - keys.length);
            } else {
                done = true;
            }
        }
    }

    private void module(long deadline) {
        DungeonLayout.Room r = layout.room(room);
        if (r.module() == null) {
            room++;
            return;
        }
        float cell = tiles.cellSize();
        if (loading == null) {
            Matrix4 pose = RoomGrid.placement(r.moduleX(), r.moduleZ(), r.turns(), cell, new Matrix4());
            pose.val[Matrix4.M03] += cell / 2f;   // a room's origin is the middle of its first cell
            pose.val[Matrix4.M13] += r.storey() * tiles.storeyHeight();
            pose.val[Matrix4.M23] += cell / 2f;
            loading = loader.begin(world, r.module().asset(), pose.mulLeft(placement));
        }
        int before = entities.size;
        boolean loaded = loading.step(deadline, entities);
        for (int i = before; i < entities.size; i++) {
            made(entities.get(i), r.storey());
        }
        if (loaded) {
            levels.add(loading.level());
            loading = null;
            room++;
        }
    }

    private void door(int index) {
        DungeonLayout.Door d = layout.doors().get(index);
        String prefab = d.lock() == null ? layout.rules().door() : layout.rules().locked();
        if (prefab == null) {
            return;
        }
        float half = tiles.cellSize() / 2f;
        cell(d.x(), d.z(), d.storey(), at);
        Vector3 out = new Vector3(RoomGrid.stepX(d.side()) * half, 0f, RoomGrid.stepZ(d.side()) * half);
        turn.transform(out);
        doors[index] = spawn(prefab, at.add(out), d.side(), d.storey(), "door " + index);
        Door door = world.get(doors[index], Door.class);
        if (door == null) {
            door = world.add(doors[index], new Door());
        }
        door.lock = d.lock();
        door.baseY = at.y;
    }

    private void key(int index) {
        DungeonLayout.Key key = layout.keys().get(index);
        if (layout.rules().key() == null) {
            return;
        }
        cell(key.x(), key.z(), layout.room(key.room()).storey(), at);
        keys[index] = spawn(layout.rules().key(), at, 0, layout.room(key.room()).storey(), "key " + index);
    }

    private void content(int index) {
        DungeonLayout.Content c = layout.contents().get(index);
        String prefab = c.prefab() != null ? c.prefab() : loot.roll(c.loot(), c.seed());
        if (prefab == null) {
            return;
        }
        cell(c.x(), c.z(), layout.room(c.room()).storey(), at);
        contents[index] = spawn(prefab, at, c.turns(), layout.room(c.room()).storey(), "content " + index);
    }

    private int spawn(String prefab, Vector3 where, int turns, int storey, String name) {
        int entity = prefabs.spawn(world, prefab, where.x, where.y, where.z);
        entities.add(entity);
        made(entity, storey);
        world.setName(entity, name);
        Transform t = world.get(entity, Transform.class);
        if (t != null) {
            t.rotation.mulLeft(new Quaternion(Vector3.Y, turns * 90f)).mulLeft(turn);
            t.skipInterpolation();
        }
        return entity;
    }

    private void made(int entity, int storey) {
        made.add(entity);
        storeys.add(storey);
    }

    // ---- What is there ----

    public DungeonLayout layout() {
        return layout;
    }

    /** The first room with that role, or -1. */
    public int room(String role) {
        return layout.room(role);
    }

    /** The place in the world of the middle of a room's floor. */
    public Vector3 middle(int room, Vector3 out) {
        DungeonLayout.Room r = layout.room(room);
        return cell(r.middleX(), r.middleZ(), r.storey(), out);
    }

    /** The place in the world of the middle of a cell's floor. */
    public Vector3 cell(int x, int z, int storey, Vector3 out) {
        return tiles.centre(x, z, storey, out);
    }

    /** The dungeon's floors and walls, except those of rooms made by hand. */
    public TileMap tiles() {
        return tiles;
    }

    /** The rooms made by hand that are loaded, in the order of the layout's rooms. */
    public List<Level> levels() {
        return List.copyOf(levels);
    }

    /** The prefab in a doorway of the layout, or {@link World#NONE}. */
    public int door(DungeonLayout.Door door) {
        return doors[door.index()];
    }

    /** The key's prefab by its place in {@link DungeonLayout#keys}, or {@link World#NONE}. */
    public int keyEntity(int index) {
        return keys[index];
    }

    /** The prefab by its place in {@link DungeonLayout#contents}, or {@link World#NONE}. */
    public int contentEntity(int index) {
        return contents[index];
    }

    /**
     * Adds what was made for a storey, its floor and walls included, so that a game can hide what is over the player.
     * Things that walk are there with the storey they began on.
     */
    public IntArray entities(int storey, IntArray out) {
        for (int i = 0; i < made.size; i++) {
            if (storeys.get(i) == storey && world.isAlive(made.get(i))) {
                out.add(made.get(i));
            }
        }
        return out;
    }

    /** Takes everything out of the world, also a dungeon that is not complete. */
    public void unload() {
        if (gone) {
            return;
        }
        gone = true;
        for (Level level : levels) {
            level.unload();
        }
        for (int i = 0; i < entities.size; i++) {
            world.destroy(entities.get(i));
        }
        entities.clear();
        tiles.release();
    }
}
