package dev.ember3d.demo.strategy;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Died;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.Orders;
import dev.ember3d.kit.strategy.BuildSystem;
import dev.ember3d.kit.strategy.Builder;
import dev.ember3d.kit.strategy.BuildingFinished;
import dev.ember3d.kit.strategy.Buildings;
import dev.ember3d.kit.strategy.Commander;
import dev.ember3d.kit.strategy.CommanderPlan;
import dev.ember3d.kit.strategy.CommanderSystem;
import dev.ember3d.kit.strategy.DamageTable;
import dev.ember3d.kit.strategy.FogOfWar;
import dev.ember3d.kit.strategy.FogSystem;
import dev.ember3d.kit.strategy.GatherSystem;
import dev.ember3d.kit.strategy.Gatherer;
import dev.ember3d.kit.strategy.GroupMoveSystem;
import dev.ember3d.kit.strategy.ProductionSystem;
import dev.ember3d.kit.strategy.StartPlace;
import dev.ember3d.kit.strategy.StockChanged;
import dev.ember3d.kit.strategy.Stocks;
import dev.ember3d.kit.strategy.StrategyTypes;
import dev.ember3d.kit.strategy.Unit;
import dev.ember3d.kit.strategy.UnitFightSystem;
import dev.ember3d.kit.strategy.UnitFighter;
import dev.ember3d.kit.strategy.UnitMade;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.terrain.Terrain;

/** A map with two sides and all rules of a match; a test makes one without a window. */
final class Field {

    static final int ME = 1;
    static final int THEY = 2;
    static final int MOST_ROOM = 80;
    private static final int WORKERS = 5;
    private static final float STEEP = 38f;
    private static final float DEEP = 0.45f;
    private static final int RIM = 4;

    /** What one side has done. */
    static final class Count {
        int made;
        int lost;
        int built;
        int gathered;
    }

    final World world;
    final EventBus events;
    final Level level;
    final Terrain ground;
    final NavGrid grid;
    final StrategyTypes types;
    final Orders orders;
    final HealthSystem health;
    final Stocks stocks;
    final Buildings buildings;
    final GroupMoveSystem moving;
    final ProductionSystem production;
    final UnitFightSystem fights;
    final FogSystem fog;
    final CommanderSystem thinking;
    /** By team; the first is of things that are nobody's. */
    final Count[] counts = {new Count(), new Count(), new Count()};
    final float half;
    private final Family starts;
    private final Family units;
    private final CommanderPlan plan;
    private final Gates gates;
    private final IntArray own = new IntArray();

    Field(World world, Assets assets, PrefabLibrary prefabs, EventBus events, String map) {
        this.world = world;
        this.events = events;
        level = new LevelLoader(assets, prefabs).load(world, map);
        ground = level.terrain();
        half = ground.sizeX() / 2f;
        starts = world.family(StartPlace.class, Transform.class);
        units = world.family(Unit.class, Team.class);
        NavAgent agent = new NavAgent();
        agent.maxSlope = STEEP;
        agent.maxDrop = 0f;
        agent.jumpHeight = 0f;
        agent.stepHeight = 0f;
        grid = grid(agent);
        types = StrategyTypes.parse(json(assets, "rules.buildings"), "buildings.json", json(assets, "rules.units"),
                "units.json", prefabs::contains);
        plan = CommanderPlan.parse(json(assets, "rules.plan"), "plan.json", types);
        orders = new Orders(world, events);
        for (String kind : types.resources()) {
            orders.on(kind, GatherSystem.GATHER);
        }
        for (String kind : types.buildings()) {
            orders.on(kind, types.building(kind).stores().isEmpty() ? BuildSystem.BUILD : GatherSystem.DELIVER);
        }
        orders.only(GatherSystem.GATHER, Gatherer.class).only(GatherSystem.DELIVER, Gatherer.class)
                .only(BuildSystem.BUILD, Builder.class).only(Order.ATTACK, UnitFighter.class)
                .only(Order.ATTACK_MOVE, UnitFighter.class);
        health = new HealthSystem(world, events);
        stocks = new Stocks(events);
        moving = new GroupMoveSystem(world, grid, agent, orders).setGround(ground::heightAt);
        fog = new FogSystem(world);
        for (int team = ME; team <= THEY; team++) {
            fog.add(new FogOfWar(world, team, -half, -half, grid.width(), grid.depth()).setGround(ground::heightAt));
        }
        buildings = new Buildings(world, grid, prefabs, events, types, stocks).setGround(ground::heightAt).setFog(fog);
        production = new ProductionSystem(world, prefabs, events, stocks, buildings, orders);
        production.mostRoom = MOST_ROOM;
        fights = new UnitFightSystem(world, events, orders, moving, health,
                DamageTable.parse(json(assets, "rules.damage"), "damage.json")).setFog(fog);
        thinking = new CommanderSystem(world);
        world.addSystem(thinking);
        world.addSystem(orders);
        world.addSystem(health);
        world.addSystem(buildings);
        gates = new Gates(world, buildings);
        world.addSystem(gates);
        world.addSystem(new GatherSystem(world, orders, moving, buildings, stocks).setFog(fog));
        world.addSystem(new BuildSystem(world, orders, moving, buildings));
        world.addSystem(production);
        world.addSystem(fog);
        world.addSystem(fights);
        world.addSystem(moving);
        events.on(UnitMade.class, e -> counts[e.team()].made += news() ? 1 : 0);
        events.on(BuildingFinished.class, e -> counts[e.team()].built += news() ? 1 : 0);
        events.on(Died.class, e -> {
            Team t = world.isAlive(e.entity()) && world.has(e.entity(), Unit.class)
                    ? world.get(e.entity(), Team.class) : null;
            if (t != null && t.id > 0) {
                counts[t.id].lost++;
            }
        });
    }

