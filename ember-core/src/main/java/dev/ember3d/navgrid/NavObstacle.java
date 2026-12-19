package dev.ember3d.navgrid;

import dev.ember3d.core.PublicApi;

/**
 * Something that stands in the way on a {@link NavGrid} and may move or go (F3-086), such as a crate:
 * {@link NavObstacles} blocks the cells around the entity.
 */
@PublicApi
public final class NavObstacle {
    /** The circle it takes on the ground, metres. */
    public float radius = 0.5f;

    /** Where it blocks the grid now. */
    int entity = -1;
    boolean placed;
    float x;
    float z;
    float reach;

    public NavObstacle() {
    }

    public NavObstacle(float radius) {
        this.radius = radius;
    }
}
