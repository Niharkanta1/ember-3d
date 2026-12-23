package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** A person drives this {@link Vehicle} (F3-138): the names of the input that {@link PlayerDriverSystem} reads. */
@PublicApi
public final class PlayerDriver {

    /** A 2D axis whose X steers. */
    public String steerAxis = "move";
    /** Also with the Y of {@link #steerAxis} when set: up is gas, down is brake. */
    public boolean pedalsOnAxis;
    public String gas = "gas";
    public String brake = "brake";
    public String handBrake = "handbrake";
    /** Gas by itself when nobody brakes, for fingers. */
    public boolean autoGas;
    /** How fast the steering follows a key, all the way in a second is 1. Sticks are not slowed much by 4 and more. */
    public float steerRate = 4f;
    /** The same back to the middle. */
    public float returnRate = 6f;
    /** Bends a stick's way: 1 as it is, 2 finer in the middle. */
    public float curve = 1.4f;
}
