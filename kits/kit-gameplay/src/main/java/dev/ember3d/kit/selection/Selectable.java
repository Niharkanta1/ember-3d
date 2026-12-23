package dev.ember3d.kit.selection;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** Can be clicked (F3-145): a unit, a building, a tree. Its team is {@code kit.common}'s {@code Team}. */
@PublicApi
public final class Selectable {
    /** What it is, such as {@code "archer"} or {@code "tree"}: for a double click and for what an order means. */
    @FieldHelp("what it is: archer, tree")
    public String kind = "unit";
    @FieldHelp(value = "of the upright cylinder that is clicked", unit = "m", min = 0.05f)
    public float radius = 0.5f;
    @FieldHelp(value = "of the upright cylinder that is clicked", unit = "m", min = 0.05f)
    public float height = 1.8f;
    /** 0 for buildings, which a frame leaves out when it holds others; higher ones come first in the selection. */
    @FieldHelp(value = "0 building, 1 worker, 2 soldier", min = 0f)
    public int priority = 1;
    /** Runtime: cannot be clicked now, for example in the fog of war. */
    public boolean hidden;
}
