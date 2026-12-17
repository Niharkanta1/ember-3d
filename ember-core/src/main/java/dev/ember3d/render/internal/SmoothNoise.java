package dev.ember3d.render.internal;

/**
 * Noise over time without sudden steps: the same moment always has the same value, at any frame rate. For flickering
 * lights and gusts of wind (F3-074).
 */
public final class SmoothNoise {

    private SmoothNoise() {
    }

    /** From 0 to 1, with a new goal at each whole {@code time}; another {@code seed} is another noise. */
    public static float at(int seed, double time) {
        long step = (long) Math.floor(time);
        float t = (float) (time - step);
        float a = random(seed, step);
        return a + (random(seed, step + 1) - a) * t * t * (3f - 2f * t);
    }

    private static float random(int seed, long step) {
        long h = step * 0x9E3779B97F4A7C15L + seed * 0xC2B2AE3D27D4EB4FL;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return (h >>> 40) / (float) (1 << 24);
    }
}
