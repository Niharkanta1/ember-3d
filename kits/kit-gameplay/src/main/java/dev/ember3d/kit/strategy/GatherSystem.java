package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Orders;
import java.util.Objects;

/**
 * Carries out the orders {@link #GATHER} and {@link #DELIVER} (F3-148), in fixed steps: go to a {@link ResourceNode},
 * work, bring what is carried to the nearest store, and go back; when the node is empty, to the next of its kind. Add
 * it after {@link Orders} and before {@link GroupMoveSystem}. Nodes close the ground they stand on.
 */
@PublicApi
public final class GatherSystem extends EntitySystem {

    /** Takes from a node, or from the nearest of the kind that {@link Order#detail} names. */
    public static final String GATHER = "gather";
    /** Brings what it carries to the nearest store. */
    public static final String DELIVER = "deliver";
    private static final float REACH = 1.2f;

    /** How far it looks for the next node, in metres. */
    public float look = 25f;

    private final Orders orders;
    private final GroupMoveSystem moving;
    private final Buildings buildings;
    private final Stocks stocks;
    private final Family nodes;
    private final Array<Closed> closed = new Array<>();
    private final Vector2 spot = new Vector2();
    private final Vector3 at = new Vector3();
    private FogSystem fogs;
    private float far;

    private static final class Closed {
        EntityRef ref;
        float x;
        float z;
        float radius;
    }

    public GatherSystem(World world, Orders orders, GroupMoveSystem moving, Buildings buildings, Stocks stocks) {
        super(Phase.FIXED, world.family(Gatherer.class, Unit.class, OrderQueue.class));
        this.orders = Objects.requireNonNull(orders, "orders");
        this.moving = Objects.requireNonNull(moving, "moving");
        this.buildings = Objects.requireNonNull(buildings, "buildings");
        this.stocks = Objects.requireNonNull(stocks, "stocks");
        nodes = world.family(ResourceNode.class, Transform.class);
        orders.only(GATHER, Gatherer.class).only(DELIVER, Gatherer.class);
    }

    /** Teams that have a fog here go on by themselves only to nodes they know. */
    public GatherSystem setFog(FogSystem fogs) {
        this.fogs = fogs;
        return this;
    }

    @Override
    protected void begin() {
        IntArray all = nodes.entities();
        for (int i = 0; i < all.size; i++) {
            int e = all.get(i);
            ResourceNode n = world().get(e, ResourceNode.class);
            n.workers = 0;
            if (!n.met) {
                n.met = true;
                close(e, n);
            }
        }
        IntArray workers = family().entities();
        for (int i = 0; i < workers.size; i++) {
            Gatherer g = world().get(workers.get(i), Gatherer.class);
            ResourceNode n = node(g.node);
            if (n != null && g.busy) {
                n.workers++;
            }
        }
    }

    private void close(int e, ResourceNode n) {
        if (n.radius <= 0f) {
            return;
        }
        Closed c = new Closed();
        c.ref = world().ref(e);
        world().transforms().getWorldPosition(e, at);
        c.x = at.x;
        c.z = at.z;
        c.radius = n.radius;
        closed.add(c);
        moving.grid().addObstacle(c.x, c.z, c.radius);
    }

    private ResourceNode node(EntityRef ref) {
        int e = ref == null ? World.NONE : ref.entity(world());
        return e == World.NONE ? null : world().get(e, ResourceNode.class);
    }

    @Override
    protected void process(int e, float delta) {
        Gatherer g = world().get(e, Gatherer.class);
        OrderQueue q = world().get(e, OrderQueue.class);
        Order now = q.now();
        if (g.serial != q.serial()) {
            g.serial = q.serial();
            stop(e, g);
            g.skip.clear();
            g.wait = 0f;
            if (now != null && now.is(GATHER)) {
                begin(e, g, now);
                now = q.now();
            }
        }
        Health h = world().get(e, Health.class);
        if (now == null || h != null && h.dead) {
            return;
        }
        Transform t = world().get(e, Transform.class);
        float x = t.position.x;
        float z = t.position.z;
        if (now.is(DELIVER)) {
            if (g.carried == 0) {
                stop(e, g);
                orders.done(e);
            } else {
                bring(e, g, x, z, delta);
            }
        } else if (now.is(GATHER)) {
            boolean other = g.carried > 0 && !g.kind.equals(g.wanted);
            if (other || g.carried >= g.most || g.state == Gatherer.State.BRINGING && g.carried > 0) {
                bring(e, g, x, z, delta);
            } else {
                gather(e, g, x, z, delta);
            }
        }
    }

    /** From here on the order names a kind, as the node may be gone long before the order is done. */
    private void begin(int e, Gatherer g, Order now) {
        ResourceNode n = node(now.target());
        if (n != null) {
            g.wanted = n.kind;
            g.node = now.target();
            orders.change(e, Order.at(GATHER, now.x(), now.z()).with(n.kind));
        } else {
            g.wanted = now.detail();
            g.node = null;
        }
    }

