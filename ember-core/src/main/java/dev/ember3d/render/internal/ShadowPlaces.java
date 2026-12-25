package dev.ember3d.render.internal;

import java.util.Arrays;

/**
 * Which lamps get one of the few places for a shadow (F3-155): those that matter most. One that has a place keeps it
 * until another matters clearly more, and shadows come and go over a moment, so that none flickers. Allocates nothing
 * once the arrays have grown.
 */
final class ShadowPlaces {

    /** How much more another lamp must matter to take a place. */
    static final float HOLD = 1.3f;
    /** Parts of a shadow that come or go in a second. */
    static final float SPEED = 4f;
    static final int NONE = -1;

    private final int[] holder;
    private final float[] strength;
    private int[] lamps = new int[16];
    private float[] scores = new float[16];
    private boolean[] chosen = new boolean[16];
    private int count;
    /** Lamps that were seen without a shadow in the last frame though they want one. */
    private int[] without = new int[16];
    private int withoutCount;

    ShadowPlaces(int places) {
        holder = new int[places];
        strength = new float[places];
        clear();
    }

    /** Takes every place back. */
    void clear() {
        Arrays.fill(holder, NONE);
        Arrays.fill(strength, 0f);
        withoutCount = 0;
        count = 0;
    }

    void begin() {
        count = 0;
    }

    /** A lamp in this frame that wants a shadow; {@code score} is how much it matters. */
    void offer(int lamp, float score) {
        if (!(score > 0f)) {
            return;
        }
        if (count == lamps.length) {
            lamps = Arrays.copyOf(lamps, count * 2);
            scores = Arrays.copyOf(scores, count * 2);
            chosen = Arrays.copyOf(chosen, count * 2);
        }
        lamps[count] = lamp;
        scores[count++] = place(lamp) == NONE ? score : score * HOLD;
    }

    /**
     * Gives the places out.
     *
     * @param limit how many of them may be used
     * @param delta seconds since the last frame
     * @param now without coming and going (a cut, a picture of its own)
     */
    void assign(int limit, float delta, boolean now) {
        int most = Math.min(limit, holder.length);
        Arrays.fill(chosen, 0, count, false);
        for (int n = 0; n < most; n++) {
            int best = NONE;
            for (int i = 0; i < count; i++) {
                if (!chosen[i] && (best == NONE || scores[i] > scores[best]
                        || scores[i] == scores[best] && lamps[i] < lamps[best])) {
                    best = i;
                }
            }
            if (best == NONE) {
                break;
            }
            chosen[best] = true;
        }
        float change = delta * SPEED;
        for (int p = 0; p < holder.length; p++) {
            if (holder[p] == NONE) {
                continue;
            }
            int at = indexOf(holder[p]);
            if (at != NONE && chosen[at]) {
                strength[p] = now ? 1f : Math.min(1f, strength[p] + change);
            } else {
                strength[p] -= change;
                if (now || at == NONE || strength[p] <= 0f) {   // gone, dark or out of sight: nobody sees it go
                    holder[p] = NONE;
                    strength[p] = 0f;
                }
            }
        }
        for (int i = 0; i < count; i++) {
            if (!chosen[i] || place(lamps[i]) != NONE) {
                continue;
            }
            for (int p = 0; p < most; p++) {
                if (holder[p] == NONE) {
                    holder[p] = lamps[i];
                    strength[p] = now || !wasWithout(lamps[i]) ? 1f : Math.min(1f, change);
                    break;
                }
            }
        }
        withoutCount = 0;
        for (int i = 0; i < count && !now; i++) {
            if (place(lamps[i]) == NONE) {
                if (withoutCount == without.length) {
                    without = Arrays.copyOf(without, withoutCount * 2);
                }
                without[withoutCount++] = lamps[i];
            }
        }
    }

    private int indexOf(int lamp) {
        for (int i = 0; i < count; i++) {
            if (lamps[i] == lamp) {
                return i;
            }
        }
        return NONE;
    }

    private boolean wasWithout(int lamp) {
        for (int i = 0; i < withoutCount; i++) {
            if (without[i] == lamp) {
                return true;
            }
        }
        return false;
    }

    /** The lamp in a place, or {@link #NONE}. */
    int holder(int place) {
        return holder[place];
    }

    /** The place of a lamp, or {@link #NONE}. */
    int place(int lamp) {
        for (int p = 0; p < holder.length; p++) {
            if (holder[p] == lamp) {
                return p;
            }
        }
        return NONE;
    }

    /** How much of a place's shadow there is, 0 to 1. */
    float strength(int place) {
        return strength[place];
    }

    int size() {
        return holder.length;
    }

    /** How much a lamp matters: its light, and how large its reach is on the screen. */
    static float score(float light, float importance, float range, float away) {
        float part = range / (range + away);
        return light * importance * part * part;
    }
}
