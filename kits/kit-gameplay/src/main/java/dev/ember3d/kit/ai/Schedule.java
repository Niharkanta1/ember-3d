package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Somebody has a day (F3-136): {@link Schedules} knows where they should be, and the state of {@link Brains#schedule}
 * takes them there. Needs a {@link Walker} and a {@link Brain}. From data: {@code "Schedule": { "id": "smith" }}.
 */
@PublicApi
public final class Schedule {

    /** The {@code id} in its schedule file, see {@link DayPlan}. */
    public String id = "";

    // ---- written by Schedules ----
    /** What {@link #plan} was looked up for. */
    String known;
    DayPlan plan;
    /** When what is due began, see {@link DayPlan#since}. */
    int since = Integer.MIN_VALUE;
    DayPlan.Entry due;
    /** Its place is in this map. */
    boolean here;
    Schedules.Place place;
    /** Its seat there, or -1: it stands near. */
    int seat = -1;
    /** Where it should stand, if {@link #placed}, and where it looks then. */
    boolean placed;
    final Vector3 spot = new Vector3();
    final Vector3 facing = new Vector3();
    /** By which spawn point it left, or would have, for coming back. */
    String door = "";
    Schedules.Away away;

    // ---- written by the brain's state ----
    /** It is at the door, or has none. */
    boolean leaving;
    boolean there;
    /** What it played before, on its layer. */
    boolean plays;
    String maskBefore;
    float arrivalBefore = -1f;
}
