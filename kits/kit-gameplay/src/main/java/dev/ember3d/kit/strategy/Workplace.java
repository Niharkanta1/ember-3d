package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.ObjectIntMap;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/** Where something is made by a {@link Recipe} (F3-149). On a building it works when the building is finished. */
@PublicApi
public final class Workplace {
    @FieldHelp("its name in work.json")
    public String recipe = "";
    @FieldHelp(value = "how many can work there at once", min = 1f)
    public int places = 1;
    @FieldHelp(value = "stops when the stores have so many of the first thing it makes; 0 never stops", min = 0f)
    public int until;
    @FieldHelp("nobody works there while it is so, as in a field in winter; what was made is still fetched")
    public boolean closed;

    // Runtime state of JobBoard.
    final ObjectIntMap<String> in = new ObjectIntMap<>();
    final ObjectIntMap<String> out = new ObjectIntMap<>();
    /** On the way here, and spoken for by those who come to fetch it. */
    final ObjectIntMap<String> coming = new ObjectIntMap<>();
    final ObjectIntMap<String> going = new ObjectIntMap<>();
    float empty;

    /** How much of something lies there to be used. */
    public int has(String resource) {
        return in.get(resource, 0);
    }

    /** How much of what was made waits there to be fetched. */
    public int made(String resource) {
        return out.get(resource, 0);
    }
}
