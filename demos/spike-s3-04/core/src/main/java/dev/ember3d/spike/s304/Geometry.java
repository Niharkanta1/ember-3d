package dev.ember3d.spike.s304;

import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;

/** A triangle soup in world space: boxes, ramps and grids, with walkable faces turned up for Recast. */
final class Geometry {

    final FloatArray vertices = new FloatArray();
    final IntArray triangles = new IntArray();

    int vertex(float x, float y, float z) {
        vertices.add(x);
        vertices.add(y);
        vertices.add(z);
        return vertices.size / 3 - 1;
    }

    /** A triangle whose normal points up (Recast marks a triangle walkable by its normal); sides keep any order. */
    void triangle(int a, int b, int c) {
        float[] v = vertices.items;
        float e0x = v[b * 3] - v[a * 3], e0y = v[b * 3 + 1] - v[a * 3 + 1], e0z = v[b * 3 + 2] - v[a * 3 + 2];
        float e1x = v[c * 3] - v[a * 3], e1y = v[c * 3 + 1] - v[a * 3 + 1], e1z = v[c * 3 + 2] - v[a * 3 + 2];
        float ny = e0z * e1x - e0x * e1z;
        if (ny < 0f) {
            triangles.add(a, c, b);
        } else {
            triangles.add(a, b, c);
        }
        if (e0y == 0f && e1y == 0f && ny == 0f) {
            throw new IllegalStateException("degenerate triangle");
        }
    }

    void quad(int a, int b, int c, int d) {
        triangle(a, b, c);
        triangle(a, c, d);
    }

    /** A box's top and four sides (no bottom). */
    void box(float x0, float y0, float z0, float x1, float y1, float z1) {
        int a = vertex(x0, y0, z0), b = vertex(x1, y0, z0), c = vertex(x1, y0, z1), d = vertex(x0, y0, z1);
        int e = vertex(x0, y1, z0), f = vertex(x1, y1, z0), g = vertex(x1, y1, z1), h = vertex(x0, y1, z1);
        quad(e, f, g, h);
        quad(a, b, f, e);
        quad(b, c, g, f);
        quad(c, d, h, g);
        quad(d, a, e, h);
    }

    /** A ramp along Z from (z0, y0) to (z1, y1), between x0 and x1, filled down to the ground at 0. */
    void rampZ(float x0, float x1, float z0, float y0, float z1, float y1) {
        int a = vertex(x0, y0, z0), b = vertex(x1, y0, z0), c = vertex(x1, y1, z1), d = vertex(x0, y1, z1);
        quad(a, b, c, d);
        side(x0, z0, y0, x0, z1, y1);
        side(x1, z0, y0, x1, z1, y1);
    }

    /** A ramp along X from (x0, y0) to (x1, y1), between z0 and z1, filled down to the ground at 0. */
    void rampX(float z0, float z1, float x0, float y0, float x1, float y1) {
        int a = vertex(x0, y0, z0), b = vertex(x0, y0, z1), c = vertex(x1, y1, z1), d = vertex(x1, y1, z0);
        quad(a, b, c, d);
        side(x0, z0, y0, x1, z0, y1);
        side(x0, z1, y0, x1, z1, y1);
    }

    private void side(float xa, float za, float ya, float xb, float zb, float yb) {
        int a = vertex(xa, 0f, za), b = vertex(xb, 0f, zb), c = vertex(xb, yb, zb), d = vertex(xa, ya, za);
        triangles.add(a, b, c);
        triangles.add(a, c, d);
    }

    /** A grid of heights, {@code samples} a side, {@code spacing} apart, from (x0, z0). */
    void heights(float x0, float z0, float spacing, int samples, float[] heights) {
        int first = vertices.size / 3;
        for (int z = 0; z < samples; z++) {
            for (int x = 0; x < samples; x++) {
                vertex(x0 + x * spacing, heights[z * samples + x], z0 + z * spacing);
            }
        }
        for (int z = 0; z < samples - 1; z++) {
            for (int x = 0; x < samples - 1; x++) {
                int i = first + z * samples + x;
                quad(i, i + 1, i + 1 + samples, i + samples);
            }
        }
    }

    void add(Geometry other) {
        int base = vertices.size / 3;
        vertices.addAll(other.vertices);
        for (int i = 0; i < other.triangles.size; i++) {
            triangles.add(base + other.triangles.get(i));
        }
    }

    float[] vertexArray() {
        return vertices.toArray();
    }

    int[] triangleArray() {
        return triangles.toArray();
    }
}
