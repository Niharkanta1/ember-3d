package dev.ember3d.kit.common;

import dev.ember3d.collision.TriggerEntered;
import dev.ember3d.collision.TriggerExited;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.util.Objects;

/**
 * Turns {@code ember.collision}'s trigger events into {@link ZoneEntered} and {@link ZoneExited} for entities that
 * pass a {@link TriggerZone}'s filters (F3-029; Ember2D F-021). It subscribes when created, so create it in a scene's
 * {@code enter}: the subscriptions then belong to the scene. It does no per-entity work.
 */
@PublicApi
public final class TriggerZoneSystem extends EntitySystem {

    private final EventBus events;

    public TriggerZoneSystem(World world, EventBus events) {
        super(Phase.FIXED, world.family(TriggerZone.class));
        this.events = Objects.requireNonNull(events, "events");
        events.on(TriggerEntered.class, e -> entered(e.trigger(), e.entity()));
        events.on(TriggerExited.class, e -> exited(e.trigger(), e.entity()));
    }

    @Override
    protected void process(int entity, float delta) {
        // all work happens in the event handlers
    }

    private void entered(int zone, int entity) {
        TriggerZone z = zone(zone);
        if (z == null || (z.once && z.fired) || !passes(z, entity)) {
            return;
        }
        if (z.once) {
            z.fired = true;
        }
        events.publish(new ZoneEntered(zone, entity, name(zone)));
    }

    private void exited(int zone, int entity) {
        TriggerZone z = zone(zone);
        if (z == null || (z.once && z.fired) || !passes(z, entity)) {
            return;
        }
        events.publish(new ZoneExited(zone, entity, name(zone)));
    }

    private TriggerZone zone(int zone) {
        return world().isAlive(zone) ? world().get(zone, TriggerZone.class) : null;
    }

    private boolean passes(TriggerZone z, int entity) {
        World world = world();
        if (!world.isAlive(entity)) {
            return false;
        }
        if (!z.tag.isEmpty() && !world.hasTag(entity, z.tag)) {
            return false;
        }
        return z.team < 0 || Team.of(world, entity) == z.team;
    }

    private String name(int zone) {
        String name = world().name(zone);
        return name == null ? "" : name;
    }
}
