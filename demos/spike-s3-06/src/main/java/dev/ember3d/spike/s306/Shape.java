package dev.ember3d.spike.s306;

import com.badlogic.gdx.math.Vector3;
import org.lwjgl.opengl.GL33C;

/** A mesh made by numbers: place, normal, texture place, tangent, and bones where it bends. */
final class Shape {

    final int vao;
    final int indices;
    final float radius;
    final boolean skinned;

    private Shape(float[] v, int[] i, int stride) {
        skinned = stride == 20;
        indices = i.length;
        float most = 0f;
        for (int k = 0; k < v.length; k += stride) {
            most = Math.max(most, Vector3.len(v[k], v[k + 1], v[k + 2]));
        }
        radius = most;
        vao = GL33C.glGenVertexArrays();
        GL33C.glBindVertexArray(vao);
        GL33C.glBindBuffer(GL33C.GL_ARRAY_BUFFER, GL33C.glGenBuffers());
        GL33C.glBufferData(GL33C.GL_ARRAY_BUFFER, v, GL33C.GL_STATIC_DRAW);
        GL33C.glBindBuffer(GL33C.GL_ELEMENT_ARRAY_BUFFER, GL33C.glGenBuffers());
        GL33C.glBufferData(GL33C.GL_ELEMENT_ARRAY_BUFFER, i, GL33C.GL_STATIC_DRAW);
        int[] sizes = {3, 3, 2, 4, 4, 4};
        int at = 0;
        for (int a = 0; at < stride; a++) {
            GL33C.glEnableVertexAttribArray(a);
            GL33C.glVertexAttribPointer(a, sizes[a], GL33C.GL_FLOAT, false, stride * 4, at * 4L);
            at += sizes[a];
        }
    }

    private static float bent(double a, float e) {
        return (float) (Math.signum(a) * Math.pow(Math.abs(a), e));
    }

    /** Ball (1, 1), barrel (0.2, 1), crate with round edges (0.2, 0.2). */
    static Shape ellipsoid(float sx, float sy, float sz, float e1, float e2, int around, int up) {
        float[] v = new float[(around + 1) * (up + 1) * 12];
        int k = 0;
        for (int y = 0; y <= up; y++) {
            double a = Math.PI * ((double) y / up - 0.5);
            for (int x = 0; x <= around; x++) {
                double b = 2 * Math.PI * x / around;
                float cy = bent(Math.cos(a), e1);
                float ny = bent(Math.cos(a), 2 - e1);
                Vector3 n = new Vector3(ny * bent(Math.cos(b), 2 - e2) / sx, bent(Math.sin(a), 2 - e1) / sy,
                        ny * bent(Math.sin(b), 2 - e2) / sz).nor();
                Vector3 t = new Vector3((float) -Math.sin(b), 0f, (float) Math.cos(b));
                t.mulAdd(n, -t.dot(n)).nor();
                k = put(v, k, sx * cy * bent(Math.cos(b), e2), sy * bent(Math.sin(a), e1),
                        sz * cy * bent(Math.sin(b), e2), n, 3f * x / around, 1.5f * y / up, t);
            }
        }
        return new Shape(v, grid(v, 12, around, up, 0, 1), 12);
    }

    static Shape ring(float radius, float thick, int around, int across) {
        float[] v = new float[(around + 1) * (across + 1) * 12];
        int k = 0;
        for (int y = 0; y <= across; y++) {
            double a = 2 * Math.PI * y / across;
            for (int x = 0; x <= around; x++) {
                double b = 2 * Math.PI * x / around;
                Vector3 n = new Vector3((float) (Math.cos(a) * Math.cos(b)), (float) Math.sin(a),
                        (float) (Math.cos(a) * Math.sin(b)));
                float r = radius + thick * (float) Math.cos(a);
                k = put(v, k, r * (float) Math.cos(b), thick * n.y, r * (float) Math.sin(b), n, 6f * x / around,
                        1f * y / across, new Vector3((float) -Math.sin(b), 0f, (float) Math.cos(b)));
            }
        }
        return new Shape(v, grid(v, 12, around, across, 0, 1), 12);
    }

