package dev.ember3d.kit.common;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * Somebody who lies down at no health instead of being gone, and whom a friend can help up (F3-182): one of the same
 * {@link Team} who also has this component stands still beside them. Needs {@link Health}; {@link DownedSystem} does
 * the rest and holds the {@link Intent} of who lies.
 */
@PublicApi
public final class Downed {

    /** How long they can be helped; time does not pass while somebody does. */
    @FieldHelp(value = "until nobody can help any more", unit = "s", min = 0f)
    public float seconds = 20f;
    /** How long it takes to help them up. */
    @FieldHelp(value = "a friend beside them takes to help", unit = "s", min = 0f)
    public float helpSeconds = 3f;
    /** The share of the full health they stand up with. */
    @FieldHelp(value = "share of the health after standing up", min = 0f, max = 1f)
    public float health = 1f / 3f;
    /** How near a friend has to be, over the ground. */
    @FieldHelp(value = "of who helps", unit = "m", min = 0f)
    public float reach = 1.6f;
    /** Nothing hurts them for so long after they stand up. */
    @FieldHelp(value = "unhurt after standing up", unit = "s", min = 0f)
    public float safeSeconds = 1.5f;

    // ---- state, written by DownedSystem ----
    /** They lie, and can be helped while {@link #left} is above 0. */
    public boolean down;
    /** Seconds in which they can still be helped. */
    public float left;
    /** How far the help is, 0 to 1; it goes back while nobody helps. */
    public float helped;
    /** Who is helping, or {@link World#NONE}. */
    public int helper = World.NONE;

    /** Whether this one is helping them up now. */
    public boolean isBeingHelped(int by) {
        return down && helper == by && by != World.NONE;
    }

    /** Where they were in the last step, for whether they stand still. */
    float lastX = Float.NaN;
    float lastZ;
    boolean still;
}
