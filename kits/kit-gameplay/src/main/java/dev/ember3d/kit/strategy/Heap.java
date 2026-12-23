package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** Goods on the ground (F3-149), until somebody brings them to a store. */
@PublicApi
public final class Heap {
    @FieldHelp("a resource of buildings.json")
    public String kind = "";
    @FieldHelp(value = "how much lies there", min = 0f)
    public int amount;
}
