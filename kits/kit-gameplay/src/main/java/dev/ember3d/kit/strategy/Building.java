package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A building (F3-148). {@link Buildings} adds it to what it places; put on an object of a map, it is one that stands
 * there finished from the beginning.
 */
@PublicApi
public final class Building {
    @FieldHelp("its name in buildings.json")
    public String type = "";
}
