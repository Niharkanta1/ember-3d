package dev.ember3d.nav.internal;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;

/** What a navmesh is built from, in growing arrays that are reused. */
public final class InputData {

    /** An outline on the XZ plane between two heights that gets an area. */
    public record Volume(float[] outline, float minY, float maxY, int area) {
    }

    /** Three floats a vertex. */
    public final FloatArray vertices = new FloatArray();
    /** Three vertex numbers a triangle, counter-clockwise seen from its front. */
    public final IntArray triangles = new IntArray();
    /** An area a triangle. */
    public final IntArray areas = new IntArray();
    public final Array<Volume> volumes = new Array<>();
    /** Six floats a link: start, end. */
    public final FloatArray linkEnds = new FloatArray();
    public final FloatArray linkRadii = new FloatArray();
    /** 1 for both ways. */
    public final IntArray linkBothWays = new IntArray();
    /** The ordinal of the link's kind. */
    public final IntArray linkKinds = new IntArray();
    public final IntArray linkIds = new IntArray();

    public float minX;
    public float minY;
    public float minZ;
    public float maxX;
    public float maxY;
    public float maxZ;

    public InputData() {
        clear();
    }

    public void clear() {
        vertices.clear();
        triangles.clear();
        areas.clear();
        volumes.clear();
        linkEnds.clear();
        linkRadii.clear();
        linkBothWays.clear();
        linkKinds.clear();
        linkIds.clear();
        minX = minY = minZ = Float.POSITIVE_INFINITY;
        maxX = maxY = maxZ = Float.NEGATIVE_INFINITY;
    }

    public void set(InputData other) {
        clear();
        vertices.addAll(other.vertices);
        triangles.addAll(other.triangles);
        areas.addAll(other.areas);
        volumes.addAll(other.volumes);
        linkEnds.addAll(other.linkEnds);
        linkRadii.addAll(other.linkRadii);
        linkBothWays.addAll(other.linkBothWays);
        linkKinds.addAll(other.linkKinds);
        linkIds.addAll(other.linkIds);
        minX = other.minX;
        minY = other.minY;
        minZ = other.minZ;
        maxX = other.maxX;
        maxY = other.maxY;
        maxZ = other.maxZ;
    }

    public void vertex(float x, float y, float z) {
        vertices.add(x, y, z);
    }

    /** Adds a triangle of vertices already added; the bounds grow by it, so vertices no triangle uses do not count. */
    public void triangle(int a, int b, int c, int area) {
        triangles.add(a, b, c);
        areas.add(area);
        grow(a * 3);
        grow(b * 3);
        grow(c * 3);
    }

    /** Whether a triangle lies wholly outside a rectangle. */
    public boolean strays(float fromX, float fromZ, float toX, float toZ) {
        if (minX >= fromX && maxX <= toX && minZ >= fromZ && maxZ <= toZ) {
            return false;
        }
        float[] v = vertices.items;
        for (int t = 0; t < triangles.size; t += 3) {
            int a = triangles.items[t] * 3;
            int b = triangles.items[t + 1] * 3;
            int c = triangles.items[t + 2] * 3;
            if (Math.max(v[a], Math.max(v[b], v[c])) < fromX || Math.min(v[a], Math.min(v[b], v[c])) > toX
                    || Math.max(v[a + 2], Math.max(v[b + 2], v[c + 2])) < fromZ
                    || Math.min(v[a + 2], Math.min(v[b + 2], v[c + 2])) > toZ) {
                return true;
            }
        }
        return false;
    }

    private void grow(int at) {
        float x = vertices.items[at];
        float y = vertices.items[at + 1];
        float z = vertices.items[at + 2];
        minX = Math.min(minX, x);
        minY = Math.min(minY, y);
        minZ = Math.min(minZ, z);
        maxX = Math.max(maxX, x);
        maxY = Math.max(maxY, y);
        maxZ = Math.max(maxZ, z);
    }
}
