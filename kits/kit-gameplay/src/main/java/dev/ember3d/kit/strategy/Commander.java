package dev.ember3d.kit.strategy;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.ObjectFloatMap;
import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderFailed;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Orders;
import dev.ember3d.kit.selection.Selectable;
import dev.ember3d.navgrid.NavGrid;
import java.util.Objects;
import java.util.Random;

/**
 * Plays for one team by the player's rules (F3-150): it gives {@link Orders}, places {@link Buildings} and fills the
 * queues of {@link ProductionSystem}, pays for all of it, and knows only what its {@link FogOfWar} shows or showed.
 * {@link CommanderSystem} lets it think: about its economy once a second, about its army twice.
 *
 * <p>Its {@link #skill} says how often it thinks, how many orders it can give in a minute, and how much of its plan it
 * uses; nobody gets anything for free.
 */
@PublicApi
public final class Commander {

    /** What its army is doing. */
    public enum Aim { GATHERING, ATTACKING, RETREATING, DEFENDING }

    /** 0 to 1. */
    public float skill = 0.5f;

    private final World world;
    private final int team;
    private final CommanderPlan plan;
    private final Orders orders;
    private final Buildings buildings;
    private final ProductionSystem production;
    private final Stock stock;
    private final FogOfWar fog;
    private final EventBus events;
    private final Random random;
    private final Family units;
    private final Family things;
    private final Family nodes;
    private final Family starts;

    // what it has, renewed with each thought
    private final IntArray workers = new IntArray();
    private final IntArray army = new IntArray();
    private final IntArray own = new IntArray();
    private final ObjectIntMap<String> unitCount = new ObjectIntMap<>();
    private final ObjectIntMap<String> buildingCount = new ObjectIntMap<>();
    // what it has seen
    private final Array<Seen> seen = new Array<>();
    private final Vector3 at = new Vector3();
    private final Vector2 spot = new Vector2();
    private final IntArray few = new IntArray();
    private final IntIntMap refused = new IntIntMap();
    private final IntIntMap closed = new IntIntMap();

    private float time;
    private float untilEconomy;
    private float untilArmy;
    private float hands;
    private float homeX = Float.NaN;
    private float homeZ;
    private float rallyX;
    private float rallyZ;
    private Aim aim = Aim.GATHERING;
    private int attacks;
    private float aimSince;
    private float goalX;
    private float goalZ;
    private boolean hasGoal;
    private EntityRef scout;
    private float nextScout = 45f;
    private String wants = "";
    private boolean gaveUp;
    private int peopleBefore;
    private float grown;

    private static final class Seen {
        EntityRef ref;
        int entity;
        boolean building;
        float x;
        float z;
        float power;
        float when;
    }

    /** @param seed the same seed, map and opponent give the same match */
    public Commander(World world, int team, CommanderPlan plan, Orders orders, Buildings buildings,
            ProductionSystem production, Stocks stocks, FogOfWar fog, EventBus events, long seed) {
        this.world = Objects.requireNonNull(world, "world");
        this.team = team;
        this.plan = Objects.requireNonNull(plan, "plan");
        this.orders = Objects.requireNonNull(orders, "orders");
        this.buildings = Objects.requireNonNull(buildings, "buildings");
        this.production = Objects.requireNonNull(production, "production");
        this.stock = stocks.of(team);
        this.fog = Objects.requireNonNull(fog, "fog");
        this.events = Objects.requireNonNull(events, "events");
        random = new Random(seed * 31 + team);
        units = world.family(Unit.class, OrderQueue.class, Transform.class);
        things = world.family(Selectable.class, Transform.class);
        nodes = world.family(ResourceNode.class, Transform.class);
        starts = world.family(StartPlace.class, Transform.class);
        events.on(OrderFailed.class, this::failed);
    }

    /** Nodes that nobody can get to are left alone for a while, or workers would try the same one for good. */
    private void failed(OrderFailed f) {
        Team t = f.order().is(GatherSystem.GATHER) && world.isAlive(f.entity()) ? world.get(f.entity(), Team.class)
                : null;
        if (t == null || t.id != team) {
            return;
        }
        IntArray all = nodes.entities();
        for (int i = 0; i < all.size; i++) {
            place(all.get(i));
            if (dst(at.x, at.z, f.order().x(), f.order().z()) < 5f) {
                closed.put(all.get(i), (int) time + 200);
            }
        }
    }

