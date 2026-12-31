package dev.ember3d.nav.internal;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.nav.NavLinkRules;
import org.recast4j.detour.MeshData;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.OffMeshConnection;
import org.recast4j.detour.Poly;

/** A mesh as debug lines: walls bright, edges between polygons faint, links as arcs. Allocates nothing. */
public final class MeshLines {

    /** Above the ground, so the lines do not hide in it. */
    private static final float LIFT = 0.06f;
    private static final int ARC_STEPS = 8;
    /** Ground, water, door, grass; then a game's own, in turn. */
    private static final Color[] AREAS = {new Color(0.2f, 0.75f, 1f, 1f), new Color(0.25f, 0.35f, 1f, 1f),
            new Color(1f, 0.6f, 0.15f, 1f), new Color(0.4f, 0.9f, 0.3f, 1f), new Color(0.9f, 0.4f, 0.9f, 1f),
            new Color(0.95f, 0.9f, 0.3f, 1f), new Color(0.3f, 0.9f, 0.75f, 1f), new Color(1f, 0.4f, 0.4f, 1f)};
    private static final Color[] FAINT = new Color[AREAS.length];
    private static final Color LINK = new Color(1f, 1f, 1f, 1f);
    private static final Color LINK_ONE_WAY = new Color(1f, 0.85f, 0.4f, 1f);
    private static final Color FOUND = new Color(1f, 0.35f, 0.8f, 1f);

    static {
        for (int i = 0; i < AREAS.length; i++) {
            Color c = AREAS[i];
            FAINT[i] = new Color(c.r * 0.45f, c.g * 0.45f, c.b * 0.45f, 1f);
        }
    }

    private MeshLines() {
    }

    public static void draw(DetourMesh from, DebugOverlay debug, boolean areas, boolean links) {
        NavMesh mesh = from.mesh();
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            MeshTile tile = mesh.getTile(i);
            if (tile.data == null) {
                continue;
            }
            polygons(tile.data, debug, areas);
            if (links) {
                links(tile.data, debug, false);
            }
        }
    }

    /** Only the links that the builder has found. */
    public static void drawFound(DetourMesh from, DebugOverlay debug) {
        NavMesh mesh = from.mesh();
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            if (mesh.getTile(i).data != null) {
                links(mesh.getTile(i).data, debug, true);
            }
        }
    }

    private static void links(MeshData data, DebugOverlay debug, boolean onlyFound) {
        for (int k = 0; k < data.header.offMeshConCount; k++) {
            if (!onlyFound || data.offMeshCons[k].userId == NavLinkRules.FOUND) {
                link(data.offMeshCons[k], debug);
            }
        }
    }

    private static void polygons(MeshData data, DebugOverlay debug, boolean areas) {
        float[] v = data.verts;
        for (int p = 0; p < data.header.offMeshBase; p++) {
            Poly poly = data.polys[p];
            int colour = areas ? Math.floorMod(poly.getArea() - 1, AREAS.length) : 0;
            for (int k = 0; k < poly.vertCount; k++) {
                int neighbour = poly.neis[k];
                boolean border = (neighbour & NavMesh.DT_EXT_LINK) != 0;
                if (!border && neighbour != 0 && neighbour - 1 < p) {
                    continue;   // drawn with the polygon on its other side
                }
                int a = poly.verts[k] * 3;
                int b = poly.verts[(k + 1) % poly.vertCount] * 3;
                debug.line(v[a], v[a + 1] + LIFT, v[a + 2], v[b], v[b + 1] + LIFT, v[b + 2],
                        neighbour == 0 ? AREAS[colour] : FAINT[colour]);
            }
        }
    }

    private static void link(OffMeshConnection link, DebugOverlay debug) {
        float[] p = link.pos;
        boolean bothWays = (link.flags & NavMesh.DT_OFFMESH_CON_BIDIR) != 0;
        Color color = link.userId == NavLinkRules.FOUND ? FOUND : bothWays ? LINK : LINK_ONE_WAY;
        float dx = p[3] - p[0];
        float dy = p[4] - p[1];
        float dz = p[5] - p[2];
        float rise = 0.25f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        float x = p[0];
        float y = p[1] + LIFT;
        float z = p[2];
        for (int i = 1; i <= ARC_STEPS; i++) {
            float t = i / (float) ARC_STEPS;
            float nx = p[0] + dx * t;
            float ny = p[1] + LIFT + dy * t + rise * 4f * t * (1f - t);
            float nz = p[2] + dz * t;
            debug.line(x, y, z, nx, ny, nz, color);
            x = nx;
            y = ny;
            z = nz;
        }
        // A cross where it leads; at both ends when it goes both ways.
        debug.cross(p[3], p[4] + LIFT, p[5], link.rad, color);
        if (bothWays) {
            debug.cross(p[0], p[1] + LIFT, p[2], link.rad, color);
        }
    }
}
