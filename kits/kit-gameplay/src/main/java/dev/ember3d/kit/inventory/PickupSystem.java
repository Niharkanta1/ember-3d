package dev.ember3d.kit.inventory;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.common.Despawn;

/**
 * Takes pickups (F3-046), in {@code UPDATE} on scaled time: each {@link Pickup} (a top-level entity) flies towards the
 * nearest {@link Collector} within its magnet radius and, within its pickup radius, goes into the collector's
 * {@link Inventory}: {@link ItemTaken} is published and the pickup despawns. What does not fit stays on the ground.
 * Distances are horizontal.
 */
@PublicApi
public final class PickupSystem extends EntitySystem {

    private final EventBus events;
    private final ItemCatalog catalog;
    private final Family collectors;
    private final Vector3 at = new Vector3();

    public PickupSystem(World world, EventBus events, ItemCatalog catalog) {
        super(Phase.UPDATE, world.family(Pickup.class, Transform.class));
        this.events = events;
        this.catalog = catalog;
        this.collectors = world.family(Collector.class, Inventory.class);
    }

    @Override
    protected void process(int entity, float delta) {
        Pickup p = world().get(entity, Pickup.class);
        Vector3 pos = world().get(entity, Transform.class).position;
        int nearest = -1;
        float best = Float.MAX_VALUE;
        float nx = 0f;
        float nz = 0f;
        IntArray all = collectors.entities();
        for (int i = 0; i < all.size; i++) {
            int c = all.get(i);
            world().transforms().getWorldPosition(c, at);
            float dx = at.x - pos.x;
            float dz = at.z - pos.z;
            float d2 = dx * dx + dz * dz;
            if (d2 < best) {
                best = d2;
                nearest = c;
                nx = at.x;
                nz = at.z;
            }
        }
        if (nearest < 0) {
            return;
        }
        if (p.radius > 0f && best <= p.radius * p.radius) {
            int fitted = world().get(nearest, Inventory.class).add(catalog, p.item, p.count);
            if (fitted > 0) {
                p.count -= fitted;
                events.publish(new ItemTaken(nearest, p.item, fitted));
            }
            if (p.count <= 0) {
                Despawn.despawn(world(), entity);
            }
            return;
        }
        if (best <= p.magnetRadius * p.magnetRadius && delta > 0f) {
            float d = (float) Math.sqrt(best);
            float step = Math.min(d, p.magnetSpeed * delta);
            pos.x += (nx - pos.x) / d * step;
            pos.z += (nz - pos.z) / d * step;
        }
    }
}
