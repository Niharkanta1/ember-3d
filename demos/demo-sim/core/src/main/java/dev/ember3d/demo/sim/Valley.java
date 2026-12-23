package dev.ember3d.demo.sim;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntFloatMap;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Phase;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.HourBegan;
import dev.ember3d.kit.common.WorldClock;
import dev.ember3d.kit.selection.Orders;
import dev.ember3d.kit.strategy.Building;
import dev.ember3d.kit.strategy.Buildings;
import dev.ember3d.kit.strategy.Colonist;
import dev.ember3d.kit.strategy.ColonistSystem;
import dev.ember3d.kit.strategy.GatherSystem;
import dev.ember3d.kit.strategy.GroupMoveSystem;
import dev.ember3d.kit.strategy.JobBoard;
import dev.ember3d.kit.strategy.Price;
import dev.ember3d.kit.strategy.ResourceNode;
import dev.ember3d.kit.strategy.StartPlace;
import dev.ember3d.kit.strategy.Stock;
import dev.ember3d.kit.strategy.Stocks;
import dev.ember3d.kit.strategy.StrategyTypes;
import dev.ember3d.kit.strategy.WorkTypes;
import dev.ember3d.kit.strategy.Workplace;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.terrain.Terrain;

/** The valley with all its rules; a test makes one without a window. */
final class Valley {

    enum Season { SPRING, SUMMER, AUTUMN, WINTER }

    /** Somebody new has come. */
    record Arrived(int entity) {
    }

    record SeasonBegan(Season season) {
    }

    /** The second winter is over. */
    record Judged(boolean reached) {
    }

    static final int ME = 1;
    static final int DAYS = 6;
    static final int MOST_PEOPLE = 60;
    static final int GOAL_PEOPLE = 40;
    static final int GOAL_MEALS = 150;
    static final int BEDS = 4;
    /** So many days until a felled tree can be felled again. */
    static final int GROWS = 8;
    static final float WITH_TOOLS = 1.25f;
    private static final int TREE = 24;
    private static final int FIRST = 8;
    private static final float DAY_MINUTES = 8f;
    private static final float STEEP = 38f;
    private static final int RIM = 4;
    private static final float HUT = 17f;
    private static final int MARKS = 4;
    private static final int MORNING = 7;
    private static final String[] NAMES = {"Ada", "Bram", "Cora", "Dirk", "Edda", "Finn", "Gesa", "Hugo", "Ida", "Jorn",
        "Kaja", "Lars", "Mina", "Nils", "Oda", "Piet", "Rika", "Sven", "Tilda", "Udo", "Vera", "Wim", "Yva", "Arne",
        "Berta", "Carl", "Dora", "Emil", "Frida", "Gregor"};
    private static final String[] SKILLS = {"farm 1.4", "build 1.5", "cook 1.4", "craft 1.4", "gather 1.4", "carry 1.3",
        "", ""};

    final World world;
    final EventBus events;
    final Level level;
    final Terrain ground;
    final NavGrid grid;
    final StrategyTypes types;
    final Stock stock;
    final Buildings buildings;
    final GroupMoveSystem moving;
    final WorldClock clock;
    final JobBoard board;
    final ColonistSystem people;
    final WorkTypes work;
    final float half;
    /** How many have ever come, from which the next one's name follows. */
    int came;
    /** Whether there are tools for all. */
    boolean sharp;
    /** Whether the end of the second winter was judged. */
    boolean judged;
    private final PrefabLibrary prefabs;
    private final Family colonists;
    private final Family nodes;
    private final Family starts;
    private final Family workplaces;
    /** Felled trees, and the hours they have grown. */
    private final IntFloatMap growing = new IntFloatMap();
    private final IntArray some = new IntArray();
    private int steps;