    public int team() {
        return team;
    }

    /** What it saves for or waits for, in a few words. */
    public String wants() {
        return wants;
    }

    public Aim aim() {
        return aim;
    }

    /** How many attacks it has begun. */
    public int attacks() {
        return attacks;
    }

    /** How many enemies it knows of, seen now or remembered. */
    public int known() {
        return seen.size;
    }

    /** Whether it has nothing left to win with. */
    public boolean gaveUp() {
        return gaveUp;
    }

    // ------------------------------------------------------------------------------------------------
    // Thinking
    // ------------------------------------------------------------------------------------------------

    void step(float delta) {
        if (gaveUp) {
            return;
        }
        time += delta;
        float s = MathUtils.clamp(skill, 0f, 1f);
        hands = Math.min(6f + 10f * s, hands + delta * MathUtils.lerp(0.35f, 4f, s));   // orders it can give
        untilEconomy -= delta;
        untilArmy -= delta;
        if (untilEconomy <= 0f) {
            untilEconomy = MathUtils.lerp(4f, 1f, s);
            count();
            grow();
            economy(s);
        } else if (untilArmy <= 0f) {
            untilArmy = MathUtils.lerp(2f, 0.5f, s);
            count();
            look();
            army(s);
            scout();
        }
    }

    private boolean click() {
        if (hands < 1f) {
            return false;
        }
        hands -= 1f;
        return true;
    }

