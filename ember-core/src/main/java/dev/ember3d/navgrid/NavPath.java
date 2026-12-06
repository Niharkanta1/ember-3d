package dev.ember3d.navgrid;

import com.badlogic.gdx.utils.FloatArray;
import dev.ember3d.core.PublicApi;

/**
 * The points of a path on XZ (F3-025), from the start position to the goal position, filled by
 * {@link PathFinder#find}. Reuse one per agent: it only allocates when a longer path than any before needs room.
 */
@PublicApi
public final class NavPath {

    final FloatArray points = new FloatArray(64);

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

    /** Path length in metres along its points. */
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
    }

    void add(float x, float z) {
        points.add(x, z);
    }
}
