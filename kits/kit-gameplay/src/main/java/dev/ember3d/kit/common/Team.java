package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/** A team or faction (F-021): hit boxes never hurt their own team. Entities without one are team 0. */
@PublicApi
public final class Team {
    public int id;

    /** The team of an entity: its {@link Team}, or 0. */
    static int of(dev.ember3d.ecs.World world, int entity) {   // used by Phase 2's hit and zone systems
        return world.has(entity, Team.class) ? world.get(entity, Team.class).id : 0;
    }
}