    /** A box of six flat sides whose texture repeats every 2 m, in the middle of its place. */
    static Shape box(float w, float h, float d) {
        float[] v = new float[6 * 4 * 12];
        int[] all = new int[36];
        int k = 0;
        Vector3[] ns = {Vector3.X, Vector3.Y, Vector3.Z};
        for (int s = 0; s < 6; s++) {
            Vector3 n = new Vector3(ns[s / 2]).scl(s % 2 == 0 ? 1f : -1f);
            Vector3 t = new Vector3(s / 2 == 0 ? Vector3.Z : Vector3.X);
            Vector3 u = new Vector3(n).crs(t);
            float a = s / 2 == 0 ? d : w;
            float b = s / 2 == 1 ? d : h;
            float c = s / 2 == 0 ? w : s / 2 == 1 ? h : d;
            for (int i = 0; i < 4; i++) {
                float x = (i % 2 - 0.5f) * a;
                float y = (i / 2 - 0.5f) * b;
                k = put(v, k, t.x * x + u.x * y + n.x * c / 2, t.y * x + u.y * y + n.y * c / 2,
                        t.z * x + u.z * y + n.z * c / 2, n, x / 2, y / 2, t);
            }
            System.arraycopy(grid(v, 12, 1, 1, s * 4, 1), 0, all, s * 6, 6);
        }
        return new Shape(v, all, 12);
    }

    /** Where the six limbs of a figure begin, and which way they go; each has four bones. */
    static final float[][] LIMBS = {{-0.12f, 0.95f, -1f, 0.09f, 0.95f}, {0.12f, 0.95f, -1f, 0.09f, 0.95f},
            {-0.27f, 1.5f, -1f, 0.06f, 0.7f}, {0.27f, 1.5f, -1f, 0.06f, 0.7f}, {0f, 0.9f, 1f, 0.2f, 0.7f},
            {0f, 1.5f, 1f, 0.11f, 0.35f}};

    static Shape figure(int around, int along) {
        float[] v = new float[6 * (around + 1) * (along + 1) * 20];
        int[] all = new int[6 * around * along * 6];
        int k = 0;
        for (int limb = 0; limb < 6; limb++) {
            float[] l = LIMBS[limb];
            for (int y = 0; y <= along; y++) {
                float f = (float) y / along;
                float r = l[3] * (float) Math.sqrt(Math.max(0f, 1f - Math.pow(Math.abs(2f * f - 1f), 6)));
                for (int x = 0; x <= around; x++) {
                    double b = 2 * Math.PI * x / around;
                    Vector3 n = new Vector3((float) Math.cos(b), (f - 0.5f) * l[2] * 0.4f, (float) Math.sin(b)).nor();
                    Vector3 t = new Vector3((float) -Math.sin(b), 0f, (float) Math.cos(b));
                    put(v, k, l[0] + r * (float) Math.cos(b), l[1] + l[2] * l[4] * f, r * (float) Math.sin(b), n,
                            2f * x / around, 2f * f, t);
                    float bone = Math.max(0f, Math.min(3f, f * 4f - 0.5f));
                    int low = Math.min(2, (int) bone);
                    v[k + 12] = limb * 4 + low;
                    v[k + 13] = limb * 4 + low + 1;
                    v[k + 16] = 1f - (bone - low);
                    v[k + 17] = bone - low;
                    k += 20;
                }
            }
            int[] part = grid(v, 20, around, along, limb * (around + 1) * (along + 1), 1);
            System.arraycopy(part, 0, all, limb * part.length, part.length);
        }
        return new Shape(v, all, 20);
    }

