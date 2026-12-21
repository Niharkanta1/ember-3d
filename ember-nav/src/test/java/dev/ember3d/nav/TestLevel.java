package dev.ember3d.nav;

/**
 * A level of 48 x 48 m around the world's origin, from -16 to 32: ramps of 20 and 50 degrees up to platforms 3 m high,
 * steps of 0.3 and 0.6 m, and a bridge 4 m over a road (F3-095, criterion 1).
 */
final class TestLevel {

    static final float MIN = -16f;
    static final float MAX = 32f;

    private TestLevel() {
    }

    static NavInput build() {
        NavInput in = new NavInput();
        for (int z = 0; z < 6; z++) {
            for (int x = 0; x < 6; x++) {
                floor(in, MIN + x * 8f, 0f, MIN + z * 8f, MIN + x * 8f + 8f, MIN + z * 8f + 8f);
            }
        }
        platform(in, -14f, -8f, 20f);
        platform(in, -4f, 2f, 50f);
        box(in, 6f, 0f, -12f, 12f, 0.3f, -6f);
        box(in, 16f, 0f, -12f, 22f, 0.6f, -6f);
        // The bridge: a deck along X from 2 to 14 at z 14 to 20, with ramps of 20 degrees at both ends.
        float ramp = 4f / tan(20f);
        box(in, 2f, 3.7f, 14f, 14f, 4f, 20f);
        slopeX(in, 2f - ramp, 0f, 2f, 4f, 14f, 20f);
        slopeX(in, 14f, 4f, 14f + ramp, 0f, 14f, 20f);
        return in;
    }

    /** A box's top and sides, from (x0, y0, z0) to (x1, y1, z1). */
    static void box(NavInput in, float x0, float y0, float z0, float x1, float y1, float z1) {
        float[] v = {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1};
        int[] t = {4, 7, 6, 4, 6, 5, 0, 4, 5, 0, 5, 1, 1, 5, 6, 1, 6, 2, 2, 6, 7, 2, 7, 3, 3, 7, 4, 3, 4, 0};
        in.addTriangles(v, 8, t, t.length, NavAreas.GROUND);
    }

    static void floor(NavInput in, float x0, float y, float z0, float x1, float z1) {
        quad(in, new float[] {x0, y, z0, x0, y, z1, x1, y, z1, x1, y, z0}, NavAreas.GROUND);
    }

    /** Four corners, counter-clockwise seen from above. */
    static void quad(NavInput in, float[] corners, int area) {
        in.addTriangles(corners, 4, new int[] {0, 1, 2, 0, 2, 3}, 6, area);
    }

    private static void platform(NavInput in, float x0, float x1, float degrees) {
        float foot = -4f + 3f / tan(degrees);
        box(in, x0, 0f, -14f, x1, 3f, -4f);
        quad(in, new float[] {x0, 3f, -4f, x0, 0f, foot, x1, 0f, foot, x1, 3f, -4f}, NavAreas.GROUND);
    }

    private static void slopeX(NavInput in, float x0, float y0, float x1, float y1, float z0, float z1) {
        quad(in, new float[] {x0, y0, z0, x0, y0, z1, x1, y1, z1, x1, y1, z0}, NavAreas.GROUND);
    }

    static float tan(float degrees) {
        return (float) Math.tan(Math.toRadians(degrees));
    }
}
