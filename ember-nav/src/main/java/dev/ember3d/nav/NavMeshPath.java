package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.nav.internal.Corners;

/**
 * A way over a navmesh as corners to walk between, from the start to the goal, both included. An off-mesh link takes
 * two corners in a row, where it starts and where it ends, both with its kind and number. Reuse one per agent: it
 * allocates nothing after it is made.
 */
@PublicApi
public final class NavMeshPath {

    public static final int DEFAULT_CORNERS = 64;

    private static final NavCornerKind[] KINDS = NavCornerKind.values();

    private final Corners corners;

    public NavMeshPath() {
        this(DEFAULT_CORNERS);
    }

    /** @param maxCorners the most corners held; a longer way ends early and is {@link #partial} */
    public NavMeshPath(int maxCorners) {
        if (maxCorners < 2) {
            throw new IllegalArgumentException("A path needs room for 2 corners, not " + maxCorners);
        }
        corners = new Corners(maxCorners);
    }

    /** Corners; 0 when no way was found. */
    public int size() {
        return corners.size;
    }

    public Vector3 corner(int index, Vector3 out) {
        check(index);
        float[] p = corners.points;
        return out.set(p[index * 3], p[index * 3 + 1], p[index * 3 + 2]);
    }

    public NavCornerKind kind(int index) {
        check(index);
        return KINDS[corners.kinds[index]];
    }

    /** The number given to {@link NavInput#addLink}; -1 for a corner to walk to. */
    public int linkUserId(int index) {
        check(index);
        return corners.linkIds[index];
    }

    /**
     * It does not end at the goal: that cannot be reached, or the search ended at its limit of polygons, or the corners
     * are full. In the first two cases it ends at the point nearest to the goal that the search came to.
     */
    public boolean partial() {
        return corners.partial;
    }

    /** Metres from corner to corner, links included. */
    public float length() {
        float[] p = corners.points;
        float sum = 0f;
        for (int i = 3; i < corners.size * 3; i += 3) {
            sum += Vector3.dst(p[i - 3], p[i - 2], p[i - 1], p[i], p[i + 1], p[i + 2]);
        }
        return sum;
    }

    /** Copies another path, for one that is only lent ({@link NavPathRequester}). It must fit. */
    public NavMeshPath set(NavMeshPath other) {
        Corners from = other.corners;
        if (from.size > corners.kinds.length) {
            throw new IllegalArgumentException("A path of " + from.size + " corners does not fit into "
                    + corners.kinds.length);
        }
        System.arraycopy(from.points, 0, corners.points, 0, from.size * 3);
        System.arraycopy(from.kinds, 0, corners.kinds, 0, from.size);
        System.arraycopy(from.linkIds, 0, corners.linkIds, 0, from.size);
        corners.size = from.size;
        corners.partial = from.partial;
        corners.full = from.full;
        return this;
    }

    public void clear() {
        corners.clear();
    }

    Corners corners() {
        return corners;
    }

    private void check(int index) {
        if (index < 0 || index >= corners.size) {
            throw new IndexOutOfBoundsException("Corner " + index + " of " + corners.size);
        }
    }
}