    /** A bare tree: tapering tubes that divide. */
    static Shape tree(long seed) {
        java.util.List<float[]> parts = new java.util.ArrayList<>();
        branch(new java.util.Random(seed), parts, new Vector3(), new Vector3(0f, 1f, 0f), 2.6f, 0.26f, 6);
        int size = 9 * 5;
        float[] v = new float[parts.size() * size * 12];
        int[] all = new int[parts.size() * 8 * 4 * 6];
        for (int i = 0; i < parts.size(); i++) {
            System.arraycopy(parts.get(i), 0, v, i * size * 12, size * 12);
            System.arraycopy(grid(v, 12, 8, 4, i * size, 1), 0, all, i * 192, 192);
        }
        return new Shape(v, all, 12);
    }

    private static void branch(java.util.Random r, java.util.List<float[]> parts, Vector3 from, Vector3 dir, float length,
            float thick, int left) {
        float[] v = new float[9 * 5 * 12];
        int k = 0;
        Vector3 at = new Vector3(from);
        Vector3 d = new Vector3(dir);
        for (int y = 0; y < 5; y++) {
            Vector3 x = new Vector3(d).crs(0.3f, 0.1f, 1f).nor();
            Vector3 z = new Vector3(d).crs(x).nor();
            float w = thick * (1f - 0.35f * y / 4f);
            for (int i = 0; i < 9; i++) {
                float a = i * 0.7854f;
                Vector3 n = new Vector3(x).scl((float) Math.cos(a)).mulAdd(z, (float) Math.sin(a));
                k = put(v, k, at.x + n.x * w, at.y + n.y * w, at.z + n.z * w, n, i / 8f, y / 4f, d);
            }
            if (y < 4) {
                at.mulAdd(d, length / 4f);
                d.add((r.nextFloat() - 0.5f) * 0.35f, 0.04f, (r.nextFloat() - 0.5f) * 0.35f).nor();
            }
        }
        parts.add(v);
        for (int i = 0; left > 0 && i < (left > 4 ? 3 : 2); i++) {
            Vector3 to = new Vector3(d).add((r.nextFloat() - 0.5f) * 1.7f, (r.nextFloat() - 0.3f) * 0.6f,
                    (r.nextFloat() - 0.5f) * 1.7f).nor();
            branch(r, parts, at, to, length * (0.62f + r.nextFloat() * 0.2f), thick * 0.6f, left - 1);
        }
    }

    private static int put(float[] v, int k, float x, float y, float z, Vector3 n, float u, float w, Vector3 t) {
        float[] all = {x, y, z, n.x, n.y, n.z, u, w, t.x, t.y, t.z, 1f};
        System.arraycopy(all, 0, v, k, 12);
        return k + 12;
    }

    /** Triangles of a grid of vertices, each turned so that its front is where its normals point. */
    private static int[] grid(float[] v, int stride, int across, int up, int first, int step) {
        int[] out = new int[across * up * 6];
        int k = 0;
        for (int y = 0; y < up; y++) {
            for (int x = 0; x < across; x++) {
                int a = first + y * (across + 1) + x;
                int[] two = {a, a + 1, a + across + 1, a + 1, a + across + 2, a + across + 1};
                for (int t = 0; t < 6; t += 3) {
                    Vector3 p = at(v, two[t] * stride);
                    Vector3 face = at(v, two[t + 1] * stride).sub(p).crs(at(v, two[t + 2] * stride).sub(p));
                    Vector3 n = at(v, two[t] * stride + 3).add(at(v, two[t + 1] * stride + 3))
                            .add(at(v, two[t + 2] * stride + 3));
                    boolean turn = face.dot(n) < 0f;
                    out[k++] = two[t];
                    out[k++] = two[turn ? t + 2 : t + 1];
                    out[k++] = two[turn ? t + 1 : t + 2];
                }
            }
        }
        return out;
    }

    private static Vector3 at(float[] v, int k) {
        return new Vector3(v[k], v[k + 1], v[k + 2]);
    }
}
