package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** On a building until it is finished (F3-148). */
@PublicApi
public final class Construction {
    /** 0 to 1. */
    public float progress;
    /** Runtime: how many worked on it in the last step. */
    public int workers;

    float work;
    int working;
    float healthLeft;
}
