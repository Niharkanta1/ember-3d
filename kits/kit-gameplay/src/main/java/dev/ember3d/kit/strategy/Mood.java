package dev.ember3d.kit.strategy;

import dev.ember3d.core.PublicApi;

/** What a unit without a fight in its orders does about enemies (F3-147). */
@PublicApi
public enum Mood {
    /** Goes for whom it sees. */
    AGGRESSIVE,
    /** Goes for them too, but not far from its place, and back to it. */
    DEFENSIVE,
    /** Fights whom it can reach from where it stands. */
    HOLD
}
