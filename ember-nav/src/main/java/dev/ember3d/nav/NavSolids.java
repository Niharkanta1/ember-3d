package dev.ember3d.nav;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds the closed convex parts of a mesh: boxes, pillars, wedges. Their inside is no place to walk (F3-099). */
final class NavSolids {

    /** How far a corner may stick out of a face, metres: rounding of turned things. */
    private static final float FLAT = 0.002f;
    /** Corners closer than this are one, metres. */
    private static final float WELD = 0.0005f;
    /** Triangles times corners of one part, at most; finer parts are taken for surfaces, to keep loading short. */
    private static final long MOST = 2_000_000L;

    /**
     * One part.
     *
     * @param outline around it on XZ: x, z, x, z, ...
     * @param flatTop whether all that faces up is its level top
     */
    record Solid(float[] outline, float minY, float maxY, boolean flatTop) {
    }

    private record Corner(int x, int y, int z) {
    }

    private NavSolids() {
    }

    /** The parts of the triangles from {@code firstIndex} on, whose vertices lie from {@code firstVertex} on. */
    static List<Solid> find(float[] vertices, int firstVertex, int vertexCount, int[] indices, int firstIndex,
            int indexCount) {
        int[] same = weld(vertices, firstVertex, vertexCount);
        int[] group = new int[vertexCount];
        for (int i = 0; i < vertexCount; i++) {
            group[i] = i;
        }
        for (int i = 0; i < indexCount; i += 3) {
            int a = root(group, same[indices[firstIndex + i] - firstVertex]);
            group[root(group, same[indices[firstIndex + i + 1] - firstVertex])] = a;
            group[root(group, same[indices[firstIndex + i + 2] - firstVertex])] = a;
        }
        Map<Integer, IntArray> parts = new HashMap<>();
        List<IntArray> inOrder = new ArrayList<>();
        for (int i = 0; i < indexCount; i += 3) {
            int a = same[indices[firstIndex + i] - firstVertex];
            int b = same[indices[firstIndex + i + 1] - firstVertex];
            int c = same[indices[firstIndex + i + 2] - firstVertex];
            if (a == b || b == c || c == a) {
                continue;
            }
            parts.computeIfAbsent(root(group, a), k -> {
                IntArray part = new IntArray();
                inOrder.add(part);
                return part;
            }).add(a, b, c);
        }
        List<Solid> out = new ArrayList<>();
        for (IntArray part : inOrder) {
            Solid solid = solid(vertices, firstVertex, part);
            if (solid != null) {
                out.add(solid);
            }
        }
        return out;
    }

    /** For each vertex the first one in the same place. */
    private static int[] weld(float[] vertices, int first, int count) {
        Map<Corner, Integer> known = new HashMap<>();
        int[] same = new int[count];
        for (int i = 0; i < count; i++) {
            int at = (first + i) * 3;
            Integer before = known.putIfAbsent(new Corner(Math.round(vertices[at] / WELD),
                    Math.round(vertices[at + 1] / WELD), Math.round(vertices[at + 2] / WELD)), i);
            same[i] = before == null ? i : before;
        }
        return same;
    }

    private static int root(int[] group, int i) {
        while (group[i] != i) {
            group[i] = group[group[i]];
            i = group[i];
        }
        return i;
    }

    /** A part as a solid, or null if it is open or not convex. */
    private static Solid solid(float[] vertices, int first, IntArray part) {
        int[] corners = Arrays.stream(part.toArray()).distinct().toArray();
        if (part.size < 12 || (long) corners.length * part.size / 3 > MOST || !closed(part)) {
            return null;
        }
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int c : corners) {
            minY = Math.min(minY, vertices[(first + c) * 3 + 1]);
            maxY = Math.max(maxY, vertices[(first + c) * 3 + 1]);
        }
        Vector3 a = new Vector3();
        Vector3 b = new Vector3();
        Vector3 c = new Vector3();
        Vector3 normal = new Vector3();
        boolean flatTop = true;
        for (int t = 0; t < part.size; t += 3) {
            corner(vertices, first + part.get(t), a);
            corner(vertices, first + part.get(t + 1), b);
            corner(vertices, first + part.get(t + 2), c);
            normal.set(b).sub(a).crs(c.x - a.x, c.y - a.y, c.z - a.z);
            if (normal.len2() < 1e-12f) {
                continue;
            }
            normal.nor();
            for (int k : corners) {
                int at = (first + k) * 3;
                if (normal.dot(vertices[at] - a.x, vertices[at + 1] - a.y, vertices[at + 2] - a.z) > FLAT) {
                    return null;
                }
            }
            if (normal.y > 0.01f && Math.min(a.y, Math.min(b.y, c.y)) < maxY - 0.02f) {
                flatTop = false;
            }
        }
        float[] outline = outline(vertices, first, corners);
        return outline.length < 6 ? null : new Solid(outline, minY, maxY, flatTop);
    }

    /** Whether each edge has a triangle on both sides. */
    private static boolean closed(IntArray part) {
        Set<Long> edges = new HashSet<>();
        for (int t = 0; t < part.size; t += 3) {
            for (int k = 0; k < 3; k++) {
                if (!edges.add(edge(part.get(t + k), part.get(t + (k + 1) % 3)))) {
                    return false;
                }
            }
        }
        for (long edge : edges) {
            if (!edges.contains(edge((int) edge, (int) (edge >>> 32)))) {
                return false;
            }
        }
        return true;
    }

    private static long edge(int from, int to) {
        return (long) from << 32 | to;
    }

    private static void corner(float[] vertices, int vertex, Vector3 out) {
        out.set(vertices[vertex * 3], vertices[vertex * 3 + 1], vertices[vertex * 3 + 2]);
    }

    /** The convex hull seen from above (Andrew's monotone chain). */
    private static float[] outline(float[] vertices, int first, int[] corners) {
        float[][] points = new float[corners.length][];
        for (int i = 0; i < corners.length; i++) {
            int at = (first + corners[i]) * 3;
            points[i] = new float[] {vertices[at], vertices[at + 2]};
        }
        Arrays.sort(points, Comparator.<float[]>comparingDouble(p -> p[0]).thenComparingDouble(p -> p[1]));
        float[][] hull = new float[points.length * 2][];
        int n = 0;
        for (int pass = 0; pass < 2; pass++) {
            int start = n;
            for (int i = 0; i < points.length; i++) {
                float[] p = points[pass == 0 ? i : points.length - 1 - i];
                while (n >= start + 2 && turn(hull[n - 2], hull[n - 1], p) <= 1e-7f) {
                    n--;
                }
                hull[n++] = p;
            }
            n--;   // the last one starts the other side
        }
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            out[i * 2] = hull[i][0];
            out[i * 2 + 1] = hull[i][1];
        }
        return out;
    }

    private static float turn(float[] a, float[] b, float[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }
}
