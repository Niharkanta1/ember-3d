package dev.ember3d.nav;

import com.badlogic.gdx.utils.Disposable;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.NavWorker;
import dev.ember3d.nav.internal.TileBuild;

/**
 * Builds tiles while the game plays, on a thread of its own (the nav worker), and hands them over when polled. Belongs
 * to a scene, which disposes it.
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
        worker().request(copiedInput.data, tileX, tileZ, requestId);
    }

    /**
     * Takes the oldest finished tile, if there is one. Call it as often a frame as tiles may be added in it.
     *
     * @return false when none is ready
     */
    public boolean poll(NavTileData out) {
        NavWorker.Result result = worker().poll();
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

    /** Requests whose tiles were not polled yet. */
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
