package dev.ember3d.land;

import dev.ember3d.core.PublicApi;

/** How a {@link LandStreamer} loads. The defaults are for pieces of 128 m on a phone (measured in S3-15). */
@PublicApi
public final class LandSettings {

    /** Pieces that come this near to the point are loaded, metres. Fog should end what is seen of things before it. */
    public float reach = 160f;
    /** Pieces further away than this go, metres; more than {@link #reach}, so that nobody loads them to and fro. */
    public float keep = 200f;
    /** Milliseconds for loading and dropping in one frame. A single step may take 2 ms more. */
    public float millis = 3f;
    /** Whether to draw the land's far view, if it has one. */
    public boolean farView = true;

    public static LandSettings defaults() {
        return new LandSettings();
    }

    void check() {
        if (!(reach > 0f) || !(keep > reach) || !(millis > 0f)) {
            throw new IllegalArgumentException("A land needs reach over 0, keep over reach and millis over 0 (was "
                    + "reach " + reach + ", keep " + keep + ", millis " + millis + ")");
        }
    }
}
