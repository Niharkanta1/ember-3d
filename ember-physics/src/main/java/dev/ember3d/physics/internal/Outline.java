package dev.ember3d.physics.internal;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/** The lines that show the form of a hull or a mesh in the dev tools (F3-062). Reads and allocates: keep the result. */
public final class Outline {

    /** The most lines of one mesh; the debug overlay holds 20 000 for everything. */
    static final int MOST = 4000;
    private static final float HULL_ANGLE = 1f;
    private static final float MESH_ANGLE = 15f;

    /** Why the last call returned null. */
    public String error;

    private record Corner(int x, int y, int z) {
    }

    private record Edge(int a, int b) {
    }

    /** What is known of an edge: the first triangle's normal, and whether the edge is to be drawn. */
    private static final class Side {
        final float nx;
        final float ny;
        final float nz;
        boolean again;
        boolean sharp;

        Side(float nx, float ny, float nz) {
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
        }
    }

    /** The lines of a HULL, HULLS or MESH in the body's space, six numbers each; null with {@link #error}. */
    public float[] of(ShapeData data) {
        error = null;
        float[] out;
        if (data.kind == ShapeData.Kind.MESH) {
            out = edges(data.points, data.indices, MESH_ANGLE, MOST);
        } else {
            float[][] hulls = data.kind == ShapeData.Kind.HULLS ? data.parts : new float[][] {data.points};
            out = hulls(hulls);
        }
        if (out != null) {
            for (int i = 0; i < out.length; i += 3) {
                out[i] += data.offsetX;
                out[i + 1] += data.offsetY;
                out[i + 2] += data.offsetZ;
            }
        }
        return out;
    }

    private float[] hulls(float[][] hulls) {
        Natives.load();
        Shapes shapes = new Shapes();
        try {
            float[] out = new float[0];
            for (float[] hull : hulls) {
                float[] triangles = shapes.hullTriangles(hull);
                if (triangles == null) {
                    error = shapes.error;
                    return null;
                }
                int[] indices = new int[triangles.length / 3];
                for (int i = 0; i < indices.length; i++) {
                    indices[i] = i;
                }
                float[] lines = edges(triangles, indices, HULL_ANGLE, MOST);
                int before = out.length;
                out = Arrays.copyOf(out, before + lines.length);
                System.arraycopy(lines, 0, out, before, lines.length);
            }
            return out;
        } finally {
            shapes.close();
        }
    }

    /**
     * The edges that belong to one triangle only or lie between triangles that differ by more than an angle.
     *
     * @param degrees the angle
     * @param most if there are more, the longest ones
     * @return six numbers per line
     */
    static float[] edges(float[] points, int[] indices, float degrees, int most) {
        float size = 0f;
        for (float p : points) {
            size = Math.max(size, Math.abs(p));
        }
        float grid = Math.max(size * 1e-5f, 1e-6f);   // corners closer than this are one
        Map<Corner, Integer> corners = new HashMap<>();
        int[] at = new int[points.length / 3];
        for (int i = 0; i < at.length; i++) {
            Corner corner = new Corner(Math.round(points[3 * i] / grid), Math.round(points[3 * i + 1] / grid),
                    Math.round(points[3 * i + 2] / grid));
            Integer known = corners.putIfAbsent(corner, i);
            at[i] = known == null ? i : known;
        }
        float flat = (float) Math.cos(Math.toRadians(degrees));
        Map<Edge, Side> sides = new HashMap<>();
        for (int t = 0; t + 2 < indices.length; t += 3) {
            int a = at[indices[t]];
            int b = at[indices[t + 1]];
            int c = at[indices[t + 2]];
            float ux = points[3 * b] - points[3 * a];
            float uy = points[3 * b + 1] - points[3 * a + 1];
            float uz = points[3 * b + 2] - points[3 * a + 2];
            float vx = points[3 * c] - points[3 * a];
            float vy = points[3 * c + 1] - points[3 * a + 1];
            float vz = points[3 * c + 2] - points[3 * a + 2];
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (!(length > 0f)) {
                continue;   // a triangle without area has no direction
            }
            note(sides, a, b, nx / length, ny / length, nz / length, flat);
            note(sides, b, c, nx / length, ny / length, nz / length, flat);
            note(sides, c, a, nx / length, ny / length, nz / length, flat);
        }
        Edge[] drawn = sides.entrySet().stream().filter(e -> e.getValue().sharp || !e.getValue().again)
                .map(Map.Entry::getKey).sorted((e, f) -> {
                    int byLength = Float.compare(length2(points, f), length2(points, e));
                    return byLength != 0 ? byLength : e.a != f.a ? Integer.compare(e.a, f.a)
                            : Integer.compare(e.b, f.b);
                }).limit(most).toArray(Edge[]::new);
        float[] out = new float[drawn.length * 6];
        for (int i = 0; i < drawn.length; i++) {
            System.arraycopy(points, 3 * drawn[i].a, out, 6 * i, 3);
            System.arraycopy(points, 3 * drawn[i].b, out, 6 * i + 3, 3);
        }
        return out;
    }

    private static void note(Map<Edge, Side> sides, int a, int b, float nx, float ny, float nz, float flat) {
        Edge edge = new Edge(Math.min(a, b), Math.max(a, b));
        Side side = sides.get(edge);
        if (side == null) {
            sides.put(edge, new Side(nx, ny, nz));
        } else {
            side.again = true;
            side.sharp |= side.nx * nx + side.ny * ny + side.nz * nz < flat;
        }
    }

    private static float length2(float[] points, Edge edge) {
        float x = points[3 * edge.a] - points[3 * edge.b];
        float y = points[3 * edge.a + 1] - points[3 * edge.b + 1];
        float z = points[3 * edge.a + 2] - points[3 * edge.b + 2];
        return x * x + y * y + z * z;
    }
}
