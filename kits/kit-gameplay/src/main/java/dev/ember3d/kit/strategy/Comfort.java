package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** A bed, a fire, a tavern (F3-149): colonists go there to rest or for joy. On a building it counts when finished. */
@PublicApi
public final class Comfort {

    /** What it is good for. */
    public enum Need { REST, JOY }

    public Need need = Need.REST;
    @FieldHelp(value = "how many can use it at once", min = 1f)
    public int places = 1;
    @FieldHelp(value = "how much of the need it fills in an hour of the game", min = 0.01f)
    public float perHour = 0.14f;

    /** Runtime. */
    int used;
}
