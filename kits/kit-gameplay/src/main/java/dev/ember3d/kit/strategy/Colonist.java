package dev.ember3d.kit.strategy;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * Somebody who lives by themselves (F3-149): eats, sleeps, and takes work from the {@link JobBoard}. {@link
 * ColonistSystem} drives it. It needs a {@link Unit} too.
 */
@PublicApi
public final class Colonist {

    /** What it is doing, for its animation. */
    public enum State { IDLE, WALKING, WORKING, CARRYING, EATING, SLEEPING, RESTING }

    @FieldHelp("how good it is at a kind of work, 1 for the usual: build 1.5, cook 0.7")
    public String skills = "";
    @FieldHelp(value = "how much it carries at once", min = 1f)
    public int most = 8;
    /** Needs: 1 is content, 0 is the worst. */
    @FieldHelp(value = "1 is full", min = 0f, max = 1f)
    public float food = 1f;
    @FieldHelp(value = "1 is awake", min = 0f, max = 1f)
    public float rest = 1f;
    @FieldHelp(value = "1 is happy", min = 0f, max = 1f)
    public float joy = 1f;

    /** Runtime. */
    public State state = State.IDLE;
    /** Runtime: what it carries. */
    public String kind = "";
    public int carried;
    /** Runtime: hours without any food. */
    public float starving;

    Job job;
    int step;
    float worked;
    float idle;
    float think;
    int comfort = -1;
    boolean walking;
    int goal = -1;

    /** Its work now; null for none. */
    public Job job() {
        return job;
    }

    /** The bed or the inn it uses or is on its way to; -1 for none. */
    public int comfort() {
        return comfort;
    }

    /** From the needs, 0 to 1. */
    public float mood() {
        return 0.4f * food + 0.35f * rest + 0.25f * joy;
    }

    /** No food for hours: it walks and works at half its speed. */
    public boolean weak() {
        return starving > 6f;
    }

    /** How good it is at a kind of work; 1 if {@link #skills} does not name it. */
    public float skill(String work) {
        int at = skills.indexOf(work);
        while (at >= 0) {
            int end = at + work.length();
            boolean whole = (at == 0 || skills.charAt(at - 1) == ' ' || skills.charAt(at - 1) == ',')
                    && end < skills.length() && skills.charAt(end) == ' ';
            if (whole) {
                int stop = skills.indexOf(',', end);
                try {
                    return Float.parseFloat(skills.substring(end, stop < 0 ? skills.length() : stop).trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("Colonist.skills: \"" + skills + "\" must be like "
                            + "\"build 1.5, cook 0.7\"", e);
                }
            }
            at = skills.indexOf(work, end);
        }
        return 1f;
    }
}