    Valley(World world, Assets assets, PrefabLibrary prefabs, EventBus events, Time time, String map) {
        this.world = world;
        this.events = events;
        this.prefabs = prefabs;
        level = new LevelLoader(assets, prefabs).load(world, map);
        ground = level.terrain();
        half = ground.sizeX() / 2f;
        colonists = world.family(Colonist.class, Transform.class);
        nodes = world.family(ResourceNode.class, Transform.class);
        starts = world.family(StartPlace.class, Transform.class);
        workplaces = world.family(Workplace.class, Building.class);
        NavAgent agent = new NavAgent();
        agent.maxSlope = STEEP;
        agent.maxDrop = 0f;
        agent.jumpHeight = 0f;
        agent.stepHeight = 0f;
        grid = grid(agent);
        types = StrategyTypes.parse(json(assets, "rules.buildings"), "buildings.json", json(assets, "rules.units"),
                "units.json", prefabs::contains);
        work = WorkTypes.parse(json(assets, "rules.work"), "work.json", types.resources());
        Stocks stocks = new Stocks(events);
        stock = stocks.of(ME);
        for (String good : types.resources()) {
            stock.setLimit(good, 0);   // what the stores hold
        }
        Orders orders = new Orders(world, events);
        moving = new GroupMoveSystem(world, grid, agent, orders).setGround(ground::heightAt);
        buildings = new Buildings(world, grid, prefabs, events, types, stocks).setGround(ground::heightAt);
        clock = new WorldClock(world, time, events);
        clock.minutesPerSecond = DAY_MINUTES;
        clock.set(1, MORNING);
        board = new JobBoard(world, events, ME, buildings, stocks, work);
        people = new ColonistSystem(world, board, buildings, moving, clock, events);
        world.addSystem(orders);
        world.addSystem(clock);
        world.addSystem(new Nature());
        world.addSystem(board);
        world.addSystem(people);
        world.addSystem(new HealthSystem(world, events));
        world.addSystem(buildings);
        world.addSystem(new GatherSystem(world, orders, moving, buildings, stocks));   // trees and stones close cells
        world.addSystem(moving);
        events.on(HourBegan.class, this::hour);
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
                if (rim || ground.slopeAt(px, pz) > STEEP || ground.waterAt(px, pz) > ground.heightAt(px, pz)) {
                    g.setWalkable(x, z, false);
                }
            }
        }
        return g;
    }

    /** The eight of the start and what they have brought, beside the buildings that the map has. */
    void begin() {
        buildings.count(ME, "store");   // it meets the map's buildings, whose stores make room
        stock.add("wood", 120);
        stock.add("stone", 50);
        stock.add("meals", 60);
        stock.add("grain", 20);
        Vector3 at = start(1);
        for (int i = 0; i < FIRST; i++) {
            arrive(at.x + (i % 4 - 1.5f) * 1.2f, at.z + i / 4 * 1.2f);
        }
    }

    /** So many come along the road. */
    void guests(int many) {
        Vector3 at = start(2);
        for (int i = 0; i < many; i++) {
            arrive(at.x + i % 3 - 1f, at.z + i / 3);
        }
    }

    private void arrive(float x, float z) {
        int e = prefabs.spawn(world, "prefab.colonist", x, ground.heightAt(x, z), z);
        int again = came / NAMES.length;
        world.setName(e, NAMES[came % NAMES.length] + (again == 0 ? "" : " " + (again + 1)));
        Colonist c = world.get(e, Colonist.class);
        c.skills = SKILLS[came * 5 % SKILLS.length];
        c.food = 0.7f + 0.03f * (came % 8);
        c.rest = 0.75f + 0.05f * (came * 3 % 5);
        c.joy = 0.6f + 0.05f * (came * 7 % 8);
        came++;
        events.publish(new Arrived(e));
    }

    /** Somebody of a saved valley. */
    int put(String name, float x, float z) {
        int e = prefabs.spawn(world, "prefab.colonist", x, ground.heightAt(x, z), z);
        world.setName(e, name);
        return e;
    }

    Vector3 start(int team) {
        IntArray all = starts.entities();
        for (int i = 0; i < all.size; i++) {
            if (world.get(all.get(i), StartPlace.class).team == team) {
                return world.get(all.get(i), Transform.class).position;
            }
        }
        throw new IllegalStateException("The map has no StartPlace of team " + team + "; 1 is the village, 2 where "
                + "new people come from");
    }

    IntArray everybody() {
        return colonists.entities();
    }

    IntArray nodes() {
        return nodes.entities();
    }

    int beds() {
        return buildings.count(ME, "house") * BEDS;
    }

    /** From 0 to 1, over all. */
    float mood() {
        IntArray all = colonists.entities();
        float sum = 0f;
        for (int i = 0; i < all.size; i++) {
            sum += world.get(all.get(i), Colonist.class).mood();
        }
        return all.size == 0 ? 0f : sum / all.size;
    }

    // ---- The year --------------------------------------------------------------------------------------------------

    static Season season(int day) {
        return Season.values()[(day - 1) / DAYS % 4];
    }

    Season season() {
        return season(clock.day());
    }

    /** From 1. */
    int year() {
        return (clock.day() - 1) / (DAYS * 4) + 1;
    }

    /** From 1, of the season. */
    int dayOfSeason() {
        return (clock.day() - 1) % DAYS + 1;
    }

    private void hour(HourBegan e) {
        if (e.hour() == 0 && dayOfSeason() == 1) {
            events.publish(new SeasonBegan(season()));
            if (!judged && year() == 3) {
                judged = true;
                events.publish(new Judged(colonists.size() >= GOAL_PEOPLE && stock.get("meals") >= GOAL_MEALS));
            }
        }
        if (e.hour() != MORNING) {
            return;
        }
        int worn = MathUtils.ceil(colonists.size() / 12f);
        sharp = stock.tryPay(Price.of("tools", worn));
        people.hands = sharp ? WITH_TOOLS : 1f;
        int free = Math.min(MOST_PEOPLE, beds()) - colonists.size();
        int guests = Math.min(mood() > 0.68f ? 3 : 2, free);   // word gets round where life is good
        if (e.day() % 2 == 0 && stock.get("meals") >= colonists.size() * 2 && mood() > 0.55f) {
            guests(guests);
        }
    }

    /** From 0, just felled, to 1. */
    float grown(int node) {
        return Math.min(1f, growing.get(node, GROWS * 24f) / (GROWS * 24f));
    }

    void setGrown(int node, float share) {
        if (share < 1f) {
            growing.put(node, share * GROWS * 24f);
        }
    }

    /** Fells it for good, so that something can be built there. */
    void clear(int node) {
        ResourceNode n = world.get(node, ResourceNode.class);
        n.vanishes = true;
        if (n.left <= 0) {
            world.destroy(node);
        } else {
            board.mark(node);
        }
    }

    /** Trees that grow again, fields in winter, and what huts have gathered; once a second. */
    private final class Nature extends EntitySystem {

        Nature() {
            super(Phase.FIXED, world.family(ResourceNode.class, Transform.class));
        }

        @Override
        protected void begin() {
            if (++steps % 60 != 1) {
                return;
            }
            IntArray all = workplaces.entities();
            boolean winter = season() == Season.WINTER;
            for (int i = 0; i < all.size; i++) {
                Workplace w = world.get(all.get(i), Workplace.class);
                w.closed = winter && w.recipe.equals("grain");
            }
            some.clear();
            buildings.of(ME, some);
            for (int i = 0; i < some.size; i++) {
                String type = world.get(some.get(i), Building.class).type;
                boolean woods = type.equals("woodcutter");
                if ((woods || type.equals("quarry")) && buildings.finished(some.get(i))) {
                    hut(some.get(i), woods ? "wood" : "stone");
                }
            }
        }

        /** Marks what is nearest until there are so many marks round it. */
        private void hut(int e, String kind) {
            Vector3 at = world.get(e, Transform.class).position;
            IntArray all = nodes.entities();
            int marks = 0;
            int best = World.NONE;
            float least = HUT * HUT;
            for (int i = 0; i < all.size; i++) {
                int o = all.get(i);
                ResourceNode n = world.get(o, ResourceNode.class);
                float d = world.get(o, Transform.class).position.dst2(at);
                if (n.kind.equals(kind) && n.left > 0 && d < HUT * HUT) {
                    if (board.isMarked(o)) {
                        marks++;
                    } else if (d < least) {
                        least = d;
                        best = o;
                    }
                }
            }
            if (best != World.NONE && marks < (kind.equals("wood") ? MARKS : 1)) {
                board.mark(best);
            }
        }

        @Override
        protected void process(int e, float delta) {
            if (steps % 60 != 1) {
                return;
            }
            ResourceNode n = world().get(e, ResourceNode.class);
            if (n.left > 0 || n.vanishes) {
                growing.remove(e, 0f);
                return;
            }
            float hours = growing.get(e, 0f) + clock.minutesPerSecond / 60f;
            if (hours >= GROWS * 24f) {
                growing.remove(e, 0f);
                n.left = TREE;
            } else {
                growing.put(e, hours);
            }
        }
    }
}
