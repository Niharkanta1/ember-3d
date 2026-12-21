package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.BuiltTile;

/**
 * One built tile on its way into a {@link NavMesh}. {@link NavMesh#addTile} takes the data over, so it is added once;
 * the object itself is filled again by the next {@link NavMeshBuilder#buildTile} or {@link NavBuilds#poll}.
 */
@PublicApi
public final class NavTileData {

    private BuiltTile tile;
    private int tileX;
    private int tileZ;
    private int requestId;
    private boolean failed;
    private boolean filled;
    private long settingsHash;

    void fill(BuiltTile tile, int tileX, int tileZ, int requestId, boolean failed, long settingsHash) {
        this.tile = tile;
        this.tileX = tileX;
        this.tileZ = tileZ;
        this.requestId = requestId;
        this.failed = failed;
        this.settingsHash = settingsHash;
        filled = true;
    }

    /** Throws unless a tile is here that may go into a mesh with these settings. */
    void check(long meshSettings) {
        if (!filled) {
            throw new IllegalStateException("No tile here: it was added already, or none was built");
        }
        if (failed) {
            throw new IllegalStateException("Tile " + tileX + ", " + tileZ + " failed to build; check failed() first");
        }
        if (settingsHash != meshSettings) {
            throw new IllegalArgumentException("Tile " + tileX + ", " + tileZ
                    + " was built with other settings than the mesh has");
        }
    }

    /** Hands the tile over: null when there is nothing to walk on in it. */
    BuiltTile take() {
        BuiltTile taken = tile;
        tile = null;
        filled = false;
        return taken;
    }

    public int tileX() {
        return tileX;
    }

    public int tileZ() {
        return tileZ;
    }

    /** The number given to {@link NavBuilds#request}; 0 from {@link NavMeshBuilder#buildTile}. */
    public int requestId() {
        return requestId;
    }

    /** The build threw an exception, which is in the log. Do not add this tile. */
    public boolean failed() {
        return failed;
    }

    /** Nothing in the tile can be walked. Adding it takes away the tile that was there. */
    public boolean isEmpty() {
        return tile == null;
    }
}
