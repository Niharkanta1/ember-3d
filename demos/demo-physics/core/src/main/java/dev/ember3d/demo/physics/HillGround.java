package dev.ember3d.demo.physics;

import dev.ember3d.physics.RigidBody;

/**
 * The ground of "Hills" (F3-076): a height field of 65 x 65 samples, half a metre apart, from -16 to 16 on both axes.
 * Flat with small bumps in the west, a slope of 2.5 m rising to the east. {@code make_yard.py} draws the model
 * {@code model.hills} from the same function.
 */
final class HillGround {

    static final int SAMPLES = 65;
    static final float CELL = 0.5f;
    /** The corner of the grid, on both axes. */
    static final float CORNER = -16f;
    /** How high the slope rises, in metres. */
    static final float RISE = 2.5f;

    private HillGround() {
    }

    /** The height in metres at (x, z). Keep it the same as {@code hills_height} in {@code make_yard.py}. */
    static float height(float x, float z) {
        float slope = RISE * smooth((x - 1f) / 10f);
        float bumps = 0.3f * (float) Math.sin(x * 0.8f) * (float) Math.cos(z * 0.7f) * (1f - smooth((x + 1f) / 3f));
        return slope + bumps;
    }

    /** The samples, row by row from the corner, x fastest. */
    static float[] heights() {
        float[] out = new float[SAMPLES * SAMPLES];
        for (int z = 0; z < SAMPLES; z++) {
            for (int x = 0; x < SAMPLES; x++) {
                out[z * SAMPLES + x] = height(CORNER + x * CELL, CORNER + z * CELL);
            }
        }
        return out;
    }

    /** The ground's body; its entity stands at the corner. */
    static RigidBody body() {
        RigidBody body = new RigidBody().heightField(heights(), SAMPLES, CELL);
        body.friction = 0.8f;
        return body;
    }

    /** The same ground as a mesh of the same triangles, to compare what capsules cost on each; at the corner too. */
    static RigidBody mesh() {
        float[] h = heights();
        RigidBody body = new RigidBody();
        body.type = RigidBody.Type.STATIC;
        body.shape = RigidBody.Shape.MESH;
        body.vertices = new float[SAMPLES * SAMPLES * 3];
        body.indices = new int[(SAMPLES - 1) * (SAMPLES - 1) * 6];
        int v = 0;
        int n = 0;
        for (int z = 0; z < SAMPLES; z++) {
            for (int x = 0; x < SAMPLES; x++) {
                body.vertices[v++] = x * CELL;
                body.vertices[v++] = h[z * SAMPLES + x];
                body.vertices[v++] = z * CELL;
                if (x < SAMPLES - 1 && z < SAMPLES - 1) {
                    int a = z * SAMPLES + x;
                    for (int index : new int[] {a, a + SAMPLES, a + SAMPLES + 1, a, a + SAMPLES + 1, a + 1}) {
                        body.indices[n++] = index;
                    }
                }
            }
        }
        return body;
    }

    private static float smooth(float t) {
        float c = Math.max(0f, Math.min(1f, t));
        return c * c * (3f - 2f * c);
    }
}
