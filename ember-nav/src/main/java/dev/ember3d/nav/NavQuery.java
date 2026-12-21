package dev.ember3d.nav;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Log;
import dev.ember3d.core.LogLevel;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.MeshSearch;

/**
 * Questions to a {@link NavMesh}: the nearest point, a way, a straight walk, a random point, a step along the surface.
 * One per mesh is enough. For the mesh's thread only. A point whose tile was taken away or replaced is refused with
 * false; find it again with {@link #nearest}.
 */
@PublicApi
public final class NavQuery {

    public static final int DEFAULT_NODES = 2048;

    private static final Log LOG = Log.get("nav");
    /** Half sizes of the box searched for a point of the mesh, metres. */
    private static final float NEAR_X = 2f;
    private static final float NEAR_Y = 4f;
    private static final float NEAR_Z = 2f;

    private final NavMesh mesh;
    private final int maxNodes;
    private final MeshSearch search;
    private final NavFilter everything = new NavFilter();

    public NavQuery(NavMesh mesh) {
        this(mesh, DEFAULT_NODES);
    }

    /** @param maxNodes the most polygons a path search looks at; it then ends with the best it has */
    public NavQuery(NavMesh mesh, int maxNodes) {
        if (maxNodes < 1) {
            throw new IllegalArgumentException("maxNodes must be 1 or more, not " + maxNodes);
        }
        this.mesh = mesh;
        this.maxNodes = maxNodes;
        search = new MeshSearch(mesh.detour(), maxNodes);
    }

    /** The nearest point of the mesh at most 2 m to the side and 4 m up or down. */
    public boolean nearest(Vector3 position, NavFilter filter, NavPoint out) {
        return out.set(near(search(), position, filter), search);
    }

    /**
     * The nearest point of the mesh; ground right above or below, up to a step's height, comes first.
     *
     * @param searchExtents how far to look along each axis, metres
     */
    public boolean nearest(Vector3 position, Vector3 searchExtents, NavFilter filter, NavPoint out) {
        return out.set(search().nearest(position.x, position.y, position.z, searchExtents.x, searchExtents.y,
                searchExtents.z, filter.current()), search);
    }

    private static boolean near(MeshSearch search, Vector3 p, NavFilter filter) {
        return search.nearest(p.x, p.y, p.z, NEAR_X, NEAR_Y, NEAR_Z, filter.current());
    }

    /**
     * Finds the cheapest way. A search: what it takes grows with the distance, up to {@code maxNodes} polygons; for
     * many agents at once use {@link NavPathRequests}. A goal that cannot be reached gives a
     * {@link NavMeshPath#partial} path to the point nearest to it.
     *
     * @return false, with an empty path, if the mesh is not within 2 m to the side and 4 m up or down of both points
     */
    public boolean findPath(Vector3 from, Vector3 to, NavFilter filter, NavMeshPath out) {
        MeshSearch s = search();
        if (!begin(s, from, to, filter)) {
            out.clear();
            return false;
        }
        s.advance(maxNodes);
        return finish(s, out);
    }

    /** Puts both ends on the mesh and starts the search. */
    boolean begin(MeshSearch s, Vector3 from, Vector3 to, NavFilter filter) {
        // One pushed off its ground still gets away; a goal on ground that is not allowed is walked up to.
        if (!near(s, from, filter) && !near(s, from, everything)) {
            return offMesh("start", from);
        }
        float x = s.x;
        float y = s.y;
        float z = s.z;
        long polygon = s.polygon;
        if (!near(s, to, everything)) {
            return offMesh("goal", to);
        }
        s.begin(x, y, z, polygon, s.x, s.y, s.z, s.polygon, filter.current());
        return true;
    }

    private static boolean offMesh(String what, Vector3 at) {
        if (LOG.isEnabled(LogLevel.DEBUG)) {
            LOG.debug("No path: the " + what + " " + at + " is not within " + NEAR_X + ", " + NEAR_Y + ", " + NEAR_Z
                    + " m of the navmesh");
        }
        return false;
    }

    static boolean finish(MeshSearch s, NavMeshPath out) {
        boolean found = s.finish(out.corners());
        if (out.corners().full && LOG.isEnabled(LogLevel.DEBUG)) {
            LOG.debug("A path needs more than its maxCorners, " + out.size() + ", and ends early");
        }
        return found;
    }

    /**
     * Walks straight towards a point, over the mesh and not through links. Seen from above: where floors lie over each
     * other it stays on its own, so a free way may end below the target ({@link NavRayHit#point}).
     *
     * @return whether the way is free; false too when {@code from} is no longer on the mesh
     */
    public boolean raycast(NavPoint from, Vector3 to, NavFilter filter, NavRayHit out) {
        MeshSearch s = search();
        Vector3 p = from.position;
        if (!s.raycast(from.polygon, p.x, p.y, p.z, to.x, to.z, filter.current())) {
            out.blocked = true;
            out.fraction = 0f;
            out.point.set(p);
            out.normal.setZero();
            return false;
        }
        out.fraction = s.fraction;
        out.point.set(s.x, s.y, s.z);
        out.normal.set(s.normalX, 0f, s.normalZ);
        out.blocked = !out.normal.isZero();
        return !out.blocked;
    }

    /**
     * A point anywhere on the ground allowed, every square metre as likely. Goes through all polygons of the mesh:
     * while playing use {@link #randomPointAround}.
     */
    public boolean randomPoint(NavFilter filter, RandomXS128 random, NavPoint out) {
        return out.set(search().random(filter.current(), random), search);
    }

    /** A point within a circle, on ground that can be walked to from its centre without leaving the circle much. */
    public boolean randomPointAround(NavPoint centre, float radius, NavFilter filter, RandomXS128 random,
            NavPoint out) {
        Vector3 p = centre.position;
        return out.set(search().randomAround(centre.polygon, p.x, p.y, p.z, radius, filter.current(), random), search);
    }

    /**
     * Moves over the surface towards a target seen from above, sliding along walls. For the short way of one step.
     * {@code out} may be {@code start}.
     */
    public boolean moveAlongSurface(NavPoint start, Vector3 target, NavFilter filter, NavPoint out) {
        Vector3 p = start.position;
        return out.set(search().move(start.polygon, p.x, p.y, p.z, target.x, target.z, filter.current()), search);
    }

    /** The point with the height of the mesh there. */
    public boolean heightAt(NavPoint point, Vector3 out) {
        Vector3 p = point.position;
        MeshSearch s = search();
        if (!s.height(point.polygon, p.x, p.y, p.z)) {
            return false;
        }
        out.set(s.x, s.y, s.z);
        return true;
    }

    /** Another search on the same mesh, with the same limit. */
    MeshSearch newSearch() {
        return new MeshSearch(mesh.detour(), maxNodes);
    }

    /** Throws if the mesh is disposed. */
    void checkMesh() {
        mesh.detour();
    }

    private MeshSearch search() {
        checkMesh();
        return search;
    }
}
