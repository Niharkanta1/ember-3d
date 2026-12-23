package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.Selectable;
import java.lang.reflect.Proxy;

/** A small economy for tests (F3-148): two kinds of building, workers and soldiers, and all systems. */
final class EconomyWorld {

    static final String BUILDINGS = """
            { "version": 1, "resources": ["wood", "gold"], "buildings": {
              "keep": { "prefab": "keep", "size": [4, 4], "makes": ["worker"], "stores": ["wood", "gold"], "room": 10 },
              "barracks": { "prefab": "house", "size": [3, 2], "price": { "wood": 60, "gold": 10 }, "seconds": 6,
                "needs": ["keep"], "makes": ["soldier", "worker"], "near": 14 },
              "store": { "prefab": "house", "size": [2, 2], "price": { "wood": 25 }, "seconds": 4,
                "stores": ["wood", "gold"], "limits": { "wood": 100 }, "room": 2 },
              "tower": { "prefab": "house", "price": { "gold": 5 }, "needs": ["barracks"] },
              "wall": { "prefab": "house", "price": { "wood": 2 }, "seconds": 1, "line": true } } }""";
    static final String UNITS = """
            { "version": 1, "units": {
              "worker": { "prefab": "worker", "price": { "wood": 15 }, "seconds": 2 },
              "soldier": { "prefab": "soldier", "price": { "gold": 9, "wood": 5 }, "seconds": 3, "room": 2 } } }""";

    final ObjectMap<String, String> files = new ObjectMap<>();
    final StrategyWorld w;
    final HealthSystem health;
    final PrefabLibrary prefabs;
    final StrategyTypes types;
    final Stocks stocks;
    final Buildings buildings;
    final GatherSystem gathering;
    final BuildSystem building;
    final ProductionSystem production;

    EconomyWorld() {
        this(BUILDINGS, UNITS);
        addSystems();
    }

    /** Without its systems, so that others can come first. */
    EconomyWorld(String buildingsJson, String unitsJson) {
        this(buildingsJson, unitsJson, 60);
    }

