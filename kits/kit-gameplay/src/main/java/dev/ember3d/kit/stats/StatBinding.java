package dev.ember3d.kit.stats;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Connects an attribute to a component field (F3-045), registered on {@link StatsSystem#bind}: the system reads the
 * attribute's base from the field and writes its computed value back, so the kit that owns the field needs no change.
 */
@PublicApi
public interface StatBinding {

    /** The field's value, or {@code Float.NaN} when the entity does not have the component (yet). */
    float read(World world, int entity);

    /** Sets the field; an int field rounds to nearest. Called only when the entity has the component. */
    void write(World world, int entity, float value);
}
