package dev.ember3d.kit.vehicle;

import dev.ember3d.core.PublicApi;

/**
 * Makes a map object or any entity a point in the middle of a {@link Track} with the same {@link #track} (F3-139).
 * The track goes through its points by their {@link #order} and from the last one back to the first, whose place is the
 * line of start and finish. Plain data.
 */
@PublicApi
public final class TrackPoint {

    /** The name of the track, if a map has more than one. */
    public String track = "track";
    /** Smaller numbers come first; each only once. */
    public int order;
    /** Metres from the middle to the edge, here; in between it changes evenly. */
    public float halfWidth = 5f;
}
