package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** Can put up buildings (F3-148), by the order {@link BuildSystem#BUILD}. */
@PublicApi
public final class Builder {
    @FieldHelp(value = "1 builds in the time that buildings.json names", min = 0f)
    public float speed = 1f;

    int serial = -1;
    boolean busy;
    float wait;
    int goal = -1;
}
