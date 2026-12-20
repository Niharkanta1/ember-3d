package dev.ember3d.spike.s304;

import java.util.Random;

/**
 * The spike's hand-made level, 100 x 100 m, built in code: platforms 3 m high reached by ramps of 20 and 35 degrees
 * and one with a 50 degree slope that is not walked; steps of 0.3 and 0.6 m; a 1 m block with a ramp on one side and
 * a drop link on the other; a bridge 4 m over a road (walked on and under); a building with an upper floor reached by
 * a 30 degree stair, walked under too; 40 boxes; and a crate that moves (item 6).
 */
final class TestLevel {

    static final float SIZE = 100f;
    /** The drop link of the 1 m block: from its top at the west edge down to the ground. */
    static final float[] DROP_START = {70.3f, 1f, 30f};
    static final float[] DROP_END = {68.6f, 0f, 30f};
    /** Where the moving crate stands at first, and its half size. */
    static final float CRATE_X = 50f, CRATE_Z = 48f, CRATE_HALF = 0.75f;

    private TestLevel() {
    }

    static Geometry build() {
        Geometry g = new Geometry();
        // The ground, a grid of 10 m squares (Recast's chunky mesh likes smaller triangles than one 100 m square).
        for (int z = 0; z < 10; z++) {
            for (int x = 0; x < 10; x++) {
                int a = g.vertex(x * 10f, 0f, z * 10f), b = g.vertex(x * 10f + 10f, 0f, z * 10f);
                int c = g.vertex(x * 10f + 10f, 0f, z * 10f + 10f), d = g.vertex(x * 10f, 0f, z * 10f + 10f);
                g.quad(a, b, c, d);
            }
        }
        // Platforms 3 m high with ramps of 20, 35 and 50 degrees down to the south.
        platform(g, 10f, 20f, 20f);
        platform(g, 30f, 40f, 35f);
        platform(g, 50f, 60f, 50f);
        // Steps of 0.3 and 0.6 m.
        g.box(70f, 0f, 10f, 80f, 0.3f, 20f);
        g.box(85f, 0f, 10f, 95f, 0.6f, 20f);
        // A 1 m block: a ramp up its east side, a drop link down its west side.
        g.box(70f, 0f, 25f, 80f, 1f, 35f);
        g.rampX(25f, 35f, 80f, 1f, 80f + 1f / tan(20f), 0f);
        // A bridge over a road: a deck at 4 m from x 40 to 60, ramps of 20 degrees down at both ends.
        g.box(40f, 3.7f, 58f, 60f, 4f, 72f);
        g.rampX(58f, 72f, 40f, 4f, 40f - 4f / tan(20f), 0f);
        g.rampX(58f, 72f, 60f, 4f, 60f + 4f / tan(20f), 0f);
        // A building: an upper floor at 4 m on four pillars, a wall on it with a gap, a stair of 30 degrees.
        g.box(10f, 3.7f, 75f, 30f, 4f, 95f);
        g.box(10f, 0f, 75f, 11f, 3.7f, 76f);
        g.box(29f, 0f, 75f, 30f, 3.7f, 76f);
        g.box(10f, 0f, 94f, 11f, 3.7f, 95f);
        g.box(29f, 0f, 94f, 30f, 3.7f, 95f);
        g.box(19.8f, 4f, 75f, 20.2f, 6.5f, 90f);
        g.rampZ(12f, 16f, 75f, 4f, 75f - 4f / tan(30f), 0f);
        // 40 boxes of 1 m.
        Random random = new Random(4);
        for (int i = 0; i < 20; i++) {
            float x = 4f + i * 4.6f + random.nextFloat();
            float z = 44f + random.nextFloat() * 8f;
            if (Math.abs(x - CRATE_X) < 3f) {
                z = 54f;
            }
            g.box(x, 0f, z, x + 1f, 1f, z + 1f);
        }
        for (int i = 0; i < 20; i++) {
            float x = 36f + random.nextFloat() * 58f;
            float z = 78f + random.nextFloat() * 19f;
            g.box(x, 0f, z, x + 1f, 1f, z + 1f);
        }
        return g;
    }

    /** The moving crate (item 6) at a place. */
    static Geometry crate(float x, float z) {
        Geometry g = new Geometry();
        g.box(x - CRATE_HALF, 0f, z - CRATE_HALF, x + CRATE_HALF, 1.2f, z + CRATE_HALF);
        return g;
    }

    private static void platform(Geometry g, float x0, float x1, float degrees) {
        g.box(x0, 0f, 10f, x1, 3f, 30f);
        g.rampZ(x0, x1, 30f, 3f, 30f + 3f / tan(degrees), 0f);
    }

    private static float tan(float degrees) {
        return (float) Math.tan(Math.toRadians(degrees));
    }
}