    private static JsonValue json(Assets assets, String id) {
        return assets.get(id, JsonValue.class);
    }

    private NavGrid grid(NavAgent agent) {
        int size = Math.round(half * 2f);
        NavGrid g = new NavGrid(size, size, 1f, -half, -half);
        g.fill(true);
        ground.fillGrid(g, agent);
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                float px = g.centerX(x);
                float pz = g.centerZ(z);
                boolean rim = x < RIM || z < RIM || x >= size - RIM || z >= size - RIM;
                if (rim || ground.slopeAt(px, pz) > STEEP || ground.waterAt(px, pz) - ground.heightAt(px, pz) > DEEP) {
                    g.setWalkable(x, z, false);
                }
            }
        }
        return g;
    }

    /**
     * Lets the computer play for a team.
     *
     * @param seed of its choices
     */
    Commander play(int team, float skill, long seed) {
        Commander c = new Commander(world, team, plan, orders, buildings, production, stocks, fog.of(team), events,
                seed);
        c.skill = skill;
        thinking.add(c);
        return c;
    }

    /** What both begin with, beside their main houses, which the map has. */
    void begin() {
        for (int team = ME; team <= THEY; team++) {
            stocks.of(team).add("wood", 200);
            stocks.of(team).add("gold", 100);
            Transform t = world.get(start(team), Transform.class);
            float side = t.position.x < 0f ? 1f : -1f;
            for (int i = 0; i < WORKERS; i++) {
                float x = t.position.x + side * 4.2f;
                float z = t.position.z + (i - 2) * 1.1f;
                spawn("worker", team, x, z);
            }
        }
        events.on(StockChanged.class, this::gathered);
        see();
    }

    private final int[][] stored = {new int[2], new int[2], new int[2]};

    /** A saved match is put in. */
    void restored() {
        events.on(StockChanged.class, this::gathered);
    }

    /** Whether events are of things that happen now, and not of what the map or a saved match begins with. */
    boolean news() {
        return gates.step > 2;
    }

    private void gathered(StockChanged e) {
        int kind = types.resources().indexOf(e.kind());
        int more = e.amount() - stored[e.team()][kind];
        stored[e.team()][kind] = e.amount();
        counts[e.team()].gathered += news() && more > 0 && more <= 10 ? more : 0;   // more at once is money given back
    }

    void see() {
        fog.of(ME).lookNow();
        fog.of(THEY).lookNow();
    }

    int spawn(String unit, int team, float x, float z) {
        return production.spawn(types.unit(unit), team, x, ground.heightAt(x, z), z);
    }

    int start(int team) {
        IntArray all = starts.entities();
        for (int i = 0; i < all.size; i++) {
            if (world.get(all.get(i), StartPlace.class).team == team) {
                return all.get(i);
            }
        }
        throw new IllegalStateException("The map has no StartPlace of team " + team);
    }

    /** All units of a team that have this component. */
    IntArray units(int team, Class<?> with, IntArray out) {
        out.clear();
        IntArray all = units.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Health h = world.get(e, Health.class);
            if (world.get(e, Team.class).id == team && world.has(e, with) && (h == null || !h.dead)) {
                out.add(e);
            }
        }
        return out;
    }

    /** Without a main house, and nobody or nothing to build one. */
    boolean out(int team) {
        if (buildings.count(team, "keep") > 0) {
            return false;
        }
        boolean money = stocks.of(team).has(types.building("keep").price()) || buildings.count(team, "store") > 0;
        return !money || units(team, Builder.class, own).isEmpty();
    }
}
