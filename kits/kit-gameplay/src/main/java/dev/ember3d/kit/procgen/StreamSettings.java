package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * How {@link WorldStreamer} streams (F3-039): the room cell size in metres; rooms load when their footprint is closer
 * than {@code loadDistance} metres and unload beyond {@code unloadDistance}; layouts are kept for sectors up to
 * {@code keepSectors} away (Chebyshev distance); each frame's streaming stops after {@code budgetMillis}.
 */
@PublicApi
public record StreamSettings(float cellSize, float loadDistance, float unloadDistance, int keepSectors,
        float budgetMillis) {

    public StreamSettings {
        if (!(cellSize > 0f)) {
            throw new IllegalArgumentException("cellSize must be above 0 (was " + cellSize + ")");
        }
        if (!(loadDistance > 0f)) {
            throw new IllegalArgumentException("loadDistance must be above 0 (was " + loadDistance + ")");
        }
        if (!(unloadDistance > loadDistance)) {
            throw new IllegalArgumentException("unloadDistance must be above loadDistance (" + loadDistance
                    + "; was " + unloadDistance + ")");
        }
        if (keepSectors < 1) {
            throw new IllegalArgumentException("keepSectors must be at least 1 (was " + keepSectors + ")");
        }
        if (!(budgetMillis > 0f)) {
            throw new IllegalArgumentException("budgetMillis must be above 0 (was " + budgetMillis + ")");
        }
    }

    /** Load within 4 cells, unload beyond 6, keep layouts 2 sectors away, 4 ms a frame (S3-08's phone budget). */
    public static StreamSettings defaults(float cellSize) {
        return new StreamSettings(cellSize, 4f * cellSize, 6f * cellSize, 2, 4f);
    }
}
