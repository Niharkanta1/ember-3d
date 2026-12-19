package dev.ember3d.kit.physics;

import dev.ember3d.core.PublicApi;

/** How {@link HeightAim} reads the pointer and the stick (F3-075, F3-084). */
@PublicApi
public enum AimMode {

    /** The pointer aims on the plane at the gun's height, unless it is on a target. */
    LEVEL,
    /** The pointer aims at the ground or target under it. */
    UNDER_POINTER,
    /** As {@link #UNDER_POINTER}, and a stick goes to the target nearest to its way, on any height. The default. */
    UNDER_POINTER_AND_SNAP
}