    EconomyWorld(String buildingsJson, String unitsJson, int size) {
        w = new StrategyWorld(size);
        health = new HealthSystem(w.world, w.events);
        stocks = new Stocks(w.events);
        files.put("keep", "{ version: 1, components: { Health: { max: 500 }, Selectable: { kind: keep } } }");
        files.put("house", "{ version: 1, components: { Health: { max: 100 }, Selectable: { kind: house } } }");
        files.put("worker", "{ version: 1, components: { Health: { max: 20 }, Selectable: {}, Unit: {}, "
                + "OrderQueue: {}, Gatherer: { seconds: 0.2 }, Builder: {} } }");
        files.put("soldier", "{ version: 1, components: { Health: { max: 40 }, Selectable: {}, Unit: {} } }");
        String house = "Health: { max: 100 }, Selectable: { kind: house, priority: 0 }";
        files.put("store", "{ version: 1, components: { " + house + " } }");
        files.put("hut", "{ version: 1, components: { " + house + ", Comfort: { places: 2 } } }");
        files.put("fire", "{ version: 1, components: { " + house
                + ", Comfort: { need: JOY, places: 6, perHour: 0.5 } } }");
        files.put("field", "{ version: 1, components: { " + house + ", Workplace: { recipe: wheat, until: 40 } } }");
        files.put("bakery", "{ version: 1, components: { " + house + ", Workplace: { recipe: bread, until: 40 } } }");
        files.put("mill", "{ version: 1, components: { " + house + ", Workplace: { recipe: plank } } }");
        files.put("colonist", "{ version: 1, components: { Health: { max: 20, destroyOnDeath: true }, "
                + "Selectable: {}, Unit: {}, Colonist: {} } }");
        String[][] stone = {{"keep", "1500"}, {"house", "300"}, {"barracks", "600"}, {"store", "300"}};
        for (String[] s : stone) {
            files.put("b." + s[0], "{ version: 1, components: { Health: { max: " + s[1] + ", destroyOnDeath: true }, "
                    + "Selectable: { kind: " + s[0] + ", radius: 1.6, priority: 0 }, Armour: { kind: stone }, "
                    + "Sight: { radius: 11 } } }");
        }
        files.put("b.tower", "{ version: 1, components: { Health: { max: 400, destroyOnDeath: true }, "
                + "Selectable: { kind: tower, radius: 1, priority: 0 }, Armour: { kind: stone }, "
                + "Sight: { radius: 13 }, UnitFighter: { weapon: arrow, damage: 9, range: 9, look: 10, every: 1.2, "
                + "shotSpeed: 16 } } }");
        String unit = "destroyOnDeath: true }, OrderQueue: {}, Sight: { radius: 11 }, ";
        files.put("u.worker", "{ version: 1, components: { Health: { max: 25, " + unit
                + "Selectable: { kind: worker }, Unit: { speed: 3.4 }, Armour: { kind: cloth }, "
                + "Gatherer: {}, Builder: {} } }");
        files.put("u.soldier", "{ version: 1, components: { Health: { max: 60, " + unit
                + "Selectable: { kind: soldier, priority: 2 }, Unit: { speed: 3.4 }, Armour: { kind: iron }, "
                + "UnitFighter: { weapon: sword, damage: 9 } } }");
        files.put("u.archer", "{ version: 1, components: { Health: { max: 35, " + unit
                + "Selectable: { kind: archer, priority: 2 }, Unit: { speed: 3.5, rank: 1 }, Armour: { kind: cloth }, "
                + "UnitFighter: { weapon: arrow, damage: 7, range: 7, look: 10, every: 1.2, shotSpeed: 16 } } }");
        files.put("u.ram", "{ version: 1, components: { Health: { max: 140, " + unit
                + "Selectable: { kind: ram, priority: 2 }, Unit: { speed: 2.4, radius: 0.7, rank: 2 }, "
                + "Armour: { kind: iron }, UnitFighter: { weapon: ram, damage: 30, every: 2, range: 0.9 } } }");
        ComponentRegistry registry = new ComponentRegistry();
        registry.register(Health.class, Health::new).register(Team.class, Team::new);
        dev.ember3d.kit.selection.SelectionKit.register(registry);
        StrategyKit.register(registry);
        Assets assets = (Assets) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Assets.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "contains", "isLoaded" -> files.containsKey((String) args[0]);
                    case "get" -> parsed.get((String) args[0], new JsonReader().parse(files.get((String) args[0])));
                    case "path", "type" -> args[0].toString();
                    case "generation", "unloads" -> 0;
                    default -> throw new UnsupportedOperationException(method.toString());
                });
        prefabs = new PrefabLibrary(registry, assets, w.events);
        types = StrategyTypes.parse(new JsonReader().parse(buildingsJson), "buildings.json",
                new JsonReader().parse(unitsJson), "units.json", prefabs::contains);
        buildings = new Buildings(w.world, w.grid, prefabs, w.events, types, stocks);
        gathering = new GatherSystem(w.world, w.orders, w.moving, buildings, stocks);
        building = new BuildSystem(w.world, w.orders, w.moving, buildings);
        production = new ProductionSystem(w.world, prefabs, w.events, stocks, buildings, w.orders);
    }

    void addSystems() {
        w.world.addSystem(health);
        w.world.addSystem(buildings);
        w.world.addSystem(gathering);
        w.world.addSystem(building);
        w.world.addSystem(production);
        w.ready();
    }

    private final ObjectMap<String, JsonValue> parsed = new ObjectMap<>();

    int node(String kind, int left, float x, float z) {
        int e = w.world.create();
        w.world.add(e, new Transform()).teleport(x, 0f, z);
        ResourceNode n = w.world.add(e, new ResourceNode());
        n.kind = kind;
        n.left = left;
        return e;
    }

    int worker(int team, float x, float z) {
        return production.spawn(types.unit("worker"), team, x, 0f, z);
    }

    void gather(IntArray who, int node) {
        Transform t = w.world.get(node, Transform.class);
        w.orders.give(who, Order.to(GatherSystem.GATHER, w.world.ref(node), t.position.x, t.position.z), false);
    }

    void build(IntArray who, int site) {
        Transform t = w.world.get(site, Transform.class);
        w.orders.give(who, Order.to(BuildSystem.BUILD, w.world.ref(site), t.position.x, t.position.z), false);
    }
}
