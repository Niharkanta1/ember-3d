package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** A tree, a rock, a field: something a {@link Gatherer} takes from (F3-148). */
@PublicApi
public final class ResourceNode {
    @FieldHelp("a resource of buildings.json: wood, gold")
    public String kind = "wood";
    @FieldHelp(value = "how much is left in it", min = 0f)
    public int left = 100;
    @FieldHelp(value = "how many can work at it at once", min = 1f)
    public int places = 4;
    @FieldHelp(value = "units cannot walk so near to its middle; 0 lets them walk over it", unit = "m", min = 0f)
    public float radius = 0.6f;
    @FieldHelp("whether it goes away when nothing is left")
    public boolean vanishes = true;

    /** Runtime: how many work at it or are on their way. */
    public int workers;

    boolean met;
}
