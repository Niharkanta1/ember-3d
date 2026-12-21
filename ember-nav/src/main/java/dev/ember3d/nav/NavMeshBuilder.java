package dev.ember3d.nav;

import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.DetourMesh;
import dev.ember3d.nav.internal.TileBuild;

/**
 * Builds navmeshes, tens to hundreds of milliseconds at a time: behind a loading screen, in a tool, or tile by tile on
 * the nav worker ({@link NavBuilds}), not while playing. The same input gives the same mesh on every device.
 */
@PublicApi
public final class NavMeshBuilder {

    private static final Log LOG = Log.get("nav");

    private final NavMeshSettings settings;
    private final long hash;
    private final TileBuild build;

    /** @throws IllegalArgumentException naming a setting that cannot be */
    public NavMeshBuilder(NavMeshSettings settings) {
        this.settings = checked(settings);
        hash = this.settings.hash();
        build = new TileBuild(this.settings);
    }

    /** A checked copy; warns when the cells are too big for the agent. */
    static NavMeshSettings checked(NavMeshSettings settings) {
        NavMeshSettings checked = settings.checked();
        if (checked.cellSize > checked.agentRadius) {
            LOG.warn("cellSize " + checked.cellSize + " m is larger than agentRadius " + checked.agentRadius
                    + " m: narrow ways will be missing from the navmesh");
        }
        return checked;
    }

    /**
     * Builds a solo mesh, or every tile the input reaches. A mesh with nothing to walk on is not an error; the log
     * says why.
     */
    public NavMesh build(NavInput input) {
        BoundingBox bounds = input.bounds(new BoundingBox());
        NavMesh mesh;
        if (!settings.tiled()) {
            mesh = new NavMesh(settings, bounds, DetourMesh.solo(build.solo(input.data)));
        } else {
            mesh = new NavMesh(settings, bounds);
            if (bounds.isValid()) {
                tiles(input, bounds, mesh);
            }
        }
        if (mesh.polygonCount() == 0) {
            LOG.warn(input.triangleCount() == 0 ? "The navmesh is empty: the input has no triangles"
                    : "The navmesh is empty: none of the input's " + input.triangleCount() + " triangles face up at "
                            + settings.agentMaxSlope + " degrees or less with room for the agent");
        }
        return mesh;
    }

    private void tiles(NavInput input, BoundingBox bounds, NavMesh mesh) {
        NavTileData tile = new NavTileData();
        for (int z = mesh.tileZ(bounds.min.z); z <= mesh.tileZ(bounds.max.z); z++) {
            for (int x = mesh.tileX(bounds.min.x); x <= mesh.tileX(bounds.max.x); x++) {
                if (buildTile(input, x, z, tile)) {
                    mesh.addTile(tile);
                }
            }
        }
    }

    /**
     * Builds one tile from the input over it, which must reach the agent's radius and a few cells past its sides. Safe
     * on another thread as long as that thread has the input to itself.
     *
     * @return false when nothing in it can be walked; {@code out} may be added all the same, and then clears the tile
     */
    public boolean buildTile(NavInput input, int tileX, int tileZ, NavTileData out) {
        if (!settings.tiled()) {
            throw new IllegalStateException("tileSize is 0: a solo mesh has no tiles");
        }
        out.fill(build.tile(input.data, tileX, tileZ), tileX, tileZ, 0, false, hash);
        return !out.isEmpty();
    }
}
