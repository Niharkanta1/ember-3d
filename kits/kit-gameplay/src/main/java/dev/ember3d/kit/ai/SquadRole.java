package dev.ember3d.kit.ai;

import dev.ember3d.core.PublicApi;

/** What one of a {@link Squad} does (F3-130). */
@PublicApi
public enum SquadRole {
    /** Stays in cover and shoots from time to time. */
    HOLD,
    /** Hides half as long. */
    SUPPRESS,
    /** Goes to another side of the target, from cover to cover. */
    FLANK
}
