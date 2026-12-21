package dev.ember3d.nav;

import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.PublicApi;
import dev.ember3d.event.EventBus;

/**
 * Keeps the navmesh built around a point that moves, the player: tiles near it are built on the nav worker, the nearest
 * first, and those far behind are taken away. For worlds too large to build at once.
 *
 * <pre>{@code
 * NavMesh mesh = new NavMesh(settings, worldBounds);
 * NavBuilds builds = new NavBuilds(settings);
 * NavStreamer streamer = new NavStreamer(mesh, groundTiles, builds);
 * // once a frame:
 * streamer.update(player.x, player.z);
 * }</pre>
 *
 * <p>Start with an empty mesh. An agent sent to a place that is not built yet goes as near as it can, is
 * {@link CrowdState#NO_WAY}, and walks on when the tile comes. Holds nothing to dispose; the scene disposes the builds,
 * then the crowd, then the mesh.
 */
@PublicApi
public final class NavStreamer {

    /** Tiles on the worker at a time; more would be asked for long before they are the nearest. */
    private static final int UNDER_WAY = 4;

    /** Tiles that come this near to the focus are built, metres. */
    public float keepRadius = 64f;
    /** Tiles further away than this are taken away, metres; not below {@link #keepRadius}. */
    public float dropRadius = 96f;
    /**
     * Tiles added to the mesh in one {@link #update}, and asked for from the source, at most. Behind a loading screen
     * more is better.
     */
    public int tilesPerFrame = 1;

    private final NavMesh mesh;
    private final TileKeeper keeper;
    private final float tileSize;
    private float focusX;
    private float focusZ;
    private boolean complete;

    /** Without events. */
    public NavStreamer(NavMesh mesh, NavTileSource source, NavBuilds builds) {
        this(mesh, source, builds, null);
    }

    /** @param events gets {@link NavTilesChanged}; null for none */
    public NavStreamer(NavMesh mesh, NavTileSource source, NavBuilds builds, EventBus events) {
        this.mesh = mesh;
        tileSize = mesh.settings().tileSize;
        if (!(tileSize > 0f)) {
            throw new IllegalStateException("Streaming needs a tiled mesh; set tileSize");
        }
        keeper = builds.keeper(mesh, source);
        if (keeper.streamed) {
            throw new IllegalStateException("These builds have a NavStreamer already");
        }
        keeper.streamed = true;
        keeper.listen(events);
    }

    /** Adds, takes away and asks for tiles. Call it once a frame. */
    public void update(float focusX, float focusZ) {
        if (!(keepRadius >= 0f) || !(dropRadius >= keepRadius)) {
            throw new IllegalArgumentException("dropRadius " + dropRadius + " must not be below keepRadius "
                    + keepRadius);
        }
        this.focusX = focusX;
        this.focusZ = focusZ;
        IntSet.IntSetIterator tiles = keeper.kept.iterator();
        while (tiles.hasNext) {
            int key = tiles.next();
            if (distance(NavTilesChanged.tileX(key), NavTilesChanged.tileZ(key)) > dropRadius) {
                tiles.remove();
                keeper.drop(key);
            }
        }
        keeper.collect(tilesPerFrame);
        complete = false;
        for (int i = 0; i < tilesPerFrame && keeper.flying() < Math.max(UNDER_WAY, tilesPerFrame); i++) {
            if (!askNearest()) {
                complete = keeper.flying() == 0;
                break;
            }
        }
        keeper.tell();
    }

    /** Asks for the nearest tile that is missing or whose ground has changed; false if none is. */
    private boolean askNearest() {
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int z = mesh.tileZ(focusZ - keepRadius); z <= mesh.tileZ(focusZ + keepRadius); z++) {
            for (int x = mesh.tileX(focusX - keepRadius); x <= mesh.tileX(focusX + keepRadius); x++) {
                int key = NavTilesChanged.pack(x, z);
                if (!mesh.mayHave(x, z) || distance(x, z) > keepRadius || keeper.building(key)
                        || keeper.kept.contains(key) && !keeper.outdated(key)) {
                    continue;
                }
                float toX = (x + 0.5f) * tileSize - focusX;
                float toZ = (z + 0.5f) * tileSize - focusZ;
                if (toX * toX + toZ * toZ < bestDistance) {
                    bestDistance = toX * toX + toZ * toZ;
                    best = key;
                }
            }
        }
        if (bestDistance == Float.MAX_VALUE) {
            return false;
        }
        keeper.kept.add(best);
        keeper.build(best);
        return true;
    }

    /** From the focus to a tile's nearest point; 0 inside it. */
    private float distance(int x, int z) {
        float dx = Math.max(0f, Math.max(x * tileSize - focusX, focusX - (x + 1) * tileSize));
        float dz = Math.max(0f, Math.max(z * tileSize - focusZ, focusZ - (z + 1) * tileSize));
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Whether the tile under a point has been built from its ground as it is now. Also true if there is nothing to walk
     * on in it, or if building it failed (which is in the log).
     */
    public boolean ready(float x, float z) {
        int key = NavTilesChanged.pack(mesh.tileX(x), mesh.tileZ(z));
        return keeper.known(key) && !keeper.outdated(key);
    }

    /** Whether every tile near the focus was built at the last {@link #update}: the end of a loading screen. */
    public boolean complete() {
        return complete;
    }
}
