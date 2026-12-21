package dev.ember3d.nav;

import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.NavWorker;
import dev.ember3d.nav.internal.TileBuild;

/**
 * Builds tiles while the game plays, on a thread of its own (the nav worker), and hands them over when polled. Belongs
 * to a scene, which disposes it. {@link NavStreamer} and {@link MeshObstacleSystem} ask and poll by themselves, and may
 * share one with each other and with the game.
 *
 * <pre>{@code
 * builds.request(input, tileX, tileZ, 0);        // input is the worker's until its tile is polled
 * // once a frame:
 * if (builds.poll(tile) && !tile.failed()) {
 *     mesh.addTile(tile);
 * }
 * }</pre>
 */
@PublicApi
public final class NavBuilds implements Disposable {

    private static final Log LOG = Log.get("nav");

    private final long hash;
    private NavWorker worker;
    private TileKeeper keeper;

    /** Starts the worker. The settings need a tile size. */
    public NavBuilds(NavMeshSettings settings) {
        NavMeshSettings checked = NavMeshBuilder.checked(settings);
        if (!checked.tiled()) {
            throw new IllegalArgumentException("tileSize is 0: the worker builds tiles");
        }
        hash = checked.hash();
        worker = new NavWorker(new TileBuild(checked));
    }

    /**
     * Asks for a tile. Requests are built in their order.
     *
     * @param copiedInput the input over the tile, as for {@link NavMeshBuilder#buildTile}; do not touch it until the
     *         tile is polled ({@link NavInput#set} makes a copy)
     * @param requestId comes back with the tile
     */
    public void request(NavInput copiedInput, int tileX, int tileZ, int requestId) {
        worker().request(copiedInput.data, tileX, tileZ, requestId, false);
    }

    /** What the streamer and the obstacles share, so that a tile is built once and the newest one wins. */
    TileKeeper keeper(NavMesh mesh, NavTileSource source) {
        worker();
        if (keeper == null) {
            keeper = new TileKeeper(mesh, source, this);
        } else if (keeper.mesh != mesh || keeper.source != source) {
            throw new IllegalArgumentException("A NavStreamer and a MeshObstacleSystem that share a NavBuilds need the"
                    + " same mesh and the same tile source");
        }
        return keeper;
    }

    void requestKept(NavInput input, int tileX, int tileZ) {
        worker().request(input.data, tileX, tileZ, 0, true);
    }

    boolean pollKept(NavTileData out) {
        return poll(out, true);
    }

    /**
     * Takes the oldest finished tile, if there is one. Call it as often a frame as tiles may be added in it.
     *
     * @return false when none is ready
     */
    public boolean poll(NavTileData out) {
        return poll(out, false);
    }

    private boolean poll(NavTileData out, boolean kept) {
        NavWorker.Result result = worker().poll(kept);
        if (result == null) {
            return false;
        }
        if (result.error() != null) {
            LOG.error("Building tile " + result.tileX() + ", " + result.tileZ() + " (request " + result.requestId()
                    + ") failed", result.error());
        }
        out.fill(result.tile(), result.tileX(), result.tileZ(), result.requestId(), result.error() != null, hash);
        return true;
    }

    /** Requests whose tiles were not polled yet; those of a streamer and of obstacles are not counted. */
    public int pending() {
        return worker().pending();
    }

    /** Stops the worker; what was not polled is dropped. Does not wait for a tile under way. */
    @Override
    public void dispose() {
        if (worker != null) {
            worker.stop();
            worker = null;
        }
    }

    private NavWorker worker() {
        if (worker == null) {
            throw new IllegalStateException("The nav worker is disposed");
        }
        return worker;
    }
}
