package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** What a unit or a building is protected by (F3-147): a column of the {@link DamageTable}. */
@PublicApi
public final class Armour {
    @FieldHelp("a column of damage.json: cloth, iron, stone")
    public String kind = "none";
}
