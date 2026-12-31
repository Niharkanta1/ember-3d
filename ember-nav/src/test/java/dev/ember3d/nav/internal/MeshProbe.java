package dev.ember3d.nav.internal;

import java.util.ArrayList;
import java.util.List;
import org.recast4j.detour.DefaultQueryFilter;
import org.recast4j.detour.FindNearestPolyResult;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.OffMeshConnection;
import org.recast4j.detour.Poly;

/** Looks into a mesh for tests, until the engine has path queries of its own (F3-096). */
public final class MeshProbe {

    private static final int NOT_FOUND = -1;
    /** A mesh lies up to a cell's height and the detail error (0.4 m together) off the ground. */
    private static final float HEIGHT_TOLERANCE = 0.6f;

    private final NavMesh mesh;
    private final NavMeshQuery query;
    private final DefaultQueryFilter filter = new DefaultQueryFilter();

    public MeshProbe(DetourMesh mesh) {
        this.mesh = mesh.mesh();
        query = new NavMeshQuery(this.mesh);
    }

    /** The area of the ground right under a point, at most 0.6 m up or down; -1 if there is none. */
    public int areaAt(float x, float y, float z) {
        FindNearestPolyResult found = nearest(x, y, z);
        return found == null ? NOT_FOUND : mesh.getPolyArea(found.getNearestRef()).result;
    }

    public boolean on(float x, float y, float z) {
        return areaAt(x, y, z) != NOT_FOUND;
    }

    /** Whether an agent gets from one point all the way to the other. */
    public boolean reaches(float x0, float y0, float z0, float x1, float y1, float z1) {
        FindNearestPolyResult from = nearest(x0, y0, z0);
        FindNearestPolyResult to = nearest(x1, y1, z1);
        List<Long> path = query.findPath(from.getNearestRef(), to.getNearestRef(), from.getNearestPos(),
                to.getNearestPos(), filter).result;
        return path != null && path.get(path.size() - 1) == to.getNearestRef();
    }

    /** Whether the mesh has ground right here, within the given height. */
    public boolean on(float x, float y, float z, float tolerance) {
        return nearest(x, y, z, tolerance) != null;
    }

    private FindNearestPolyResult nearest(float x, float y, float z) {
        return nearest(x, y, z, HEIGHT_TOLERANCE);
    }

    private FindNearestPolyResult nearest(float x, float y, float z, float tolerance) {
        FindNearestPolyResult r = query.findNearestPoly(new float[] {x, y, z}, new float[] {0.01f, tolerance, 0.01f},
                filter).result;
        // Detour takes a polygon by its box: a ramp's reaches far above and below the ground at one point.
        return r == null || r.getNearestRef() == 0 || !r.isOverPoly()
                || Math.abs(r.getNearestPos()[1] - y) > tolerance ? null : r;
    }

    /** Six numbers, start and end, for each link that joins the mesh at both ends. */
    public List<float[]> joined() {
        List<float[]> out = new ArrayList<>();
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            MeshTile tile = mesh.getTile(i);
            for (int k = 0; tile.data != null && k < tile.data.header.offMeshConCount; k++) {
                OffMeshConnection link = tile.data.offMeshCons[k];
                int ends = 0;
                for (int l = tile.polyLinks[tile.data.polys[link.poly].index]; l != NavMesh.DT_NULL_LINK;
                        l = tile.links.get(l).next) {
                    ends |= 1 << tile.links.get(l).edge;
                }
                if (ends == 3) {
                    out.add(link.pos.clone());
                }
            }
        }
        return out;
    }

    /** Kind (its ordinal), direction and number of each link: "1>7" one way, "0=3" both ways. */
    public String links() {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            MeshTile tile = mesh.getTile(i);
            for (int k = 0; tile.data != null && k < tile.data.header.offMeshConCount; k++) {
                OffMeshConnection link = tile.data.offMeshCons[k];
                Poly poly = tile.data.polys[link.poly];
                out.append(Integer.numberOfTrailingZeros(poly.flags / TileBuild.LINK_FLAG))
                        .append((link.flags & NavMesh.DT_OFFMESH_CON_BIDIR) != 0 ? '=' : '>').append(link.userId)
                        .append(' ');
            }
        }
        return out.toString().trim();
    }
}
