package dev.ember3d.spike.s311;

/**
 * The ground's height at a place (throwaway), from the seed and the place only, in integer arithmetic so that every
 * device gets the same millimetres: value noise on a lattice in four octaves, then terraces that make most slopes
 * gentle and the rest cliffs. A path runs along z = {@link #PATH_Z} through all areas and is smoothed, and kept
 * above {@link #WATER_LEVEL}: ground below it is under water. Copied from S3-10, with water.
 */
final class GroundHeights {

    static final int PATH_Z = 16_000;
    /** Ground below this is under water, millimetres. */
    static final int WATER_LEVEL = 2_000;
    /** Water deeper than this stops a walker, millimetres. */
    static final int DEEP = 900;
    private static final int[] CELL = {24_000, 12_000, 6_000, 3_000};
    private static final int[] AMPLITUDE = {6_000, 2_500, 900, 300};
    private static final int TERRACE = 2_500;
    private static final int BASE = 5_000;
    private static final int LOW = -3_500;
    private static final int HIGH = 15_500;
    private static final int PATH_HALF = 2_000;
    private static final int PATH_BLEND = 3_000;
    private static final int ONE = 1 << 16;

    private final int seed;

    GroundHeights(int seed) {
        this.seed = seed;
    }

    /** Millimetres up at x, z in millimetres. */
    int height(int x, int z) {
        int raw = BASE;
        for (int o = 0; o < CELL.length; o++) {
            raw += noise(x, z, CELL[o], o) * AMPLITUDE[o] >> 16;
        }
        int h = terraces(raw);
        int away = Math.abs(z - PATH_Z);
        if (away < PATH_HALF + PATH_BLEND) {
            int path = Math.max(WATER_LEVEL + 500, BASE + (noise(x, PATH_Z, CELL[0], 0) * AMPLITUDE[0] >> 16));
            if (away <= PATH_HALF) {
                h = path;
            } else {
                long t = (long) (away - PATH_HALF) * ONE / PATH_BLEND;
                h = (int) (path + ((long) (h - path) * smooth((int) t) >> 16));
            }
        }
        return Math.max(LOW, Math.min(HIGH, h));
    }

    /** -65536 to 65536: where the jungle is thick (above 0) and where meadows are (below), in cells of 10 m. */
    int jungle(int x, int z) {
        return noise(x, z, 10_000, 7);
    }

    /** Most of each step of {@link #TERRACE} rises gently and the last 30% steeply: flat land and cliffs. */
    private static int terraces(int h) {
        int step = Math.floorDiv(h, TERRACE);
        int u = (int) ((long) (h - step * TERRACE) * ONE / TERRACE);
        int bend = ONE * 7 / 10;
        int v = u < bend ? (int) ((long) u * (ONE * 15 / 100) / bend)
                : ONE * 15 / 100 + (int) ((long) (u - bend) * (ONE * 85 / 100) / (ONE - bend));
        return step * TERRACE + (int) ((long) v * TERRACE >> 16);
    }

    /** -65536 to 65536 at x, z with lattice cells of {@code cell} millimetres. */
    private int noise(int x, int z, int cell, int octave) {
        int ix = Math.floorDiv(x, cell);
        int iz = Math.floorDiv(z, cell);
        int fx = smooth((int) ((long) (x - ix * cell) * ONE / cell));
        int fz = smooth((int) ((long) (z - iz * cell) * ONE / cell));
        int a = corner(ix, iz, octave);
        int b = corner(ix + 1, iz, octave);
        int c = corner(ix, iz + 1, octave);
        int d = corner(ix + 1, iz + 1, octave);
        int top = a + (int) ((long) (b - a) * fx >> 16);
        int bottom = c + (int) ((long) (d - c) * fx >> 16);
        return top + (int) ((long) (bottom - top) * fz >> 16);
    }

    /** 3t² - 2t³ for t in 0 to 65536. */
    private static int smooth(int t) {
        long t2 = (long) t * t >> 16;
        return (int) (t2 * (3L * ONE - 2L * t) >> 16);
    }

    private int corner(int ix, int iz, int octave) {
        int h = seed * 0x27d4eb2d ^ ix * 0x165667b1 ^ iz * 0x9e3779b1 ^ octave * 0x85ebca6b;
        h ^= h >>> 15;
        h *= 0x2c1b3c6d;
        h ^= h >>> 12;
        h *= 0x297a2d39;
        h ^= h >>> 15;
        return (h & 0x1ffff) - ONE;
    }
}
