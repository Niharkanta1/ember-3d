package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.collision.Collider;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.devtools.internal.PrefabJson;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.TriggerZone;
import dev.ember3d.kit.travel.MapExit;
import dev.ember3d.kit.travel.MapExitSystem;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.SpawnPoint;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Where a map's exits can lead, and what is wrong with them (F3-126). Knows other maps as they are saved. */
final class Exits {

    /** The component's name in data. */
    static final String COMPONENT = "MapExit";

    /**
     * A spawn point of a map.
     *
     * @param object the map object it is, for selecting it; null when it is in the map's base
     */
    record Arrival(String tag, String object) {
    }

    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final ComponentRegistry registry;
    private final Map<String, List<Arrival>> arrivals = new HashMap<>();
    private int generation;

    Exits(Assets assets, PrefabLibrary prefabs) {
        this.assets = assets;
        this.prefabs = prefabs;
        this.registry = prefabs.registry();
    }

    /** The maps that are loaded; without them an exit can still name one of another asset group. */
    List<String> maps() {
        List<String> out = new ArrayList<>();
        for (String id : assets.ids()) {
            if (Editor.isMap(assets, id)) {
                out.add(id);
            }
        }
        return out;
    }

    /** The spawn points of a map, its base's too; none when it cannot be read. */
    List<Arrival> arrivals(String map) {
        if (generation != assets.generation()) {
            generation = assets.generation();
            arrivals.clear();
        }
        return arrivals.computeIfAbsent(map, this::read);
    }

    private List<Arrival> read(String map) {
        if (!Editor.isMap(assets, map)) {
            return List.of();
        }
        World world = new World(false);
        try {
            new LevelLoader(assets, prefabs).setStrict(false).load(world, map);
            return arrivals(world, map);
        } catch (RuntimeException e) {
            return List.of();   // the map's own problems name it
        } finally {
            world.clear();
        }
    }

    /** The spawn points of a map that was loaded into this world. */
    List<Arrival> arrivals(World world, String map) {
        List<Arrival> out = new ArrayList<>();
        IntArray entities = new IntArray();
        world.entities(entities);
        for (int i = 0; i < entities.size; i++) {
            SpawnPoint spawn = world.get(entities.get(i), SpawnPoint.class);
            if (spawn != null && spawn.tag != null) {
                LevelNode node = world.get(entities.get(i), LevelNode.class);
                out.add(new Arrival(spawn.tag, node != null && map.equals(node.level) ? node.node : null));
            }
        }
        return out;
    }

    /** Whether the game has what an exit needs. */
    static boolean canBeMade(Schema schema) {
        return schema.component(COMPONENT) != null && schema.component("TriggerZone") != null && body(schema) != null;
    }

    private static String body(Schema schema) {
        for (String name : List.of("RigidBody", "Collider")) {
            if (schema.component(name) != null && schema.component(name).field("trigger") != null) {
                return name;
            }
        }
        return null;
    }

    /** A new exit for the player, 2 m wide and high, standing on its place: its keys without name and position. */
    JsonValue make(String map, Schema schema) {
        List<Arrival> places = arrivals(map);
        String arrival = places.isEmpty() || places.stream().anyMatch(a -> a.tag().equals(MapExitSystem.PLAYER)) ? ""
                : places.get(0).tag();
        String zone = body(schema).equals("RigidBody")
                ? "\"RigidBody.halfExtents\": [1, 1, 0.2], \"RigidBody.offset\": [0, 1, 0], \"RigidBody.trigger\": true"
                : "\"Collider.shape\": \"BOX\", \"Collider.halfX\": 1, \"Collider.halfZ\": 0.2, "
                + "\"Collider.trigger\": true";
        JsonValue keys = new JsonReader().parse("{ \"set\": { " + zone + ", \"TriggerZone.tag\": \""
                + MapExitSystem.PLAYER + "\" } }");
        JsonValue set = keys.get("set");
        set.addChild(COMPONENT + ".map", new JsonValue(map));
        if (!arrival.isEmpty()) {
            set.addChild(COMPONENT + ".arrival", new JsonValue(arrival));
        }
        return keys;
    }

    /** What may be wrong with the exits of a map that was loaded into this world. The game runs all the same. */
    List<String> check(World world, String id) {
        List<String> out = new ArrayList<>();
        IntArray entities = new IntArray();
        world.entities(entities);
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            MapExit exit = world.get(entity, MapExit.class);
            if (exit != null) {
                String who = id + ", object \"" + name(world, entity) + "\": ";
                String target = problem(world, id, exit);
                if (target != null) {
                    out.add(who + target);
                }
                TriggerZone zone = world.get(entity, TriggerZone.class);
                if (zone == null) {
                    out.add(who + "the exit has no TriggerZone, so only code can open it");
                } else if (!isTrigger(world, entity)) {
                    out.add(who + "the exit's zone has no trigger: set trigger of its RigidBody or Collider");
                } else if (zone.tag.isEmpty() && zone.team < 0) {
                    out.add(who + "anything can set off the exit, a rolling barrel too: give its TriggerZone a tag or "
                            + "a team");
                }
            }
        }
        return out;
    }

    private String problem(World world, String id, MapExit exit) {
        String map = exit.map;
        if (map == null || map.isEmpty()) {
            return "the exit has no map to lead to";
        }
        if (!assets.contains(map)) {
            return "the exit leads to \"" + map + "\", which does not exist";
        }
        if (!map.equals(id) && !assets.isLoaded(map)) {
            return null;   // of another group: nothing is known of it
        }
        if (!map.equals(id) && !Editor.isMap(assets, map)) {
            return "the exit leads to \"" + map + "\", which is no map";
        }
        String tag = exit.arrival == null || exit.arrival.isEmpty() ? MapExitSystem.PLAYER : exit.arrival;
        List<Arrival> there = map.equals(id) ? arrivals(world, id) : arrivals(map);
        return there.stream().anyMatch(a -> a.tag().equals(tag)) ? null
                : "the exit leads to the spawn point \"" + tag + "\", which " + map + " does not have";
    }

    /** Physics' bodies are known by name only: this module does not depend on them. */
    private boolean isTrigger(World world, int entity) {
        List<Object> components = new ArrayList<>();
        world.components(entity, components);
        List<String> names = List.copyOf(registry.names());
        for (Object component : components) {
            if (component instanceof Collider collider && collider.trigger) {
                return true;
            }
            int index = registry.types().indexOf(component.getClass());
            if (index >= 0 && names.get(index).equals("RigidBody")) {
                JsonValue trigger = PrefabJson.fields(component, "RigidBody", registry).get("trigger");
                if (trigger != null && trigger.isBoolean() && trigger.asBoolean()) {
                    return true;
                }
            }
        }
        return false;
    }

    /** The map object's name, also for an entity of its prefab. */
    static String name(World world, int entity) {
        for (int e = entity; e != World.NONE; e = world.has(e, Transform.class) ? world.transforms().getParent(e)
                : World.NONE) {
            LevelNode node = world.get(e, LevelNode.class);
            if (node != null) {
                return node.node;
            }
        }
        return world.name(entity);
    }
}
