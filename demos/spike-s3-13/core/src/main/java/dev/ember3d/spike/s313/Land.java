package dev.ember3d.spike.s313;

/** The ground of 256 x 256 m, from sines. */
final class Land {

    static final int SIZE = 256;

    private Land() {
    }

    static float height(float x, float z) {
        return (float) (5.0 * Math.sin(x * 0.035) * Math.cos(z * 0.029) + 1.6 * Math.sin(x * 0.11 + z * 0.07)
                + 0.35 * Math.sin(x * 0.41) * Math.sin(z * 0.37));
    }

    /** Four weights that add up to 1. */
    static void weights(float x, float z, float[] out) {
        float a = (float) (0.5 + 0.5 * Math.sin(x * 0.05 + 1));
        float b = (float) (0.5 + 0.5 * Math.sin(z * 0.06));
        out[0] = a * b;
        out[1] = a * (1f - b);
        out[2] = (1f - a) * b;
        out[3] = (1f - a) * (1f - b);
    }

    /** One chunk of {@code cells} metres a side, every {@code step}th sample, with skirts a metre deep. */
    static void chunk(MeshMaker m, int x0, int z0, int cells, int step, boolean weights) {
        m.clear();
        int side = cells / step + 1;
        float[] w = new float[4];
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                vertex(m, x0, z0, i * step, j * step, 0f, weights, w);
            }
        }
        for (int j = 0; j + 1 < side; j++) {
            for (int i = 0; i + 1 < side; i++) {
                int a = j * side + i;
                m.triangle(a, a + side, a + 1);
                m.triangle(a + 1, a + side, a + side + 1);
            }
        }
        for (int e = 0; e < 4; e++) {
            int first = m.vertices;
            for (int k = 0; k < side; k++) {
                int i = e == 0 ? k : e == 1 ? side - 1 : e == 2 ? side - 1 - k : 0;
                int j = e == 0 ? 0 : e == 1 ? k : e == 2 ? side - 1 : side - 1 - k;
                vertex(m, x0, z0, i * step, j * step, 1f, weights, w);
                if (k > 0) {
                    int pi = e == 0 ? k - 1 : e == 1 ? side - 1 : e == 2 ? side - k : 0;
                    int pj = e == 0 ? 0 : e == 1 ? k - 1 : e == 2 ? side - 1 : side - k;
                    int up = pj * side + pi;
                    int up2 = j * side + i;
                    m.triangle(up, up2, first + k - 1);
                    m.triangle(up2, first + k, first + k - 1);
                }
            }
        }
    }

    private static void vertex(MeshMaker m, int x0, int z0, int i, int j, float down, boolean weights, float[] w) {
        float x = x0 + i;
        float z = z0 + j;
        float nx = height(x - 0.5f, z) - height(x + 0.5f, z);
        float nz = height(x, z - 0.5f) - height(x, z + 0.5f);
        float len = (float) Math.sqrt(nx * nx + 1f + nz * nz);
        weights(x, z, w);
        if (!weights) {
            float g = 0.28f + 0.12f * w[0];
            m.vertex(i, height(x, z) - down, j, nx / len, 1f / len, nz / len, 0.2f + 0.2f * w[1], g, 0.12f, 1f);
        } else {
            m.vertex(i, height(x, z) - down, j, nx / len, 1f / len, nz / len, w[0], w[1], w[2], w[3]);
        }
    }
}