    private void gather(int e, Gatherer g, float x, float z, float delta) {
        ResourceNode n = node(g.node);
        if (n == null || n.left <= 0 || g.state != Gatherer.State.WORKING && n.workers > n.places) {
            if (n != null && g.busy) {
                n.workers--;
            }
            g.wait -= delta;
            if (g.wait > 0f) {
                return;
            }
            boolean full = n != null && n.left > 0;
            g.node = next(e, g, x, z);
            n = node(g.node);
            if (n == null) {
                if (g.carried > 0 && !full) {   // the last of it
                    g.state = Gatherer.State.BRINGING;
                    world().get(e, Unit.class).aside = false;
                } else if (anyLeft(e, g, x, z)) {   // all are taken: until somebody leaves
                    g.wait = 0.5f;
                    g.state = Gatherer.State.WAITING;
                    g.busy = false;   // in nobody's way
                    g.goal = World.NONE;
                    moving.release(e);
                    world().get(e, Unit.class).aside = true;
                } else {
                    stop(e, g);
                    if (g.skip.isEmpty()) {
                        orders.done(e);
                    } else {
                        orders.failed(e);
                    }
                }
                return;
            }
            n.workers++;
            g.worked = 0f;
            world().get(e, Unit.class).aside = false;
        }
        int node = g.node.entity(world());
        world().transforms().getWorldPosition(node, at);
        float dx = at.x - x;
        float dz = at.z - z;
        float near = n.radius + REACH;
        g.busy = true;
        boolean behind = behind(e, g, node, (float) Math.sqrt(dx * dx + dz * dz) - near);
        if (dx * dx + dz * dz <= near * near || behind) {
            g.state = Gatherer.State.WORKING;
            moving.stand(e, at.x, at.z);
            g.worked += delta;
            if (g.worked >= g.seconds) {
                g.worked -= g.seconds;
                g.kind = n.kind;
                g.carried++;
                n.left--;
                if (n.left <= 0 && n.vanishes) {
                    world().destroy(node);
                }
            }
        } else {
            g.state = Gatherer.State.GOING;
            moving.walk(e, at.x, at.z, near - 0.1f);
            if (moving.failed(e)) {
                g.skip.add(g.node);
                g.node = null;
                n.workers--;
            }
        }
    }

    /** Whether it is as near as those who stand in front let it. */
    private boolean behind(int e, Gatherer g, int place, float gap) {
        boolean there = g.goal == place && gap < 2f && moving.arrived(e);
        g.goal = place;
        return there;
    }

    private void bring(int e, Gatherer g, float x, float z, float delta) {
        Team team = world().get(e, Team.class);
        int side = team == null ? 0 : team.id;
        int store = buildings.store(side, g.kind, x, z);
        g.busy = true;
        if (store == World.NONE) {
            g.state = Gatherer.State.BRINGING;
            moving.stand(e, Float.NaN, Float.NaN);
            return;
        }
        float gap = buildings.gap(store, x, z);
        boolean behind = behind(e, g, store, gap - REACH);
        if (gap <= REACH || behind) {
            g.carried -= stocks.of(side).add(g.kind, g.carried);
            if (g.carried == 0) {
                g.kind = "";
                g.state = Gatherer.State.GOING;
            } else {   // the store is full
                moving.stand(e, Float.NaN, Float.NaN);
            }
            return;
        }
        g.state = Gatherer.State.BRINGING;
        if (buildings.beside(store, x, z, spot)) {
            moving.walk(e, spot.x, spot.y, 0.4f);
        }
    }

    /** The nearest node of the kind with a free place. */
    private EntityRef next(int e, Gatherer g, float x, float z) {
        int best = World.NONE;
        float least = Float.MAX_VALUE;
        IntArray all = nodes.entities();
        for (int i = 0; i < all.size; i++) {
            int o = all.get(i);
            ResourceNode n = world().get(o, ResourceNode.class);
            if (n.workers < n.places && fits(e, g, o, n, x, z) && far < least) {
                least = far;
                best = o;
            }
        }
        return best == World.NONE ? null : world().ref(best);
    }

    private boolean anyLeft(int e, Gatherer g, float x, float z) {
        IntArray all = nodes.entities();
        for (int i = 0; i < all.size; i++) {
            if (fits(e, g, all.get(i), world().get(all.get(i), ResourceNode.class), x, z)) {
                return true;
            }
        }
        return false;
    }

    /** Whether it may go there; {@link #far} is how far it is then. */
    private boolean fits(int e, Gatherer g, int node, ResourceNode n, float x, float z) {
        if (n.left <= 0 || !world().isAlive(node) || !n.kind.equals(g.wanted)) {
            return false;
        }
        world().transforms().getWorldPosition(node, at);
        float dx = at.x - x;
        float dz = at.z - z;
        far = dx * dx + dz * dz;
        OrderQueue q = world().get(e, OrderQueue.class);
        float ox = at.x - q.now().x();
        float oz = at.z - q.now().z();
        if (far > look * look && ox * ox + oz * oz > look * look) {
            return false;
        }
        for (int i = 0; i < g.skip.size; i++) {
            if (g.skip.get(i).entity(world()) == node) {
                return false;
            }
        }
        Team team = world().get(e, Team.class);
        FogOfWar fog = fogs == null ? null : fogs.of(team == null ? 0 : team.id);
        return fog == null || fog.knows(node);
    }

    private void stop(int e, Gatherer g) {
        if (g.state == Gatherer.State.WAITING) {
            world().get(e, Unit.class).aside = false;
        }
        g.state = Gatherer.State.NOTHING;
        g.node = null;
        g.worked = 0f;
        if (g.busy) {
            g.busy = false;
            g.goal = World.NONE;
            moving.release(e);
        }
    }

    @Override
    protected void end() {
        for (int i = closed.size - 1; i >= 0; i--) {
            Closed c = closed.get(i);
            if (!c.ref.isAlive(world())) {
                moving.grid().removeObstacle(c.x, c.z, c.radius);
                closed.removeIndex(i);
            }
        }
    }
}
