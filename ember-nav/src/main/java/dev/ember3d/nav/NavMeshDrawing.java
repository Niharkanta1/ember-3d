package dev.ember3d.nav;

import dev.ember3d.core.PublicApi;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.nav.internal.MeshLines;

/** Draws navmeshes with the debug overlay (F3 in dev builds). */
@PublicApi
public final class NavMeshDrawing {

    private NavMeshDrawing() {
    }

    /**
     * Draws a mesh for this frame: its outline bright, the edges between polygons and at tile borders faint. Does
     * nothing while the overlay is hidden, so a scene may call it each frame.
     *
     * @param areas colours the edges by area, or all alike
     * @param links draws off-mesh links as arcs: white both ways, yellow one way, pink if the builder found them,
     *         a cross where they lead
     */
    public static void draw(NavMesh mesh, DebugOverlay debug, boolean areas, boolean links) {
        if (debug.isVisible()) {
            MeshLines.draw(mesh.detour(), debug, areas, links);
        }
    }

    /** Draws only the links that the builder found ({@link NavMeshSettings#links}), for tools that draw the others. */
    public static void drawFoundLinks(NavMesh mesh, DebugOverlay debug) {
        if (debug.isVisible()) {
            MeshLines.drawFound(mesh.detour(), debug);
        }
    }
}
