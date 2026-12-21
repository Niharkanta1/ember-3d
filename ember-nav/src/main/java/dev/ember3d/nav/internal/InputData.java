package dev.ember3d.nav.internal;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntIntMap;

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

    /** Adds all of another input. */
    public void add(InputData other) {
        int first = vertices.size / 3;
        vertices.addAll(other.vertices);
        for (int i = 0; i < other.triangles.size; i++) {
            triangles.add(first + other.triangles.items[i]);
        }
        areas.addAll(other.areas);
        volumes.addAll(other.volumes);
        linkEnds.addAll(other.linkEnds);
        linkRadii.addAll(other.linkRadii);
        linkBothWays.addAll(other.linkBothWays);
        linkKinds.addAll(other.linkKinds);
        linkIds.addAll(other.linkIds);
        minX = Math.min(minX, other.minX);
        minY = Math.min(minY, other.minY);
        minZ = Math.min(minZ, other.minZ);
        maxX = Math.max(maxX, other.maxX);
        maxY = Math.max(maxY, other.maxY);
        maxZ = Math.max(maxZ, other.maxZ);
    }

    /** Adds what reaches into a rectangle to another input: triangles, volumes, and links with an end in it. */
    public void cut(float fromX, float fromZ, float toX, float toZ, InputData out) {
        float[] v = vertices.items;
        IntIntMap moved = new IntIntMap();
        for (int t = 0; t < triangles.size; t += 3) {
            int a = triangles.items[t];
            int b = triangles.items[t + 1];
            int c = triangles.items[t + 2];
            if (!outside(v, a * 3, b * 3, c * 3, fromX, fromZ, toX, toZ)) {
                out.triangle(moved(a, moved, out), moved(b, moved, out), moved(c, moved, out), areas.items[t / 3]);
            }
        }
        for (Volume volume : volumes) {
            float x0 = Float.MAX_VALUE;
            float z0 = Float.MAX_VALUE;
            float x1 = -Float.MAX_VALUE;
            float z1 = -Float.MAX_VALUE;
            for (int i = 0; i < volume.outline.length; i += 2) {
                x0 = Math.min(x0, volume.outline[i]);
                x1 = Math.max(x1, volume.outline[i]);
                z0 = Math.min(z0, volume.outline[i + 1]);
                z1 = Math.max(z1, volume.outline[i + 1]);
            }
            if (x1 >= fromX && x0 <= toX && z1 >= fromZ && z0 <= toZ) {
                out.volumes.add(volume);
            }
        }
        for (int i = 0; i < linkRadii.size; i++) {
            float[] e = linkEnds.items;
            int at = i * 6;
            if (inside(e[at], e[at + 2], fromX, fromZ, toX, toZ)
                    || inside(e[at + 3], e[at + 5], fromX, fromZ, toX, toZ)) {
                out.linkEnds.addAll(e, at, 6);
                out.linkRadii.add(linkRadii.items[i]);
                out.linkBothWays.add(linkBothWays.items[i]);
                out.linkKinds.add(linkKinds.items[i]);
                out.linkIds.add(linkIds.items[i]);
            }
        }
    }

    private int moved(int vertex, IntIntMap moved, InputData out) {
        int there = moved.get(vertex, -1);
        if (there < 0) {
            there = out.vertices.size / 3;
            moved.put(vertex, there);
            out.vertices.addAll(vertices.items, vertex * 3, 3);
        }
        return there;
    }

    private static boolean inside(float x, float z, float fromX, float fromZ, float toX, float toZ) {
        return x >= fromX && x <= toX && z >= fromZ && z <= toZ;
    }

    /** FNV-1a over all numbers; the bits of floats, with one zero. */
    public long hash() {
        long h = 0xcbf29ce484222325L;
        h = hash(h, vertices);
        h = hash(h, triangles);
        h = hash(h, areas);
        for (Volume volume : volumes) {
            for (float value : volume.outline) {
                h = hash(h, Float.floatToIntBits(value + 0f));
            }
            h = hash(h, Float.floatToIntBits(volume.minY + 0f));
            h = hash(h, Float.floatToIntBits(volume.maxY + 0f));
            h = hash(h, volume.area);
        }
        h = hash(h, volumes.size);
        h = hash(h, linkEnds);
        h = hash(h, linkRadii);
        h = hash(h, linkBothWays);
        h = hash(h, linkKinds);
        return hash(h, linkIds);
    }

    private static long hash(long h, FloatArray values) {
        for (int i = 0; i < values.size; i++) {
            h = hash(h, Float.floatToIntBits(values.items[i] + 0f));
        }
        return hash(h, values.size);
    }

    private static long hash(long h, IntArray values) {
        for (int i = 0; i < values.size; i++) {
            h = hash(h, values.items[i]);
        }
        return hash(h, values.size);
    }

    private static long hash(long h, int value) {
        return (h ^ value) * 0x100000001b3L;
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
            if (outside(v, a, b, c, fromX, fromZ, toX, toZ)) {
                return true;
            }
        }
        return false;
    }

    private static boolean outside(float[] v, int a, int b, int c, float fromX, float fromZ, float toX, float toZ) {
        return Math.max(v[a], Math.max(v[b], v[c])) < fromX || Math.min(v[a], Math.min(v[b], v[c])) > toX
                || Math.max(v[a + 2], Math.max(v[b + 2], v[c + 2])) < fromZ
                || Math.min(v[a + 2], Math.min(v[b + 2], v[c + 2])) > toZ;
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