    private void count() {
        workers.clear();
        army.clear();
        own.clear();
        unitCount.clear();
        buildingCount.clear();
        IntArray all = units.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Team t = world.get(e, Team.class);
            Health h = world.get(e, Health.class);
            if (t == null || t.id != team || h != null && h.dead || !world.isAlive(e)) {
                continue;
            }
            String type = world.get(e, Unit.class).type;
            unitCount.getAndIncrement(type, 0, 1);
            if (type.equals(plan.worker())) {
                workers.add(e);
            } else if (world.has(e, UnitFighter.class)) {
                army.add(e);
            }
        }
        buildings.of(team, own);
        for (int i = 0; i < own.size; i++) {
            BuildingType type = buildings.type(own.get(i));
            buildingCount.getAndIncrement(type.name(), 0, 1);
            boolean main = type.name().equals(plan.main());
            if (main || Float.isNaN(homeX)) {
                place(own.get(i));
                homeX = at.x;
                homeZ = at.z;
            }
            Production p = world.get(own.get(i), Production.class);
            for (int q = 0; p != null && q < p.size(); q++) {
                unitCount.getAndIncrement(p.get(q).name(), 0, 1);
            }
        }
        NavGrid grid = buildings.grid();   // the army stands between home and the middle of the map
        float mx = grid.originX() + grid.width() * grid.cellSize() * 0.5f - homeX;
        float mz = grid.originZ() + grid.depth() * grid.cellSize() * 0.5f - homeZ;
        float l = Math.max(1f, (float) Math.sqrt(mx * mx + mz * mz));
        rallyX = homeX + mx / l * 11f;
        rallyZ = homeZ + mz / l * 11f;
    }

    private void place(int e) {
        world.transforms().getWorldPosition(e, at);
    }

    // ------------------------------------------------------------------------------------------------
    // Economy
    // ------------------------------------------------------------------------------------------------

    private void economy(float s) {
        wants = "";
        boolean main = buildingCount.get(plan.main(), 0) > 0;
        if (!main && workers.isEmpty() && army.isEmpty() && !anyInMaking()) {
            gaveUp = true;
            wants = "nothing: it gave up";
            events.publish(new CommanderGaveUp(team));
            return;
        }
        idleWorkers();
        balance();
        lonelySites();
        int target = Math.max(4, Math.round(plan.workers() * MathUtils.lerp(0.5f, 1f, s)));
        if (!main) {
            build(plan.main());
            return;
        }
        if (unitCount.get(plan.worker(), 0) < target) {
            make(plan.worker(), workers.size < 5 ? 1 : 2);
        }
        int room = production.room(team) - production.used(team) - waiting();
        if (!plan.house().isEmpty() && room < 3 + Math.round(3f * s) && production.room(team) < production.mostRoom
                && sites(plan.house()) == 0) {
            build(plan.house());
        }
        if (wants.isEmpty()) {
            String next = nextStep();
            if (next != null && (sites("") == 0 || s > 0.6f && sites("") < 2)) {
                build(next);
            }
        }
        fighters();
    }

    private boolean anyInMaking() {
        for (int i = 0; i < own.size; i++) {
            Production p = world.get(own.get(i), Production.class);
            if (p != null && (p.size() > 0 || canPayOne(own.get(i)))) {
                return true;
            }
        }
        return false;
    }

    private boolean canPayOne(int building) {
        for (String unit : buildings.type(building).makes()) {
            if (production.check(building, unit) == Refusal.NONE) {
                return true;
            }
        }
        return false;
    }

    /** Units in all queues, by the room they will take. */
    private int waiting() {
        int n = 0;
        for (int i = 0; i < own.size; i++) {
            Production p = world.get(own.get(i), Production.class);
            for (int q = 0; p != null && q < p.size(); q++) {
                n += p.get(q).room();
            }
        }
        return n;
    }

    private int sites(String type) {
        int n = 0;
        for (int i = 0; i < own.size; i++) {
            n += !buildings.finished(own.get(i)) && (type.isEmpty() || buildings.type(own.get(i)).name().equals(type))
                    ? 1 : 0;
        }
        return n;
    }

    /** The first of the plan that is not there, counting how often it is named up to there. */
    private String nextStep() {
        for (int i = 0; i < plan.build().size(); i++) {
            String type = plan.build().get(i);
            int wanted = 0;
            for (int k = 0; k <= i; k++) {
                wanted += plan.build().get(k).equals(type) ? 1 : 0;
            }
            if (buildingCount.get(type, 0) < wanted) {
                return type;
            }
        }
        return null;
    }

    private void idleWorkers() {
        for (int i = 0; i < workers.size; i++) {
            int e = workers.get(i);
            boolean waits = world.get(e, Gatherer.class).state == Gatherer.State.WAITING;   // all places are taken
            if (world.get(e, OrderQueue.class).now() != null && !waits || scout != null && scout.entity(world) == e) {
                continue;
            }
            int node = nodeFor(e, neededResource());
            if (node == World.NONE || crowded(node)) {
                node = nodeFor(e, null);
            }
            if (waits && (node == World.NONE || crowded(node))) {
                continue;
            }
            if (node == World.NONE) {
                if (time % 30f < 4f && click()) {   // nothing known: look for some
                    orders.give(e, Order.at(Order.MOVE, somewhere(true), spot.y), false);
                }
                continue;
            }
            if (!click()) {
                return;
            }
            place(node);
            orders.give(e, Order.to(GatherSystem.GATHER, world.ref(node), at.x, at.z), false);
            world.get(e, Gatherer.class).wanted = world.get(node, ResourceNode.class).kind;   // counted from now on
        }
    }

    /** Of which resource it has too few workers, by the shares of the plan and what lies in the stores. */
    private String neededResource() {
        String best = null;
        float least = Float.MAX_VALUE;
        for (String kind : buildings.types().resources()) {   // in the order of the file, not of a map
            float have = supply(kind);
            if (have < least) {
                least = have;
                best = kind;
            }
        }
        return best;
    }

    /** Workers at it for its share; 100 in the stores count as one. */
    private float supply(String kind) {
        float share = plan.gather().get(kind, 0f);
        return share <= 0f ? Float.MAX_VALUE : (gathering(kind, null) + stock.get(kind) / 100f) / share;
    }

    /** How many gather it, into {@code out} too if there is one. */
    private int gathering(String kind, IntArray out) {
        int n = 0;
        for (int i = 0; i < workers.size; i++) {
            OrderQueue q = world.get(workers.get(i), OrderQueue.class);
            Gatherer g = world.get(workers.get(i), Gatherer.class);
            if (q.is(GatherSystem.GATHER) && g != null && kind.equals(g.wanted)) {
                n++;
                if (out != null) {
                    out.add(workers.get(i));
                }
            }
        }
        return n;
    }

    /** Moves somebody from what it has plenty of to what it lacks. */
    private void balance() {
        String least = neededResource();
        String most = null;
        for (String kind : buildings.types().resources()) {
            float have = supply(kind);
            if (have < Float.MAX_VALUE && gathering(kind, null) > 0 && (most == null || have > supply(most))) {
                most = kind;
            }
        }
        if (least == null || most == null || supply(most) < supply(least) * 1.5f + 1f || hands < 1f) {
            return;
        }
        few.clear();
        gathering(most, few);
        int who = few.first();
        int node = nodeFor(who, least);
        if (node != World.NONE && click()) {
            place(node);
            orders.give(who, Order.to(GatherSystem.GATHER, world.ref(node), at.x, at.z), false);
        }
    }

    private boolean crowded(int node) {
        ResourceNode n = world.get(node, ResourceNode.class);
        return n.workers >= n.places;
    }

    private int nodeFor(int worker, String kind) {
        int best = World.NONE;
        float least = Float.MAX_VALUE;
        IntArray all = nodes.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            ResourceNode n = world.get(e, ResourceNode.class);
            if (kind != null && !n.kind.equals(kind) || n.left <= 0 || !fog.knows(e)
                    || closed.get(e, 0) > time) {
                continue;
            }
            place(e);
            float x = at.x;
            float z = at.z;
            int store = buildings.store(team, n.kind, x, z);
            float d = store == World.NONE ? dst(x, z, homeX, homeZ) + 60f : buildings.gap(store, x, z);
            place(worker);
            d += dst(x, z, at.x, at.z) * 0.2f + (n.workers >= n.places ? 80f : 0f);
            for (int k = 0; k < seen.size; k++) {   // not where enemies were seen
                Seen o = seen.get(k);
                d += time - o.when < 60f && dst(x, z, o.x, o.z) < 12f ? 40f : 0f;
            }
            if (d < least) {
                least = d;
                best = e;
            }
        }
        return best;
    }

    /** Sites that nobody builds. */
    private void lonelySites() {
        for (int i = 0; i < own.size; i++) {
            int site = own.get(i);
            if (buildings.finished(site)) {
                continue;
            }
            boolean busy = false;
            for (int w = 0; w < workers.size; w++) {
                Order now = world.get(workers.get(w), OrderQueue.class).now();
                busy |= now != null && now.is(BuildSystem.BUILD) && now.target() != null
                        && now.target().entity(world) == site;
            }
            if (!busy && click()) {
                sendBuilders(site);
            }
        }
    }

    private void sendBuilders(int site) {
        place(site);
        float x = at.x;
        float z = at.z;
        few.clear();
        int most = skill > 0.6f && workers.size > 8 ? 3 : 2;
        while (few.size < most) {
            int best = World.NONE;
            float least = Float.MAX_VALUE;
            for (int i = 0; i < workers.size; i++) {
                int e = workers.get(i);
                place(e);
                OrderQueue q = world.get(e, OrderQueue.class);
                float d = dst(at.x, at.z, x, z) + (q.is(BuildSystem.BUILD) ? 30f : 0f)
                        + (scout != null && scout.entity(world) == e ? 100f : 0f);
                if (d < least && !few.contains(e)) {
                    least = d;
                    best = e;
                }
            }
            if (best == World.NONE) {
                break;
            }
            few.add(best);
        }
        orders.give(few, Order.to(BuildSystem.BUILD, world.ref(site), x, z), false);
    }

    private void build(String name) {
        BuildingType type = buildings.types().building(name);
        String need = buildings.missingFor(type.needs(), team);
        if (need != null) {
            wants = need + " for " + name;
            return;
        }
        String missing = stock.missing(type.price());
        if (missing != null) {
            wants = name + ", but has too little " + missing;
            return;
        }
        if (workers.isEmpty()) {
            wants = name + ", but has no workers";
            return;
        }
        if (hands < 1f) {
            return;
        }
        int turns = random.nextInt(4);
        if (!findPlace(type, turns)) {
            wants = name + ", but finds no place";
            return;
        }
        int site = buildings.tryPlace(type, (int) spot.x, (int) spot.y, turns, team);
        if (site != World.NONE && click()) {
            place(workers.first());
            float cx = buildings.grid().centerX((int) spot.x);
            float cz = buildings.grid().centerZ((int) spot.y);
            sendTo(site, cx, cz);
        }
    }

    /** As {@link #sendBuilders}, for a site whose components are not there yet in this step. */
    private void sendTo(int site, float x, float z) {
        int best = World.NONE;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < workers.size; i++) {
            int e = workers.get(i);
            place(e);
            float d = dst(at.x, at.z, x, z) + (world.get(e, OrderQueue.class).is(BuildSystem.BUILD) ? 30f : 0f);
            if (d < least) {
                least = d;
                best = e;
            }
        }
        orders.give(best, Order.to(BuildSystem.BUILD, world.ref(site), x, z), false);
    }

    /** A place with a lane all round it, as near to home as there is; stores go to the resource they are for. */
    private boolean findPlace(BuildingType type, int turns) {
        NavGrid grid = buildings.grid();
        float cx = homeX;
        float cz = homeZ;
        if (!type.stores().isEmpty() && !type.name().equals(plan.main())) {
            int far = farNode(type);
            if (far != World.NONE) {
                place(far);
                cx = at.x;
                cz = at.z;
            }
        }
        int w = type.width(turns);
        int d = type.depth(turns);
        int x0 = grid.cellX(cx) - w / 2;
        int z0 = grid.cellZ(cz) - d / 2;
        int turn = random.nextInt(8);
        for (int r = 2; r < 26; r++) {
            int around = r * 8;
            for (int k = 0; k < around; k++) {
                int side = (k + turn * r) % around;
                int x = x0 + ringX(side, r);
                int z = z0 + ringZ(side, r);
                if (free(grid, x - 1, z - 1, w + 2, d + 2) && buildings.check(type, x, z, turns, team).ok()) {
                    spot.set(x, z);
                    return true;
                }
            }
        }
        return false;
    }

    private static int ringX(int k, int r) {
        int s = 2 * r;
        return k < s ? -r + k : k < 2 * s ? r : k < 3 * s ? r - (k - 2 * s) : -r;
    }

    private static int ringZ(int k, int r) {
        int s = 2 * r;
        return k < s ? -r : k < 2 * s ? -r + (k - s) : k < 3 * s ? r : r - (k - 3 * s);
    }

    private static boolean free(NavGrid grid, int x, int z, int w, int d) {
        for (int cz = z; cz < z + d; cz++) {
            for (int cx = x; cx < x + w; cx++) {
                if (!grid.isWalkable(cx, cz)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The node of its kind with the longest way to a store, of those near home. */
    private int farNode(BuildingType type) {
        int best = World.NONE;
        float most = 7f;
        IntArray all = nodes.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            ResourceNode n = world.get(e, ResourceNode.class);
            if (!type.stores().contains(n.kind) || n.left < 30 || !fog.knows(e)) {
                continue;
            }
            place(e);
            int store = buildings.store(team, n.kind, at.x, at.z);
            float d = store == World.NONE ? 20f : buildings.gap(store, at.x, at.z);
            if (dst(at.x, at.z, homeX, homeZ) < 34f && d > most) {
                most = d;
                best = e;
            }
        }
        return best;
    }

    private void make(String unit, int atOnce) {
        for (int i = 0; i < own.size; i++) {
            int b = own.get(i);
            Production p = world.get(b, Production.class);
            if (p != null && p.size() < atOnce && buildings.type(b).makes().contains(unit)) {
                Refusal r = production.check(b, unit);
                if (r == Refusal.NONE) {
                    if (click()) {
                        if (!p.hasPlace && !unit.equals(plan.worker())) {
                            production.setPlace(b, rallyX, rallyZ, null);
                        }
                        production.tryQueue(b, unit);
                    }
                    return;
                } else if (r == Refusal.TOO_EXPENSIVE && wants.isEmpty()) {
                    wants = unit + ", but has too little "
                            + stock.missing(buildings.types().unit(unit).price());
                }
            }
        }
    }

    /** The kind of fighter that is furthest behind its share, if what it saves for stays paid. */
    private void fighters() {
        String best = null;
        float least = Float.MAX_VALUE;
        for (String kind : buildings.types().units()) {
            float share = plan.army().get(kind, 0f);
            if (share <= 0f || buildings.missingFor(buildings.types().unit(kind).needs(), team) != null
                    || !madeHere(kind)) {
                continue;
            }
            float have = unitCount.get(kind, 0) / share;
            if (have < least) {
                least = have;
                best = kind;
            }
        }
        if (best != null) {
            Price price = buildings.types().unit(best).price();
            for (int i = 0; !wants.isEmpty() && !threatened() && i < price.size(); i++) {
                if (stock.get(price.kind(i)) < price.amount(i) + 60 && army.size > 3) {
                    return;   // it saves
                }
            }
            make(best, 2);
        }
    }

    private boolean madeHere(String unit) {
        for (int i = 0; i < own.size; i++) {
            if (buildings.finished(own.get(i)) && buildings.type(own.get(i)).makes().contains(unit)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------------------------------------
    // What it knows
    // ------------------------------------------------------------------------------------------------

    private void look() {
        IntArray all = things.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Team t = world.get(e, Team.class);
            int side = t == null ? 0 : t.id;
            if (side == team || side == Orders.NEUTRAL || !world.isAlive(e)) {
                continue;
            }
            Health h = world.get(e, Health.class);
            place(e);
            if (h == null || h.dead || !fog.sees(at.x, at.z)) {
                continue;
            }
            Seen s = find(e);
            if (s == null) {
                s = new Seen();
                s.ref = world.ref(e);
                s.entity = e;
                s.building = !world.has(e, Unit.class);
                seen.add(s);
            }
            s.x = at.x;
            s.z = at.z;
            s.when = time;
            s.power = power(e);
        }
        for (int i = seen.size - 1; i >= 0; i--) {
            Seen s = seen.get(i);
            // it is not where it was, or it was a unit and that is long ago
            if (s.when < time && fog.sees(s.x, s.z) || !s.building && time - s.when > 150f) {
                seen.removeIndex(i);
            }
        }
    }

    private Seen find(int e) {
        for (int i = 0; i < seen.size; i++) {
            if (seen.get(i).entity == e) {
                return seen.get(i);
            }
        }
        return null;
    }

    /** What a fighter is worth: how long it lasts times how hard it hits. */
    private float power(int e) {
        UnitFighter f = world.get(e, UnitFighter.class);
        Health h = world.get(e, Health.class);
        if (f == null || h == null) {
            return 0f;
        }
        int left = h.current < 0 ? h.max : h.current;
        return (float) Math.sqrt(left * f.damage / Math.max(0.1f, f.every)) * (f.range > 2f ? 1.3f : 1f);
    }

    /** The strength it knows of round a place. */
    private float enemies(float x, float z, float radius) {
        float sum = 0f;
        for (int i = 0; i < seen.size; i++) {
            Seen s = seen.get(i);
            sum += dst(s.x, s.z, x, z) < radius ? s.power : 0f;
        }
        return sum;
    }

    private float ownPower(float x, float z, float radius) {
        float sum = 0f;
        for (int i = 0; i < army.size; i++) {
            place(army.get(i));
            sum += dst(at.x, at.z, x, z) < radius ? power(army.get(i)) : 0f;
        }
        return sum;
    }

    // ------------------------------------------------------------------------------------------------
    // Army
    // ------------------------------------------------------------------------------------------------

    private Seen threat() {
        Seen best = null;
        float least = 13f;
        for (int i = 0; i < seen.size; i++) {
            Seen s = seen.get(i);
            if (s.building || s.power <= 0f || time - s.when > 6f) {
                continue;
            }
            for (int b = 0; b < own.size; b++) {
                float gap = buildings.gap(own.get(b), s.x, s.z);
                if (gap < least) {
                    least = gap;
                    best = s;
                }
            }
        }
        return best;
    }

    private boolean threatened() {
        return threat() != null;
    }

    private void army(float s) {
        if (army.isEmpty()) {
            turn(Aim.GATHERING);
            return;
        }
        middle();
        float mx = spot.x;
        float mz = spot.y;
        Seen threat = threat();
        if (threat != null && (aim != Aim.ATTACKING || dst(mx, mz, homeX, homeZ) < 40f
                || enemies(threat.x, threat.z, 14f) > 150f)) {
            turn(Aim.DEFENDING);
            send(army, threat.x, threat.z, 5f);
            return;
        }
        switch (aim) {
            case DEFENDING -> {
                if (time - aimSince > 4f) {
                    turn(Aim.GATHERING);
                }
            }
            case GATHERING -> gatherArmy(s, mx, mz);
            case ATTACKING -> attack(mx, mz);
            case RETREATING -> {
                if (dst(mx, mz, rallyX, rallyZ) < 9f || time - aimSince > 40f) {
                    turn(Aim.GATHERING);
                } else if ((time - aimSince) % 6f < 0.5f && click()) {
                    orders.give(army, GroupMoveSystem.march(Order.MOVE, rallyX, rallyZ, Formation.BLOCK, Float.NaN,
                            false), false);
                }
            }
            default -> throw new IllegalStateException(aim.name());
        }
    }

    private void turn(Aim to) {
        if (to != aim) {
            aim = to;
            aimSince = time;
            hasGoal = false;
        }
    }

    /** Notes when it last got somebody new. */
    private void grow() {
        int people = workers.size + army.size;
        grown = people > peopleBefore ? time : grown;
        peopleBefore = people;
    }

    private void gatherArmy(float s, float mx, float mz) {
        // so many more each time, but it does not wait for them forever
        float patience = MathUtils.clamp(1f - (time - aimSince - 90f) / 240f, 0.35f, 1f);
        // the better one comes later with more, as its workers pay for more
        int wanted = Math.round((plan.attackWith() * MathUtils.lerp(0.75f, 1.75f, s) + attacks * plan.more())
                * patience);
        float mine = ownPower(mx, mz, 1000f);
        float theirs = 0f;
        for (int i = 0; i < seen.size; i++) {
            theirs += seen.get(i).building ? 0f : seen.get(i).power;
        }
        boolean full = production.used(team) + 2 >= production.room(team)
                && production.room(team) >= production.mostRoom;
        // it has lost what it lives by, or got nobody new for long: now or never
        boolean poor = buildingCount.get(plan.main(), 0) == 0 || workers.isEmpty() || time - grown > 150f;
        // the longer it waits, the bolder it gets
        float bold = MathUtils.clamp(1.3f - (time - aimSince) / 300f, 0.7f, 1.3f);
        if (poor || full || army.size >= wanted && mine > theirs * bold) {
            turn(Aim.ATTACKING);
            attacks++;
            return;
        }
        few.clear();   // those who stand about elsewhere come to the others
        for (int i = 0; i < army.size; i++) {
            int e = army.get(i);
            place(e);
            if (world.get(e, OrderQueue.class).now() == null && dst(at.x, at.z, rallyX, rallyZ) > 10f
                    && !world.get(e, UnitFighter.class).fighting()) {
                few.add(e);
            }
        }
        if (few.size > 0 && click()) {
            orders.give(few, GroupMoveSystem.march(Order.ATTACK_MOVE, rallyX, rallyZ, Formation.BLOCK, Float.NaN,
                    false), false);
        }
    }

    private void attack(float mx, float mz) {
        float mine = ownPower(mx, mz, 18f);
        float theirs = enemies(mx, mz, 16f);
        boolean last = buildingCount.get(plan.main(), 0) == 0;
        if (!last && theirs > mine * MathUtils.lerp(3f, 1.25f, skill) && dst(mx, mz, homeX, homeZ) > 25f) {
            turn(Aim.RETREATING);
            if (click()) {
                orders.give(army, GroupMoveSystem.march(Order.MOVE, rallyX, rallyZ, Formation.BLOCK, Float.NaN, false),
                        false);
            }
            return;
        }
        if (hasGoal && fog.sees(goalX, goalZ) && nobodyAt(goalX, goalZ)) {
            hasGoal = false;
        }
        if (!hasGoal) {
            Seen best = null;
            float least = Float.MAX_VALUE;
            for (int i = 0; i < seen.size; i++) {
                Seen s = seen.get(i);
                float d = dst(s.x, s.z, mx, mz) + (s.building ? 0f : 15f);
                if (d < least) {
                    least = d;
                    best = s;
                }
            }
            if (best != null) {
                goalX = best.x;
                goalZ = best.z;
            } else {
                goalX = somewhere(false);
                goalZ = spot.y;
            }
            hasGoal = true;
            aimSince = time;
            send(army, goalX, goalZ, 0f);
            return;
        }
        send(army, goalX, goalZ, 6f);
        if (time - aimSince > 60f) {   // it does not get there
            hasGoal = false;
        }
    }

    private boolean nobodyAt(float x, float z) {
        for (int i = 0; i < seen.size; i++) {
            if (dst(seen.get(i).x, seen.get(i).z, x, z) < 7f) {
                return false;
            }
        }
        return true;
    }

    /** Sends those of them who are not on their way there; one order. */
    private void send(IntArray who, float x, float z, float near) {
        few.clear();
        for (int i = 0; i < who.size; i++) {
            int e = who.get(i);
            Order now = world.get(e, OrderQueue.class).now();
            boolean going = now != null && now.is(Order.ATTACK_MOVE) && dst(now.x(), now.z(), x, z) < 5f;
            place(e);
            if (!going && !world.get(e, UnitFighter.class).fighting() && dst(at.x, at.z, x, z) > near) {
                few.add(e);
            }
        }
        if (few.size > 0 && click()) {
            orders.give(few, GroupMoveSystem.march(Order.ATTACK_MOVE, x, z, Formation.BLOCK, Float.NaN, false), false);
        }
    }

    /** The middle of the larger part of the army, into {@link #spot}. */
    private void middle() {
        float bestX = 0f;
        float bestZ = 0f;
        int most = -1;
        for (int i = 0; i < army.size; i += Math.max(1, army.size / 6)) {
            place(army.get(i));
            float x = at.x;
            float z = at.z;
            int n = 0;
            float sx = 0f;
            float sz = 0f;
            for (int k = 0; k < army.size; k++) {
                place(army.get(k));
                if (dst(at.x, at.z, x, z) < 14f) {
                    n++;
                    sx += at.x;
                    sz += at.z;
                }
            }
            if (n > most) {
                most = n;
                bestX = sx / n;
                bestZ = sz / n;
            }
        }
        spot.set(bestX, bestZ);
    }

    // ------------------------------------------------------------------------------------------------
    // Scouting
    // ------------------------------------------------------------------------------------------------

    private void scout() {
        int e = scout == null ? World.NONE : scout.entity(world);
        if (e != World.NONE) {
            if (world.get(e, OrderQueue.class).now() == null) {
                scout = null;   // it is back; the economy or the army finds it work
            }
            return;
        }
        if (scout != null) {   // lost
            scout = null;
            nextScout = time + 90f;
        }
        if (time < nextScout || aim != Aim.GATHERING || workers.size + army.size < 5 || !click()) {
            return;
        }
        nextScout = time + MathUtils.lerp(240f, 110f, skill);
        int who = army.size > 2 ? army.peek() : workers.peek();
        scout = world.ref(who);
        for (int i = 0; i < 2; i++) {
            float x = somewhere(i > 0);
            orders.give(who, Order.at(Order.MOVE, x, spot.y), i > 0);
        }
        orders.give(who, Order.at(Order.MOVE, rallyX, rallyZ), true);
    }

    /**
     * A place worth a look: where others may have begun and it does not see now, then ground it has never seen, then
     * any. Returns x and leaves z in {@code spot.y}.
     */
    private float somewhere(boolean unseen) {
        IntArray all = starts.entities();
        int from = random.nextInt(Math.max(1, all.size));
        for (int i = 0; !unseen && i < all.size; i++) {
            int e = all.get((from + i) % all.size);
            place(e);
            if (dst(at.x, at.z, homeX, homeZ) > 20f && !fog.sees(at.x, at.z)) {
                Integer again = refused.get(e, -1);
                if (again < 0 || time - again > 120f) {   // not the same one again and again
                    refused.put(e, (int) time);
                    spot.set(at.x, at.z);
                    return at.x;
                }
            }
        }
        NavGrid grid = buildings.grid();
        for (int tries = 0; tries < 60; tries++) {
            int x = random.nextInt(grid.width());
            int z = random.nextInt(grid.depth());
            float px = grid.centerX(x);
            float pz = grid.centerZ(z);
            if (grid.isWalkable(x, z) && !fog.sees(px, pz) && (tries > 30 || !fog.explored(px, pz))) {
                spot.set(px, pz);
                return px;
            }
        }
        spot.set(homeX, homeZ);
        return homeX;
    }

    private static float dst(float ax, float az, float bx, float bz) {
        float dx = ax - bx;
        float dz = az - bz;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    // ------------------------------------------------------------------------------------------------
    // Looking into it
    // ------------------------------------------------------------------------------------------------

    private static final Color KNOWN = new Color(1f, 0.4f, 0.3f, 1f);
    private static final Color GOAL = new Color(1f, 0.9f, 0.3f, 1f);

    /** What it knows as circles, the pale ones remembered, and where its army is to go. */
    public void draw(DebugOverlay overlay) {
        for (int i = 0; i < seen.size; i++) {
            Seen s = seen.get(i);
            KNOWN.a = time - s.when < 1f ? 1f : 0.4f;
            overlay.circle(s.x, s.z, s.building ? 2f : 0.7f, KNOWN);
        }
        overlay.circle(rallyX, rallyZ, 3f, GOAL);
        if (hasGoal) {
            overlay.line(rallyX, rallyZ, goalX, goalZ, GOAL);
        }
    }

    /** One line about it: what it has, does and wants. */
    @Override
    public String toString() {
        return "team " + team + ": " + workers.size + " workers, " + army.size + " fighters, " + own.size
                + " buildings, knows " + seen.size + ", " + aim + (wants.isEmpty() ? "" : ", wants " + wants);
    }
}
