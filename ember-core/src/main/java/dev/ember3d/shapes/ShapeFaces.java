package dev.ember3d.shapes;

import com.badlogic.gdx.math.EarClippingTriangulator;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.ShortArray;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Corners and flat faces, counter-clockwise from outside; corners at the same place are one. Built once. */
final class ShapeFaces {

    /** Square metres: a face below it is none. */
    static final float LEAST_AREA = 1e-6f;

    final FloatArray points = new FloatArray();
    final List<int[]> faces = new ArrayList<>();
    private final Map<Long, List<Integer>> places = new HashMap<>();

    /** The number of a corner, a new one if there is none within a hundredth of a millimetre. */
    int point(float x, float y, float z) {
        long key = Math.round(x * 1e5) * 73_856_093L ^ Math.round(y * 1e5) * 19_349_663L
                ^ Math.round(z * 1e5) * 83_492_791L;
        List<Integer> there = places.computeIfAbsent(key, k -> new ArrayList<>(1));
        for (int p : there) {
            if (Math.abs(points.get(p * 3) - x) < 1e-5f && Math.abs(points.get(p * 3 + 1) - y) < 1e-5f
                    && Math.abs(points.get(p * 3 + 2) - z) < 1e-5f) {
                return p;
            }
        }
        int made = points.size / 3;
        points.add(x, y, z);
        there.add(made);
        return made;
    }

    void face(int... corners) {
        faces.add(corners);
    }

    /** Pulls an outline of the plane of X and Z, counter-clockwise from above, up from the ground. */
    static ShapeFaces upright(float[] outline, float height) {
        ShapeFaces out = new ShapeFaces();
        int n = outline.length / 2;
        int[] low = new int[n];
        int[] high = new int[n];
        for (int i = 0; i < n; i++) {
            low[n - 1 - i] = out.point(outline[i * 2], 0f, outline[i * 2 + 1]);
            high[i] = out.point(outline[i * 2], height, outline[i * 2 + 1]);
        }
        out.face(high);
        out.face(low);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            out.face(low[n - 1 - i], low[n - 1 - j], high[j], high[i]);
        }
        return out;
    }

    /** Pulls a side view, z and y of each corner in either order, from -half to half along X. */
    static ShapeFaces along(float[] given, float half) {
        float[] side = given;
        if (turning(given) < 0f) {
            side = new float[given.length];
            for (int i = 0; i < side.length; i += 2) {
                side[i] = given[side.length - 2 - i];
                side[i + 1] = given[side.length - 1 - i];
            }
        }
        ShapeFaces out = new ShapeFaces();
        int n = side.length / 2;
        int[] right = new int[n];
        int[] left = new int[n];
        for (int i = 0; i < n; i++) {
            right[i] = out.point(half, side[i * 2 + 1], side[i * 2]);
            left[n - 1 - i] = out.point(-half, side[i * 2 + 1], side[i * 2]);
        }
        out.face(right);
        out.face(left);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            out.face(right[i], left[n - 1 - i], left[n - 1 - j], right[j]);
        }
        return out;
    }

    /** Twice the area of an outline of x, z pairs, above 0 when it is counter-clockwise seen from above. */
    static float turning(float[] outline) {
        double sum = 0;
        for (int i = 0, n = outline.length; i < n; i += 2) {
            int j = (i + 2) % n;
            sum += (double) outline[i + 1] * outline[j] - (double) outline[i] * outline[j + 1];
        }
        return (float) sum;
    }

    /** The direction a face looks, its length being twice its area. */
    static Vector3 normal(FloatArray points, int[] face, Vector3 out) {
        double x = 0;
        double y = 0;
        double z = 0;
        for (int i = 0; i < face.length; i++) {
            int a = face[i] * 3;
            int b = face[(i + 1) % face.length] * 3;
            double ax = points.get(a) - points.get(face[0] * 3);
            double ay = points.get(a + 1) - points.get(face[0] * 3 + 1);
            double az = points.get(a + 2) - points.get(face[0] * 3 + 2);
            double bx = points.get(b) - points.get(face[0] * 3);
            double by = points.get(b + 1) - points.get(face[0] * 3 + 1);
            double bz = points.get(b + 2) - points.get(face[0] * 3 + 2);
            x += ay * bz - az * by;
            y += az * bx - ax * bz;
            z += ax * by - ay * bx;
        }
        return out.set((float) x, (float) y, (float) z);
    }

    /** Adds the triangles of a face to {@code out}: three places in the face's list each, counter-clockwise. */
    static void triangles(FloatArray points, int[] face, IntArray out) {
        if (face.length == 3) {
            out.addAll(0, 1, 2);
            return;
        }
        Vector3 n = normal(points, face, new Vector3());
        float ax = Math.abs(n.x);
        float ay = Math.abs(n.y);
        float az = Math.abs(n.z);
        // seen along the axis it faces most, with the two others so that it stays counter-clockwise
        int u = ax >= ay && ax >= az ? 1 : ay >= az ? 2 : 0;
        int v = (u + 1) % 3;
        boolean turned = (ax >= ay && ax >= az ? n.x : ay >= az ? n.y : n.z) < 0f;
        float[] flat = new float[face.length * 2];
        for (int i = 0; i < face.length; i++) {
            flat[i * 2] = points.get(face[i] * 3 + (turned ? v : u));
            flat[i * 2 + 1] = points.get(face[i] * 3 + (turned ? u : v));
        }
        ShortArray cut = new EarClippingTriangulator().computeTriangles(flat);
        for (int i = 0; i + 2 < cut.size; i += 3) {
            int a = cut.get(i);
            int b = cut.get(i + 1);
            int c = cut.get(i + 2);
            float area = (flat[b * 2] - flat[a * 2]) * (flat[c * 2 + 1] - flat[a * 2 + 1])
                    - (flat[c * 2] - flat[a * 2]) * (flat[b * 2 + 1] - flat[a * 2 + 1]);
            if (area >= 0f) {
                out.addAll(a, b, c);
            } else {
                out.addAll(a, c, b);
            }
        }
    }

    /** Whether two sides of a closed outline of pairs cross or touch where they are no neighbours. */
    static boolean crosses(float[] outline) {
        int n = outline.length / 2;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                boolean next = j == i + 1 || i == 0 && j == n - 1;
                if (!next && meet(outline, i, (i + 1) % n, j, (j + 1) % n)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean meet(float[] p, int a, int b, int c, int d) {
        double abc = side(p, a, b, c);
        double abd = side(p, a, b, d);
        double cda = side(p, c, d, a);
        double cdb = side(p, c, d, b);
        if (abc * abd < 0 && cda * cdb < 0) {
            return true;
        }
        return abc == 0 && between(p, a, b, c) || abd == 0 && between(p, a, b, d) || cda == 0 && between(p, c, d, a)
                || cdb == 0 && between(p, c, d, b);
    }

    private static double side(float[] p, int a, int b, int c) {
        return ((double) p[b * 2] - p[a * 2]) * ((double) p[c * 2 + 1] - p[a * 2 + 1])
                - ((double) p[b * 2 + 1] - p[a * 2 + 1]) * ((double) p[c * 2] - p[a * 2]);
    }

    private static boolean between(float[] p, int a, int b, int c) {
        return Math.min(p[a * 2], p[b * 2]) <= p[c * 2] && p[c * 2] <= Math.max(p[a * 2], p[b * 2])
                && Math.min(p[a * 2 + 1], p[b * 2 + 1]) <= p[c * 2 + 1]
                && p[c * 2 + 1] <= Math.max(p[a * 2 + 1], p[b * 2 + 1]);
    }
}
