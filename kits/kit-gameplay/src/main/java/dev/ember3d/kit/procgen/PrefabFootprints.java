package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * The room a prefab takes on the ground, for the {@link Scatterer} (F3-079). {@code kit-physics}'s
 * {@code PhysicsFootprints} reads it from each prefab's {@code RigidBody} (ARCHITECTURE.md rule 8).
 */
@PublicApi
public interface PrefabFootprints {

    /**
     * A prefab's footprint.
     *
     * @param radius the circle around the shape seen from above, in metres
     * @param height the shape's height
     * @param lift how far above the ground the entity's origin stands when the shape's bottom touches it
     */
    record Footprint(float radius, float height, float lift) {
    }

    /**
     * The footprint of {@code prefab}.
     *
     * @throws IllegalArgumentException if there is no such prefab or its shape has no footprint
     */
    Footprint footprint(String prefab);
}
