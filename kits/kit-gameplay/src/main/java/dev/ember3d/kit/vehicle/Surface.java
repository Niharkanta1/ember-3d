package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** What tyres find on a body (F3-138), beside its {@code RigidBody}. A body without one is dry road. */
@PublicApi
public final class Surface {

    /** Times the grip of the wheel: grass 0.6, ice 0.15. */
    public float grip = 1f;
    /** Slows whoever drives on it, by this part of their speed in a second: grass 0.4, sand 1. */
    public float drag;
}
