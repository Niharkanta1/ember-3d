package dev.ember3d.demo.levels;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.nav.NavInput;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshBytes;
import dev.ember3d.nav.NavMeshSettings;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.tiles.TileMap;

/**
 * A map from the editor. Its objects say what they are by properties: {@code lock}, {@code key}, {@code switch},
 * {@code goal}, {@code monitor}, and {@code role} for the rooms of a dungeon that was turned into a map.
 */
final class MapPlay extends LevelPlay {

    private static final String BAKE = "nav.bake";

    final Level level;
    /** The monitor and what it looks from and at; {@link World#NONE} without one. */
    int monitor = World.NONE;
    int camera = World.NONE;
    int looksAt = World.NONE;
    private final Terrain terrain;
    private final TileMap tiles;
    private final Vector3[] round;
    private final BoundingBox bounds = new BoundingBox();
    private final IntArray storeyOf = new IntArray();

    MapPlay(World world, Assets assets, PrefabLibrary prefabs, EventBus events, String map) {
        super(world, assets, prefabs, events, settings(assets, map));
        level = new LevelLoader(assets, prefabs).load(world, map);
        terrain = level.terrain();
        tiles = level.tileMaps().isEmpty() ? null : level.tileMaps().iterator().next();
        IntArray some = level.spawnPoints("player", new IntArray());
        if (some.size == 0) {
            throw new IllegalArgumentException(map + " has no spawn point \"player\"");
        }
        start.set(at(some.first()));
        goal.set(0f, -1000f, 0f);
        IntArray rooms = new IntArray();
        IntArray all = level.entities();
        for (int i = 0; i < all.size; i++) {
            read(all.get(i), rooms);
        }
        some.clear();
        level.spawnPoints("round", some);
        some = some.size == 0 ? rooms : some;
        round = new Vector3[Math.max(1, some.size)];
        round[0] = new Vector3(start);   // a map without a round: guards keep the start
        for (int i = 0; i < some.size; i++) {
            round[i] = new Vector3(at(some.get(i)));
        }
        String baked = "nav." + map.substring(map.indexOf('.') + 1);
        NavInput input = new NavInput();
        source.add(level, input);
        source.setTiling(settings, null);
        input.bounds(bounds);
        NavMesh read = assets.contains(baked) ? NavMeshBytes.readBaked(assets.get(baked, byte[].class), settings, input)
                : null;
        if (read != null) {
            mesh = read;
            this.baked = true;
        }
    }

    /** Those that the editor's Navigation panel baked with, so that the mesh fits. */
    private static NavMeshSettings settings(Assets assets, String map) {
        JsonValue meshes = assets.contains(BAKE) ? assets.get(BAKE, JsonValue.class).get("meshes") : null;
        for (JsonValue v = meshes == null ? null : meshes.child; v != null; v = v.next) {
            String level = v.getString("level", "");
            if (level.equals(map) || level.equals("maps/" + map.substring(map.indexOf('.') + 1) + ".map.json")) {
                return NavMeshSettings.read(v.get("settings"));
            }
        }
        return walker();
    }

    private void read(int entity, IntArray rooms) {
        if (world.has(entity, Brain.class)) {
            guards.add(entity);
        }
        LevelNode node = world.get(entity, LevelNode.class);
        JsonValue words = node == null || node.properties == null ? null : new JsonReader().parse(node.properties);
        if (words == null || !words.isObject()) {
            return;
        }
        if (words.has("lock")) {
            locks.addGate(entity, words.getString("lock"));
        } else if (words.has("key")) {
            locks.addKey(entity, words.getString("key"));
        } else if (words.has("switch")) {
            locks.addSwitch(entity, words.getString("switch"), words.getString("told", "It clicks"));
        } else if (words.has("goal")) {
            goal.set(at(entity));
            goalTold = words.getString("goal");
        } else if (words.has("monitor")) {
            monitor = entity;
            camera = level.find(words.getString("monitor"));
        }
        if (words.has("looks")) {
            looksAt = level.find(words.getString("looks"));
        }
        String role = words.getString("role", "");
        if (role.equals("boss")) {
            goal.set(at(entity));
            goalTold = "You have found the boss's room";
        } else if (role.equals("normal")) {
            rooms.add(entity);
        }
    }

    @Override
    protected boolean build(long deadline) {
        BoundingBox all = new BoundingBox(bounds);
        stream(all, Math.max(all.getWidth(), all.getDepth()));
        return true;
    }

    /** Whether the map has a landscape with plants. */
    boolean hasLand() {
        return terrain != null;
    }

    @Override
    protected Vector3[] round() {
        return round;
    }

    @Override
    TileMap tiles() {
        return tiles;
    }

    @Override
    void showUpTo(int storey) {
        if (tiles == null) {
            return;   // without tiles there are no storeys
        }
        IntArray all = level.entities();
        for (int i = 0; i < all.size; i++) {
            int each = all.get(i);
            if (i == storeyOf.size) {   // the storeys that things begin on; more tiles may come later
                storeyOf.add(storeyOf(each));
            }
            if (storeyOf.get(i) != Integer.MIN_VALUE) {
                show(each, storeyOf.get(i) <= storey);
            }
        }
        for (int i = 0; i < guards.size; i++) {
            show(guards.get(i), world.isAlive(guards.get(i)) && tiles.storey(at(guards.get(i)).y + 0.5f) <= storey);
        }
    }

    private int storeyOf(int entity) {
        String name = world.name(entity);
        Transform t = world.get(entity, Transform.class);
        if (t == null || guards.contains(entity) || terrain != null) {
            return Integer.MIN_VALUE;
        }
        String[] parts = name == null ? new String[0] : name.split(" ");   // tiles: the map's name, the storey, where
        return parts.length > 2 && parts[1].matches("-?[0-9]+") ? Integer.parseInt(parts[1])
                : tiles.storey(t.position.y + 0.1f);
    }
}
