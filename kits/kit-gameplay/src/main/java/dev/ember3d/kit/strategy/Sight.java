package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** Sees the ground around it for its team (F3-147): {@link FogOfWar}. */
@PublicApi
public final class Sight {
    @FieldHelp(value = "how far it sees", unit = "m", min = 1f, max = 40f)
    public float radius = 10f;
}
