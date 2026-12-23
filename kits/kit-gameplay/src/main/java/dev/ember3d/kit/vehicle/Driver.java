package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/**
 * Drives a {@link Vehicle} by itself in a race (F3-140), beside {@link Racer} and {@link VehicleControl};
 * {@link DriverSystem} does it. Take it off, or set {@link #enabled}, to let someone else drive.
 */
@PublicApi
public final class Driver {

    public boolean enabled = true;
    /** 0 is careful and slow, 1 uses nearly all that the tyres hold. */
    public float skill = 0.6f;
    /** Where on the track it likes to be, -1 the left edge to 1 the right one. It still cuts bends. */
    public float side;
    /**
     * How much it cares for the person in the race: 0 not at all, 1 waits far ahead of them and dares more far behind.
     */
    public float keepUp = 0.3f;

    /** Written: metres a second that it wants. */
    public float wants;
    /** Written: it drives back to get free. */
    public boolean freeing;
    /** Written: how often it was put back on the track in this race, because it could not get free. */
    public int helped;

    // Of the system.
    float line;
    float waited;
    float stuck;
    float free;
    float best;
    float tyres;
    int race;
}
