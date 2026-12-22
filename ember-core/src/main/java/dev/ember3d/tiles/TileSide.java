package dev.ember3d.tiles;

import dev.ember3d.core.PublicApi;

/**
 * A side of a cell. A quarter turn (right-handed about +Y, as {@code Transform} yaw) takes each side to the next.
 */
@PublicApi
public enum TileSide {
    PLUS_Z(0, 1), PLUS_X(1, 0), MINUS_Z(0, -1), MINUS_X(-1, 0);

    /** The step to the neighbour on this side, in cells. */
    public final int x;
    public final int z;

    TileSide(int x, int z) {
        this.x = x;
        this.z = z;
    }
}
