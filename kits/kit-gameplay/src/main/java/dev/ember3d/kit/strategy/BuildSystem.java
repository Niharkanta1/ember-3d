package dev.ember3d.kit.strategy;

import com.badlogic.gdx.math.Vector2;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.selection.Order;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Orders;
import java.util.Objects;

/**
 * Carries out the order {@link #BUILD} (F3-148), in fixed steps: a {@link Builder} goes to the site and works on it,
 * and when it is finished on the next one near it. Add it after {@link Orders} and before {@link GroupMoveSystem}.
 */
@PublicApi
public final class BuildSystem extends EntitySystem {

    /** Works on a site: {@code Order.to(BuildSystem.BUILD, site, x, z)}. */
    public static final String BUILD = "build";
    /** From this near to its wall. */
    private static final float REACH = 1.2f;
    /** How far it goes to the next site by itself. */
    private static final float NEXT = 12f;

    private final Orders orders;
    private final GroupMoveSystem moving;
    private final Buildings buildings;
    private final Vector2 spot = new Vector2();

    public BuildSystem(World world, Orders orders, GroupMoveSystem moving, Buildings buildings) {
        super(Phase.FIXED, world.family(Builder.class, Unit.class, OrderQueue.class));
        this.orders = Objects.requireNonNull(orders, "orders");
        this.moving = Objects.requireNonNull(moving, "moving");
        this.buildings = Objects.requireNonNull(buildings, "buildings");
        orders.only(BUILD, Builder.class);
    }

    @Override
    protected void process(int e, float delta) {
        Builder b = world().get(e, Builder.class);
        OrderQueue q = world().get(e, OrderQueue.class);
        Health h = world().get(e, Health.class);
        if (b.serial != q.serial()) {
            b.serial = q.serial();
            stop(e, b);
            b.wait = 0f;
        }
        Order now = q.now();
        if (now == null || !now.is(BUILD) || h != null && h.dead) {
            return;
        }
        Transform t = world().get(e, Transform.class);
        int site = now.target() == null ? World.NONE : now.target().entity(world());
        if (site == World.NONE || buildings.finished(site) || buildings.type(site) == null) {
            boolean worked = site != World.NONE && buildings.finished(site);
            Team team = world().get(e, Team.class);
            int next = buildings.site(team == null ? 0 : team.id, t.position.x, t.position.z, NEXT);
            if (next == World.NONE) {
                stop(e, b);
                if (worked || site == World.NONE) {
                    orders.done(e);
                } else {
                    orders.failed(e);
                }
                return;
            }
            Transform to = world().get(next, Transform.class);
            orders.change(e, Order.to(BUILD, world().ref(next), to.position.x, to.position.z));
            site = next;
        }
        Transform at = world().get(site, Transform.class);
        b.busy = true;
        float gap = buildings.gap(site, t.position.x, t.position.z);
        boolean behind = b.goal == site && gap < REACH + 2f && moving.arrived(e);   // others stand in front
        b.goal = site;
        if (gap <= REACH || behind) {
            moving.stand(e, at.position.x, at.position.z);
            buildings.work(site, delta * b.speed);
        } else if (buildings.beside(site, t.position.x, t.position.z, spot)) {
            moving.walk(e, spot.x, spot.y, 0.4f);
            if (moving.failed(e)) {
                b.wait += delta;
                if (b.wait > 2f) {
                    stop(e, b);
                    orders.failed(e);
                }
            }
        }
    }

    private void stop(int e, Builder b) {
        if (b.busy) {
            b.busy = false;
            b.goal = World.NONE;
            moving.release(e);
        }
    }
}
