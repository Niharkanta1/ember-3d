package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/** What an agent of a {@link NavCrowd} is doing. */
@PublicApi
public enum CrowdState {
    /** It has no target, or no place in a full crowd. */
    IDLE,
    MOVING,
    /** It stands at its target. */
    ARRIVED,
    /** It is taken over an off-mesh link, or waits for {@link NavCrowd#finishLink}. */
    ON_LINK,
    /** Its target cannot be reached: it goes to the nearest point and stops. Or it is not on the mesh itself. */
    NO_WAY
}
