package dev.ember3d.nav;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.Log;
import dev.ember3d.event.EventBus;

/**
 * The tiles a {@link NavStreamer} and a {@link MeshObstacleSystem} have built, for both of them: a tile is on the
 * worker once at a time, so an older build never comes after a newer one, and each is built with the obstacles there
 * are.
 */
final class TileKeeper {

    private static final Log LOG = Log.get("nav");

    final NavMesh mesh;
    final NavTileSource source;
    private final NavBuilds builds;
    private final float tileSize;
    private final float margin;

    /** Cuts the obstacles out of an input; null while there is no such system. */
    MeshObstacleSystem obstacles;
    private EventBus events;
    /** A streamer says which tiles there are. If not, any inside the mesh's bounds may be. */
    boolean streamed;
    /** The streamer's tiles, those under way included. */
    final IntSet kept = new IntSet();
    /** Those of them that have been built once, though there may be nothing to walk on. */
    private final IntSet known = new IntSet();

    /** The version of its ground each of them was built from last. */
    private final IntIntMap versions = new IntIntMap();

    /** On the worker, oldest first: the tiles and their inputs. */
    private final IntArray flying = new IntArray();
    private final Array<NavInput> flyingInputs = new Array<>();
    private final Array<NavInput> free = new Array<>();
    private final NavTileData tile = new NavTileData();
    private final NavTilesChanged changed = new NavTilesChanged(new IntArray());
    private boolean toldStray;

    TileKeeper(NavMesh mesh, NavTileSource source, NavBuilds builds) {
        NavMeshSettings settings = mesh.settings();
        this.mesh = mesh;
        this.source = source;
        this.builds = builds;
        tileSize = settings.tileSize;
        margin = settings.tileMargin();
    }

    void listen(EventBus bus) {
        if (events == null) {
            events = bus;
        }
    }

    int flying() {
        return flying.size;
    }

    boolean building(int key) {
        return flying.contains(key);
    }

    /** Whether a tile should be in the mesh. */
    boolean holds(int key) {
        return streamed ? kept.contains(key) : mesh.mayHave(NavTilesChanged.tileX(key), NavTilesChanged.tileZ(key));
    }

    /** Whether a streamed tile has been built. */
    boolean known(int key) {
        return known.contains(key);
    }

    /** Whether a streamed tile was asked for before its ground changed. */
    boolean outdated(int key) {
        return source.version(NavTilesChanged.tileX(key), NavTilesChanged.tileZ(key)) != versions.get(key, 0);
    }

    /** Has a tile built that is not being built now. */
    void build(int key) {
        int x = NavTilesChanged.tileX(key);
        int z = NavTilesChanged.tileZ(key);
        if (streamed) {
            versions.put(key, source.version(x, z));
        }
        NavInput input = free.size > 0 ? free.pop() : new NavInput();
        input.clear();
        if (!source.tileInput(x, z, input) || input.triangleCount() == 0) {
            free.add(input);
            known.add(key);
            if (mesh.removeTile(x, z)) {
                changed.tiles().add(key);
            }
            return;
        }
        float reach = margin + tileSize / 2f;   // sources sample a little further than they must
        if (!toldStray && input.data.strays(x * tileSize - reach, z * tileSize - reach, (x + 1) * tileSize + reach,
                (z + 1) * tileSize + reach)) {
            toldStray = true;
            LOG.warn("The input of tile " + x + ", " + z + " has triangles far outside the tile, which cost time and"
                    + " are left out; give only what is within " + margin + " m of it (logged once)");
        }
        if (obstacles != null) {
            obstacles.cut(x, z, input);
        }
        builds.requestKept(input, x, z);
        flying.add(key);
        flyingInputs.add(input);
    }

    /** Puts finished tiles into the mesh, at most so many. */
    void collect(int most) {
        for (int i = 0; i < most && flying.size > 0 && builds.pollKept(tile); ) {
            int key = flying.removeIndex(0);
            free.add(flyingInputs.removeIndex(0));
            if (!holds(key)) {   // dropped while it was built
                continue;
            }
            known.add(key);
            if (tile.failed()) {   // it is in the log; what was there stays
                continue;
            }
            if (!tile.isEmpty() || mesh.hasTile(tile.tileX(), tile.tileZ())) {
                changed.tiles().add(key);
            }
            mesh.addTile(tile);
            i++;
        }
    }

    /** Takes away a tile that is no longer in {@link #kept}. */
    void drop(int key) {
        known.remove(key);
        versions.remove(key, 0);
        if (mesh.removeTile(NavTilesChanged.tileX(key), NavTilesChanged.tileZ(key))) {
            changed.tiles().add(key);
        }
    }

    /** Reports what has changed since the last time. */
    void tell() {
        if (changed.tiles().size == 0) {
            return;
        }
        try {
            if (events != null) {
                events.publish(changed);
            }
        } finally {
            changed.tiles().clear();
        }
    }
}
