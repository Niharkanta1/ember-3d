package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** Where a team begins on a map (F3-148): the game puts its first building and units there. */
@PublicApi
public final class StartPlace {
    @FieldHelp(value = "1 is the first team", min = 0f)
    public int team = 1;
}
