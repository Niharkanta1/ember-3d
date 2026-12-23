package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** What a {@link Vehicle} is to do (F3-138), whoever says so: a person, a {@code Driver} or a script. */
@PublicApi
public final class VehicleControl {

    /** Gas, 0 to 1. */
    public float throttle;
    /** 0 to 1; once the car stands it goes back with it. */
    public float brake;
    /** -1 left to 1 right. */
    public float steer;
    public boolean handBrake;
    /** Nothing above counts, and the car holds its place: before a start, or when a race is over. */
    public boolean held;

    /** Hands off. */
    public void clear() {
        throttle = 0f;
        brake = 0f;
        steer = 0f;
        handBrake = false;
    }
}
