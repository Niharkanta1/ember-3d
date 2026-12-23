package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;
import dev.ember3d.navgrid.NavPath;

/**
 * Walks as part of a crowd (F3-146), moved by {@link GroupMoveSystem}: it writes the {@code Transform}, so a unit has
 * no body of its own. Give it an {@code OrderQueue} too, for orders.
 */
@PublicApi
public final class Unit {

    /** What it is doing. */
    public enum State { STANDING, WALKING, STUCK }

    @FieldHelp("its name in units.json; may be empty")
    public String type = "";
    @FieldHelp(value = "how fast it walks", unit = "m/s", min = 0f)
    public float speed = 3.5f;
    @FieldHelp(value = "the room it takes", unit = "m", min = 0.1f, max = 0.9f)
    public float radius = 0.4f;
    @FieldHelp(value = "how fast it turns", unit = "deg/s", min = 1f)
    public float turnRate = 540f;
    @FieldHelp(value = "0 stands in front, higher ones behind: archers 1", min = 0f)
    public int rank;

    /** Runtime: metres a second. */
    public float velocityX;
    public float velocityZ;
    /** Runtime. */
    public State state = State.STANDING;
    /** Runtime: a share of {@link #speed}, for the weak or the loaded. */
    public float pace = 1f;
    /** Runtime: others walk through it, such as somebody asleep in a house or busy at a bench. */
    public boolean aside;

    // Runtime state of GroupMoveSystem.
    boolean started;
    float yaw;
    float faceYaw = Float.NaN;
    int index;              // in the arrays of this step
    // by order, as part of a group
    Group group;
    int serial = -1;
    float slotX;
    float slotZ;
    boolean arrived;
    float best;
    float bestAge;
    // sent by a system, which goes before the group
    boolean own;
    boolean firm;
    float ownX;
    float ownZ;
    float within;
    boolean ownThere;
    boolean ownFailed;
    float ownBest;
    float ownAge;
    /** Seconds for which it slips through others, after they were in its way for too long. */
    float slips;
    NavPath path;
    int leg;
    int pathVersion = -1;
    boolean pathWanted;
    float lineAge;
    boolean lineClear;
}
