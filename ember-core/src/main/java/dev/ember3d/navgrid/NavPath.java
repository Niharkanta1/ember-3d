package dev.ember3d.navgrid;

import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;

/**
 * The points of a path (F3-025), from the start position to the goal position, filled by
 * {@link PathFinder#find}. Reuse one per agent: it only allocates when a longer path than any before needs room. On a
 * grid with heights each point has one, and {@link #link} says how to get there (F3-086).
 */
@PublicApi
public final class NavPath {

    private static final LinkKind[] KINDS = LinkKind.values();

    private final FloatArray points = new FloatArray(64);
    private final FloatArray heights = new FloatArray(32);
    private final IntArray links = new IntArray(32);

    /** Number of points (0 when no path was found). */
    public int size() {
        return points.size / 2;
    }

    /** World X of point {@code i}. */
    public float x(int i) {
        return points.get(i * 2);
    }

    /** World Z of point {@code i}. */
    public float z(int i) {
        return points.get(i * 2 + 1);
    }

    /** Height of the ground at point {@code i} in metres; 0 on a grid without heights. */
    public float y(int i) {
        return heights.get(i);
    }

    /**
     * How to get from the point before to point {@code i}: walk, or drop or jump over the edge between them; {@code
     * WALK} for the first.
     */
    public LinkKind link(int i) {
        return KINDS[links.get(i)];
    }

    /** Path length in metres along its points, seen from above. */
    public float length() {
        float sum = 0f;
        for (int i = 1; i < size(); i++) {
            float dx = x(i) - x(i - 1);
            float dz = z(i) - z(i - 1);
            sum += (float) Math.sqrt(dx * dx + dz * dz);
        }
        return sum;
    }

    public void clear() {
        points.clear();
        heights.clear();
        links.clear();
    }

    void add(float x, float y, float z, int link) {
        points.add(x, z);
        heights.add(y);
        links.add(link);
    }
}
