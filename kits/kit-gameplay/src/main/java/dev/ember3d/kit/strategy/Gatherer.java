package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/** Brings resources to the stores of its team (F3-148), by the order {@link GatherSystem#GATHER}. */
@PublicApi
public final class Gatherer {

    /** What it is doing, for its animation. */
    public enum State { NOTHING, GOING, WORKING, BRINGING, WAITING }

    @FieldHelp(value = "how much it carries at once", min = 1f)
    public int most = 10;
    @FieldHelp(value = "how long it works for one piece", unit = "s", min = 0.05f)
    public float seconds = 0.8f;

    /** Runtime: what it carries, and how much. */
    public String kind = "";
    public int carried;
    /** Runtime. */
    public State state = State.NOTHING;

    int serial = -1;
    String wanted = "";
    EntityRef node;
    float worked;
    float wait;
    boolean busy;
    int goal = -1;
    final Array<EntityRef> skip = new Array<>(4);

    /** The node it works at or goes to, or null. */
    public EntityRef node() {
        return node;
    }
}
