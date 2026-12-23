package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/** Takes part in a race (F3-139), beside a {@link VehicleControl}. {@link RaceSystem} writes everything here. */
@PublicApi
public final class Racer {

    /** Metres from the line along the middle of the track, 0 to below its length. */
    public float distance;
    /** Metres from the middle, right positive. */
    public float side;
    /** Metres driven of the race, as far as the parts of the track were passed in order; below 0 before the line. */
    public float progress;
    /** 0 before the line, then 1 to the number of laps. */
    public int lap;
    /** 1 leads. */
    public int place;
    /** Seconds since the start; it stops at the finish. */
    public float time;
    public float lapTime;
    /** Seconds; 0: none yet. */
    public float lastLap;
    public float bestLap;
    public boolean finished;
    /** Goes against the track's way, for a second or more. */
    public boolean wrongWay;
    /** Left out a part of the track: nothing counts until it is back at {@link RaceSystem#owed}. */
    public boolean cut;
    /** Beside the track. */
    public boolean off;

    // Of the system.
    int next;
    float back;
}
