package dev.ember3d.render.internal;

import dev.ember3d.render.DetailLevels;

/** Which level of a {@link DetailLevels} to draw (F3-143). */
final class DetailChoice {

    static final int GONE = 3;
    /** So much larger than the limit it must be to change back. */
    static final float BACK = 1.1f;

    private DetailChoice() {
    }

    /** The level for a model that takes this share of the screen's height, after {@code d.level}. */
    static int level(DetailLevels d, float share) {
        for (int l = GONE; l > 0; l--) {
            float limit = l == GONE ? d.goneBelow : l == 2 ? d.far == null ? 0f : d.farBelow
                    : d.middle == null ? 0f : d.middleBelow;
            if (share < (d.level >= l ? limit * BACK : limit)) {
                return l;
            }
        }
        return 0;
    }

    /** The asset of a level, or null for the model's own. */
    static String asset(DetailLevels d) {
        return d.level == 1 ? d.middle : d.level == 2 ? d.far : null;
    }

    /** The asset that casts the shadow, one level simpler; null for the one that is drawn. */
    static String shadowAsset(DetailLevels d) {
        return d.level == 0 && d.middle != null ? d.middle : d.far;
    }
}
