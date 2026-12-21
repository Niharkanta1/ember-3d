package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;

/**
 * Knows the ground: what each tile of a navmesh is built from, for {@link NavStreamer} and {@link MeshObstacleSystem}.
 * Asked on the main thread, at most a few times a frame.
 */
@PublicApi
public interface NavTileSource {

    /**
     * Fills in what a tile is built from: triangles, heights, volumes and links in world space, over the tile and
     * {@link NavMeshSettings#tileMargin} past each of its sides. The same tile gets the same input each time, or tiles
     * do not fit their neighbours. Obstacles are not the source's business.
     *
     * @param out empty; it is another one each time
     * @return false if there is no ground
     */
    boolean tileInput(int tileX, int tileZ, NavInput out);

    /**
     * A number that changes when the tile's ground does, as when generated ground is loaded or goes:
     * {@link NavStreamer} asks each frame and has the tile built again. The default is for ground that stays as it is.
     */
    default int version(int tileX, int tileZ) {
        return 0;
    }
}
