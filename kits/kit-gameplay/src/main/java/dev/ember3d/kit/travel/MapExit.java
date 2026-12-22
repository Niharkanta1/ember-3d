package dev.ember3d.kit.travel;

import dev.ember3d.core.PublicApi;
import dev.ember3d.core.FieldHelp;

/**
 * A way out of the map (F3-126): what passes the {@code TriggerZone} of the same object goes to another map. The zone
 * needs its trigger as always, and should have a tag or a team, or a rolling barrel would leave too.
 */
@PublicApi
public final class MapExit {
    @FieldHelp("the map it leads to")
    public String map = "";
    @FieldHelp("the tag of the spawn point there; \"player\" if empty")
    public String arrival = "";
}
