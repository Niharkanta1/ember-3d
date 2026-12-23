package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Orders;
import java.util.Map;
import java.util.Objects;

/**
 * Makes units in buildings (F3-148), in fixed steps: what is queued is paid at once, made one after another, and sent
 * to the building's gathering place. A finished unit waits inside while its team has no room for it.
 */
@PublicApi
public final class ProductionSystem extends EntitySystem {

    /** Units a team may have without any building. */
    public int firstRoom = 5;
    /** Units a team may have at most, whatever it builds. */
    public int mostRoom = 200;

    private final PrefabLibrary prefabs;
    private final EventBus events;
    private final Stocks stocks;
    private final Buildings buildings;
    private final Orders orders;
    private final Family units;
    private final Vector2 spot = new Vector2();
    private final Array<Fresh> fresh = new Array<>();

    public ProductionSystem(World world, PrefabLibrary prefabs, EventBus events, Stocks stocks, Buildings buildings,
            Orders orders) {
        super(Phase.FIXED, world.family(Production.class, Building.class));
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
        this.events = Objects.requireNonNull(events, "events");
        this.stocks = Objects.requireNonNull(stocks, "stocks");
        this.buildings = Objects.requireNonNull(buildings, "buildings");
        this.orders = Objects.requireNonNull(orders, "orders");
        units = world.family(Unit.class);
    }

    /** What speaks against making a unit there now. Having no room is no reason: it waits. */
    public Refusal check(int building, String unit) {
        Buildings.Placed p = buildings.placed(building);
        if (p == null || p.production == null || !p.finished || !p.type.makes().contains(unit)) {
            return Refusal.NOT_HERE;
        }
        UnitType type = buildings.types().unit(unit);
        if (buildings.missingFor(type.needs(), p.team) != null) {
            return Refusal.NEEDS_BUILDING;
        }
        if (p.production.queue.size >= Production.MOST) {
            return Refusal.QUEUE_FULL;
        }
        return stocks.of(p.team).has(type.price()) ? Refusal.NONE : Refusal.TOO_EXPENSIVE;
    }

    /** Pays for a unit and puts it at the end of the building's queue. */
    public boolean tryQueue(int building, String unit) {
        if (check(building, unit) != Refusal.NONE) {
            return false;
        }
        Buildings.Placed p = buildings.placed(building);
        UnitType type = buildings.types().unit(unit);
        stocks.of(p.team).tryPay(type.price());
        p.production.queue.add(type);
        return true;
    }

    /** Puts back a queue that was paid before, for a saved game; {@code progress} of the first, 0 to 1. */
    public void restore(int building, Iterable<String> units, float progress) {
        Buildings.Placed p = buildings.placed(building);
        if (p == null || p.production == null) {
            return;
        }
        p.production.queue.clear();
        for (String unit : units) {
            if (p.production.queue.size < Production.MOST) {
                p.production.queue.add(buildings.types().unit(unit));
            }
        }
        p.production.progress = Math.max(0f, Math.min(1f, progress));
    }

    /** Takes one out of the queue; its price comes back, less the share that is made already. */
    public boolean cancel(int building, int index) {
        Buildings.Placed p = buildings.placed(building);
        if (p == null || p.production == null || index < 0 || index >= p.production.queue.size) {
            return false;
        }
        Production made = p.production;
        stocks.of(p.team).giveBack(made.back(index));
        made.queue.removeIndex(index);
        if (index == 0) {
            made.progress = 0f;
            made.waiting = false;
        }
        return true;
    }

    /**
     * Where its new units go. With a {@link ResourceNode} as target those that can gather begin at once.
     *
     * @param target null for a place
     */
    public void setPlace(int building, float x, float z, EntityRef target) {
        Buildings.Placed p = buildings.placed(building);
        if (p != null && p.production != null) {
            p.production.hasPlace = true;
            p.production.placeX = x;
            p.production.placeZ = z;
            p.production.placeTarget = target;
        }
    }

    /** How many units the team may have. */
    public int room(int team) {
        return Math.min(mostRoom, firstRoom + buildings.room(team));
    }

    /** How many it has, each counted by its {@link UnitType#room}. */
    public int used(int team) {
        IntArray all = units.entities();
        int n = 0;
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            Team t = world().get(e, Team.class);
            Health h = world().get(e, Health.class);
            if ((t == null ? 0 : t.id) == team && world().isAlive(e) && (h == null || !h.dead)) {
                String type = world().get(e, Unit.class).type;
                n += buildings.types().hasUnit(type) ? buildings.types().unit(type).room() : 1;
            }
        }
        for (int i = 0; i < fresh.size; i++) {
            n += fresh.get(i).team == team && !world().has(fresh.get(i).unit.entity(world()), Unit.class)
                    ? fresh.get(i).room : 0;
        }
        return n;
    }

    /** Its components are there only after the step it was made in. */
    private record Fresh(EntityRef unit, int room, int team, boolean goes, float x, float z, EntityRef target) {
    }

    @Override
    protected void begin() {
        for (int i = 0; i < fresh.size; i++) {
            Fresh f = fresh.get(i);
            int unit = f.unit.entity(world());
            if (unit == World.NONE || !f.goes) {
                continue;
            }
            int to = f.target == null ? World.NONE : f.target.entity(world());
            boolean gathers = to != World.NONE && world().has(to, ResourceNode.class)
                    && world().has(unit, Gatherer.class);
            orders.give(unit, gathers ? Order.to(GatherSystem.GATHER, f.target, f.x, f.z)
                    : Order.at(Order.MOVE, f.x, f.z), false);
        }
        fresh.clear();
    }

    @Override
    protected void process(int entity, float delta) {
        Buildings.Placed p = buildings.placed(entity);
        Production made = world().get(entity, Production.class);
        if (p == null || !p.finished || made.queue.isEmpty()) {
            return;
        }
        UnitType type = made.queue.first();
        made.progress = Math.min(1f, made.progress + delta / type.seconds());
        if (made.progress < 1f) {
            return;
        }
        made.waiting = used(p.team) + type.room() > room(p.team);
        float toX = made.hasPlace ? made.placeX : p.middleX;
        float toZ = made.hasPlace ? made.placeZ : p.middleZ + 100f;
        if (made.waiting || !buildings.beside(entity, toX, toZ, spot)) {
            return;
        }
        made.queue.removeIndex(0);
        made.progress = 0f;
        int unit = spawn(type, p.team, spot.x, world().get(entity, Transform.class).position.y, spot.y);
        events.publish(new UnitMade(unit, type.name(), entity, p.team));
        fresh.add(new Fresh(world().ref(unit), type.room(), p.team, made.hasPlace, toX, toZ, made.placeTarget));
    }

    /** Puts a unit there for nothing: for the start of a game. Its prefab must have a {@link Unit}. */
    public int spawn(UnitType type, int team, float x, float y, float z) {
        int e = prefabs.spawn(world(), type.prefab(), x, y, z, Map.of("Unit.type", type.name()));
        world().add(e, new Team()).id = team;
        world().add(e, new OrderQueue());
        return e;
    }
}
