package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/**
 * A car (F3-138): a dynamic {@code RigidBody} whose children with a {@link Wheel} carry and drive it. It faces +Z. It
 * goes where its {@link VehicleControl} says; {@code VehicleSystem} of {@code kit.physics} does the work.
 *
 * <pre>{@code
 * "RigidBody": { "type": "DYNAMIC", "halfExtents": [0.8, 0.35, 1.9], "offset": [0, 0.6, 0], "mass": 900,
 *                "friction": 0.2, "linearDamping": 0, "fast": true },
 * "Vehicle": { "power": 10, "topSpeed": 45 }, "VehicleControl": {}
 * }</pre>
 *
 * Its {@code Transform} is on the ground in the middle of the wheels. Keep the body's box clear of the ground: only
 * wheels should touch it. Accelerations are for the car as a whole, whatever its mass. The body's own
 * {@code linearDamping} would keep it below its top speed.
 */
@PublicApi
public final class Vehicle {

    /** Metres a second in every second, from standing; it fades out towards {@link #topSpeed}. */
    public float power = 10f;
    /** Metres a second. */
    public float topSpeed = 45f;
    /** The same going backwards. */
    public float reverseSpeed = 9f;
    /** Metres a second less in every second, as far as the tyres hold. */
    public float brakes = 16f;
    /** The same with neither gas nor brake. */
    public float rolling = 1.2f;
    /** Degrees that the wheels turn when it is slow. */
    public float steer = 32f;
    /** The same at {@link #topSpeed}. */
    public float steerFast = 7f;
    /** How fast the wheels turn there, in degrees a second. */
    public float steerSpeed = 140f;
    /** Pressed to the ground at {@link #topSpeed} with so many times its weight. */
    public float downforce = 0.5f;
    /** How far it leans in bends and nods when it brakes: 0 not at all, 1 as if nothing held it. */
    public float lean = 0.35f;
    /** Turns itself upright in the air, in degrees a second for each degree; 0: not at all. */
    public float airLevel = 1.5f;
    /** Gears, for {@link #revs} only: it changes them by itself and loses nothing. */
    public int gears = 5;
    /** Set it to take all its speed and spin away, for example after moving it; the next step does it and clears it. */
    public boolean stop;

    /** Written: metres a second ahead; below 0 it goes back. */
    public float speed;
    /** Written: 1 to {@link #gears}; 0 stands, -1 goes back. */
    public int gear;
    /** Written: 0 to 1, for the sound of the engine. */
    public float revs;
    /** Written: how many wheels are on the ground. */
    public int grounded;
    /** Written: how much the tyre that slides most does, from 0 to 1; for sound, smoke and marks. */
    public float sliding;
    /** Written: degrees between where it points and where it goes, right positive; 0 when it is slow. */
    public float drift;
    /** Written: degrees that the wheels are turned, right positive. */
    public float steered;
    /** Written: seconds without a wheel on the ground. */
    public float airTime;
}
