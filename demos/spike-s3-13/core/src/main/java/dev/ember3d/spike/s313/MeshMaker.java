package dev.ember3d.spike.s313;

import dev.ember3d.assets.MeshData;
import java.util.Arrays;

/** Grows a mesh of boxes and other simple forms. */
final class MeshMaker {

    float[] p = new float[3 * 4096];
    float[] n = new float[3 * 4096];
    float[] c = new float[4 * 4096];
    short[] idx = new short[8192];
    int vertices;
    int indices;

    void clear() {
        vertices = 0;
        indices = 0;
    }

    int vertex(float x, float y, float z, float nx, float ny, float nz, float r, float g, float b, float a) {
        if (vertices * 3 == p.length) {
            p = Arrays.copyOf(p, p.length * 2);
            n = Arrays.copyOf(n, n.length * 2);
            c = Arrays.copyOf(c, c.length * 2);
        }
        int v = vertices++;
        p[v * 3] = x;
        p[v * 3 + 1] = y;
        p[v * 3 + 2] = z;
        n[v * 3] = nx;
        n[v * 3 + 1] = ny;
        n[v * 3 + 2] = nz;
        c[v * 4] = r;
        c[v * 4 + 1] = g;
        c[v * 4 + 2] = b;
        c[v * 4 + 3] = a;
        return v;
    }

    void triangle(int a, int b, int d) {
        if (indices + 3 > idx.length) {
            idx = Arrays.copyOf(idx, idx.length * 2);
        }
        idx[indices++] = (short) a;
        idx[indices++] = (short) b;
        idx[indices++] = (short) d;
    }

    /** A box from the ground up without its underside: 5 faces, 20 vertices. The top may be smaller by {@code bevel}. */
    void box(float cx, float y0, float cz, float w, float h, float d, float bevel, float[] col) {
        float x = w / 2f;
        float z = d / 2f;
        float tx = x - bevel;
        float tz = z - bevel;
        float y1 = y0 + h;
        quad(cx - tx, y1, cz + tz, cx + tx, y1, cz + tz, cx + tx, y1, cz - tz, cx - tx, y1, cz - tz, 0, 1, 0, col);
        quad(cx - x, y0, cz + z, cx + x, y0, cz + z, cx + tx, y1, cz + tz, cx - tx, y1, cz + tz, 0, 0, 1, col);
        quad(cx + x, y0, cz - z, cx - x, y0, cz - z, cx - tx, y1, cz - tz, cx + tx, y1, cz - tz, 0, 0, -1, col);
        quad(cx + x, y0, cz + z, cx + x, y0, cz - z, cx + tx, y1, cz - tz, cx + tx, y1, cz + tz, 1, 0, 0, col);
        quad(cx - x, y0, cz - z, cx - x, y0, cz + z, cx - tx, y1, cz + tz, cx - tx, y1, cz - tz, -1, 0, 0, col);
    }

    private void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
            float dx, float dy, float dz, float nx, float ny, float nz, float[] col) {
        int a = vertex(ax, ay, az, nx, ny, nz, col[0], col[1], col[2], 1f);
        int b = vertex(bx, by, bz, nx, ny, nz, col[0], col[1], col[2], 1f);
        int e = vertex(cx, cy, cz, nx, ny, nz, col[0], col[1], col[2], 1f);
        int f = vertex(dx, dy, dz, nx, ny, nz, col[0], col[1], col[2], 1f);
        triangle(a, b, e);
        triangle(a, e, f);
    }

    /** A ball of {@code around} by {@code up} faces, wider or flatter by the radii. */
    void ball(float cx, float cy, float cz, float r, float ry, int around, int up, float[] col) {
        int first = vertices;
        for (int j = 0; j <= up; j++) {
            double v = Math.PI * j / up;
            for (int i = 0; i <= around; i++) {
                double u = Math.PI * 2 * i / around;
                float nx = (float) (Math.sin(v) * Math.cos(u));
                float ny = (float) Math.cos(v);
                float nz = (float) (Math.sin(v) * Math.sin(u));
                vertex(cx + nx * r, cy + ny * ry, cz + nz * r, nx, ny, nz, col[0], col[1], col[2], 1f);
            }
        }
        for (int j = 0; j < up; j++) {
            for (int i = 0; i < around; i++) {
                int a = first + j * (around + 1) + i;
                int b = a + around + 1;
                triangle(a, a + 1, b);
                triangle(b, a + 1, b + 1);
            }
        }
    }

    /** Another mesh, moved, turned by quarters round Y and sized. */
    void add(MeshMaker m, float x, float y, float z, int quarters, float size) {
        int first = vertices;
        float cos = quarters == 0 ? 1f : quarters == 2 ? -1f : 0f;
        float sin = quarters == 1 ? 1f : quarters == 3 ? -1f : 0f;
        for (int i = 0; i < m.vertices; i++) {
            float px = m.p[i * 3] * size;
            float pz = m.p[i * 3 + 2] * size;
            float nx = m.n[i * 3];
            float nz = m.n[i * 3 + 2];
            vertex(x + px * cos + pz * sin, y + m.p[i * 3 + 1] * size, z - px * sin + pz * cos, nx * cos + nz * sin,
                    m.n[i * 3 + 1], -nx * sin + nz * cos, m.c[i * 4], m.c[i * 4 + 1], m.c[i * 4 + 2], m.c[i * 4 + 3]);
        }
        for (int i = 0; i < m.indices; i += 3) {
            triangle(first + (m.idx[i] & 0xffff), first + (m.idx[i + 1] & 0xffff), first + (m.idx[i + 2] & 0xffff));
        }
    }

    MeshData data() {
        MeshData d = new MeshData();
        d.positions = p;
        d.normals = n;
        d.colours = c;
        d.indices = idx;
        d.vertexCount = vertices;
        d.indexCount = indices;
        return d;
    }
}
