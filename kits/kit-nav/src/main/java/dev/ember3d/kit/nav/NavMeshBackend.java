package dev.ember3d.kit.nav;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.kit.ai.NavBackend;
import dev.ember3d.kit.ai.Way;
import dev.ember3d.kit.ai.WayKind;
import dev.ember3d.nav.NavCornerKind;
import dev.ember3d.nav.NavCrowd;
import dev.ember3d.nav.NavFilter;
import dev.ember3d.nav.NavMesh;
import dev.ember3d.nav.NavMeshPath;
import dev.ember3d.nav.NavPoint;
import dev.ember3d.nav.NavQuery;
import dev.ember3d.nav.NavRayHit;
import java.util.Objects;

/**
 * Ways for kit.ai's walkers on a {@link NavMesh} (F3-100). A kind is a {@link NavFilter}, 0 to 15; with a crowd they
 * are the crowd's own, so that walkers in and out of it go the same ways. For the mesh's thread only.
 *
 * <pre>{@code
 * NavMeshBackend nav = new NavMeshBackend(mesh, 2048, new NavCrowd(mesh));
 * nav.filter(1).excludeAreas = 1 << NavAreas.WATER;
 * NavKitBridge.addSystems(world, events, nav);
 * }</pre>
 */
@PublicApi
public final class NavMeshBackend implements NavBackend {

    /** Kinds there are. */
    public static final int KINDS = NavCrowd.FILTERS;

    private static final Log LOG = Log.get("nav");
    private static final WayKind[] WAYS = WayKind.values();
    /** A straight way that ends higher or lower than this from its goal is on another floor, metres. */
    private static final float SAME_FLOOR = 1f;

    private final NavMesh mesh;
    private final NavCrowd crowd;
    private final NavQuery query;
    private final NavFilter[] filters = new NavFilter[KINDS];
    private final IntSet warned = new IntSet();
    private final NavMeshPath path = new NavMeshPath(2 * Way.DEFAULT_POINTS);
    private final NavPoint point = new NavPoint();
    private final NavRayHit hit = new NavRayHit();

    /** @param maxNodes the most polygons a search looks at ({@link NavQuery#DEFAULT_NODES}) */
    public NavMeshBackend(NavMesh mesh, int maxNodes) {
        this(mesh, maxNodes, null);
    }

    /** @param crowd of the same mesh; null for none */
    public NavMeshBackend(NavMesh mesh, int maxNodes, NavCrowd crowd) {
        this.mesh = Objects.requireNonNull(mesh, "mesh");
        this.crowd = crowd;
        query = new NavQuery(mesh, maxNodes);
        for (int i = 0; i < KINDS; i++) {
            filters[i] = crowd == null ? new NavFilter() : crowd.filter(i);
        }
    }

    /** Where walkers of a kind may go and what they like; may be changed at any time. */
    public NavFilter filter(int kind) {
        if (kind < 0 || kind >= KINDS) {
            throw new IllegalArgumentException("Kind " + kind + " is not one of 0 to " + (KINDS - 1));
        }
        return filters[kind];
    }

    /** The crowd given; null for none. */
    public NavCrowd crowd() {
        return crowd;
    }

    /** The kind if there is one, else 0 with a warning. */
    int known(int kind) {
        if (kind >= 0 && kind < KINDS) {
            return kind;
        }
        if (warned.add(kind)) {
            LOG.warn("There is no filter for walkers of kind " + kind + "; they go as kind 0 (0 to " + (KINDS - 1)
                    + ")");
        }
        return 0;
    }

    @Override
    public boolean findWay(Vector3 from, Vector3 to, int kind, Way out) {
        out.clear();
        if (!query.findPath(from, to, filters[known(kind)], path)) {
            return false;
        }
        out.setPartial(path.partial());
        Vector3 p = point.position;
        for (int i = 0; i < path.size(); i++) {
            NavCornerKind link = path.kind(i);
            path.corner(i, p);
            if (!out.add(p.x, p.y, p.z, WayKind.WALK, -1)) {
                break;
            }
            if (link != NavCornerKind.WALK && i + 1 < path.size()) {   // its two ends follow each other
                int id = path.linkUserId(i++);
                path.corner(i, p);
                if (!out.add(p.x, p.y, p.z, WAYS[link.ordinal()], id)) {
                    break;
                }
            }
        }
        return true;
    }

    @Override
    public boolean nearestWalkable(Vector3 at, int kind, Vector3 out) {
        if (!query.nearest(at, filters[known(kind)], point)) {
            return false;
        }
        out.set(point.position);
        return true;
    }

    @Override
    public boolean walkableStraight(Vector3 from, Vector3 to, int kind) {
        NavFilter filter = filters[known(kind)];
        return query.nearest(from, filter, point) && query.raycast(point, to, filter, hit)
                && Math.abs(hit.point.y - to.y) < SAME_FLOOR;
    }

    @Override
    public boolean randomWalkable(Vector3 around, float radius, int kind, RandomXS128 random, Vector3 out) {
        NavFilter filter = filters[known(kind)];
        if (!query.nearest(around, filter, point) || !query.randomPointAround(point, radius, filter, random, point)) {
            return false;
        }
        out.set(point.position);
        return true;
    }

    @Override
    public int version() {
        return mesh.version();
    }
}
