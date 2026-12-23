package dev.ember3d.kit.selection;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import java.util.Objects;

/**
 * Gives orders to units with an {@link OrderQueue} (F3-145), for the player and a computer player alike, and ends those
 * whose target is gone. Add it to the world before the systems that carry orders out.
 *
 * <p>What a click means is set by rules: {@code orders.on(Orders.ENEMY, Order.ATTACK).on("tree", "gather")}. An order
 * only some can carry out is named with their component, {@code orders.only("gather", Gatherer.class)}; the others walk
 * there instead.
 */
@PublicApi
public final class Orders extends EntitySystem {

    /** For {@link #on}: the ground. */
    public static final String GROUND = "ground";
    /** For {@link #on}: whatever belongs to another team, unless that is {@link #NEUTRAL}. */
    public static final String ENEMY = "enemy";
    /** The team of trees, rocks and the like. */
    public static final int NEUTRAL = -1;

    private final EventBus events;
    private final ObjectMap<String, String> meanings = new ObjectMap<>();
    private final ObjectMap<String, Class<?>> only = new ObjectMap<>();
    private final Vector3 at = new Vector3();

    public Orders(World world, EventBus events) {
        super(Phase.FIXED, world.family(OrderQueue.class));
        this.events = Objects.requireNonNull(events, "events");
        meanings.put(GROUND, Order.MOVE);
        meanings.put(ENEMY, Order.ATTACK);
    }

    /** What a click on a thing of this kind orders. */
    public Orders on(String targetKind, String order) {
        meanings.put(targetKind, order);
        return this;
    }

    /** Only units with this component carry the order out. */
    public Orders only(String order, Class<?> component) {
        only.put(order, component);
        return this;
    }

    /** Whether the unit can carry out orders of this kind. */
    public boolean can(int unit, String order) {
        Class<?> needed = only.get(order);
        return world().has(unit, OrderQueue.class) && (needed == null || world().has(unit, needed));
    }

    /** The order that a click by {@code who} on {@code target}, or on {@code place} when it is NONE, stands for. */
    public Order meaning(Selection who, int target, Vector3 place) {
        if (target != World.NONE && world().isAlive(target) && world().has(target, Selectable.class)) {
            Team team = world().get(target, Team.class);
            int id = team == null ? 0 : team.id;
            String kind = id != who.team() && id != NEUTRAL ? meanings.get(ENEMY)
                    : meanings.get(world().get(target, Selectable.class).kind);
            if (kind != null) {
                world().transforms().getWorldPosition(target, at);
                return Order.to(kind, world().ref(target), at.x, at.z);
            }
        }
        return Order.at(meanings.get(GROUND), place.x, place.z);
    }

    /**
     * Gives the order to all of them that take orders. With {@code queue} it waits behind those they have; a full queue
     * takes no more.
     */
    public void give(IntArray units, Order order, boolean queue) {
        Order instead = null;
        int given = 0;
        for (int i = 0; i < units.size; i++) {
            int unit = units.get(i);
            OrderQueue q = world().isAlive(unit) ? world().get(unit, OrderQueue.class) : null;
            if (q == null) {
                continue;
            }
            Order mine = order;
            if (!can(unit, order.kind())) {
                instead = instead == null ? Order.at(Order.MOVE, order.x(), order.z()) : instead;
                mine = instead;
            }
            if (give(q, mine, queue)) {
                given++;
            }
        }
        if (given > 0) {
            events.publish(new OrderGiven(order, given));
        }
    }

    /** As {@link #give(IntArray, Order, boolean)} for one. */
    public void give(int unit, Order order, boolean queue) {
        IntArray one = new IntArray(1);
        one.add(unit);
        give(one, order, queue);
    }

    private static boolean give(OrderQueue q, Order order, boolean queue) {
        if (queue && q.now != null && !order.is(Order.STOP)) {
            if (q.next.size == OrderQueue.MOST) {
                return false;
            }
            q.next.add(order);
            return true;
        }
        q.next.clear();
        q.now = order.is(Order.STOP) ? null : order;
        q.serial++;
        return true;
    }

    /** The unit has carried its order out; the next one begins. */
    public void done(int unit) {
        OrderQueue q = world().get(unit, OrderQueue.class);
        if (q != null && q.now != null) {
            Order order = q.now;
            next(q);
            events.publish(new OrderDone(unit, order));
        }
    }

    /** The unit cannot carry its order out; the next one begins. */
    public void failed(int unit) {
        OrderQueue q = world().get(unit, OrderQueue.class);
        if (q != null && q.now != null) {
            Order order = q.now;
            next(q);
            events.publish(new OrderFailed(unit, order));
        }
    }

    /**
     * The system that carries the unit's order out goes on with another one in its place, such as the next tree when
     * the first is gone. Nothing is told, and the orders behind it stay.
     */
    public void change(int unit, Order order) {
        OrderQueue q = world().get(unit, OrderQueue.class);
        if (q != null && q.now != null) {
            q.now = Objects.requireNonNull(order, "order");
        }
    }

    private static void next(OrderQueue q) {
        q.now = q.next.isEmpty() ? null : q.next.removeIndex(0);
        q.serial++;
    }

    @Override
    protected void process(int entity, float delta) {
        OrderQueue q = world().get(entity, OrderQueue.class);
        if (q.now != null && q.now.target() != null && gone(world(), q.now.target().entity(world()))) {
            failed(entity);
        }
    }

    static boolean gone(World world, int entity) {
        if (entity == World.NONE) {
            return true;
        }
        Health health = world.get(entity, Health.class);
        return health != null && health.dead;
    }
}
