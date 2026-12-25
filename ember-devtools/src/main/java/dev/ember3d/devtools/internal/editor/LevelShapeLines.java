package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.MathUtils;

/** Outlines of x, z pairs, for walls along them (F3-170). */
final class LevelShapeLines {

    private LevelShapeLines() {
    }

    /** Seen from above. */
    static float[] counterClockwise(float[] line) {
        double area = 0;
        for (int i = 0; i < line.length; i += 2) {
            int j = (i + 2) % line.length;
            area += (double) line[i + 1] * line[j] - (double) line[i] * line[j + 1];
        }
        if (area >= 0) {
            return line.clone();
        }
        float[] out = new float[line.length];
        for (int i = 0; i < line.length; i += 2) {
            out[i] = line[line.length - 2 - i];
            out[i + 1] = line[line.length - 1 - i];
        }
        return out;
    }

    /**
     * How much farther than a corner a wall outside the outline goes, so that no gap is left there.
     *
     * @param begins whether the wall begins at the corner; at a right angle only the one that ends there goes on
     */
    static float reach(float[] line, int corner, float thickness, boolean begins) {
        int n = line.length / 2;
        int before = (corner + n - 1) % n;
        int after = (corner + 1) % n;
        float ax = line[corner * 2] - line[before * 2];
        float az = line[corner * 2 + 1] - line[before * 2 + 1];
        float bx = line[after * 2] - line[corner * 2];
        float bz = line[after * 2 + 1] - line[corner * 2 + 1];
        float turning = MathUtils.atan2(az * bx - ax * bz, ax * bx + az * bz);   // above 0 where it goes round outside
        if (turning <= 0.01f) {
            return 0f;
        }
        boolean square = Math.abs(turning - MathUtils.HALF_PI) < 0.01f;
        return square ? begins ? 0f : thickness : Math.min(thickness * 3f, thickness * (float) Math.tan(turning / 2f));
    }
}
