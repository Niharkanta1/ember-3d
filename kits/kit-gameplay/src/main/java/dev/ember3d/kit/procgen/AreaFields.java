package dev.ember3d.kit.procgen;

/**
 * Distances in metres from every sample of an area to its nearest cliff, water, gate and path sample (F3-079), for the
 * scatter rules' {@code near} and {@code away}. Two passes of a chamfer over the samples (steps of 0.5 m and 0.71 m),
 * within 4% of the straight distance. Made a row at a time until a deadline, so that a large area takes several steps;
 * the result does not depend on how the rows are split. Reused for every area.
 */
final class AreaFields {

    /** Ground steeper than this is cliff, in degrees. */
    static final float CLIFF_DEGREES = 60f;
    static final float CLIFF_TAN_SQUARED = AreaGround.tanSquared(CLIFF_DEGREES);
    static final int KINDS = 4;
    static final int CLIFF = 0;
    static final int WATER = 1;
    static final int GATE = 2;
    static final int PATH = 3;

    private static final float FAR = 1e9f;
    private static final float STRAIGHT = GroundRule.SAMPLE_SPACING;
    private static final float DIAGONAL = GroundRule.SAMPLE_SPACING * 1.41421356f;
    private static final int SEED = 0;
    private static final int FORWARD = 1;
    private static final int BACKWARD = 2;

    private final float[][] fields = new float[KINDS][];
    private AreaGround area;
    private int generation = -1;
    private int kind;
    private int pass;
    private int row;

    /** Starts over if {@code ground} is not the area the fields were made for. */
    void use(AreaGround ground) {
        if (ground == area && ground.generation() == generation) {
            return;
        }
        area = ground;
        generation = ground.generation();
        kind = 0;
        pass = SEED;
        row = 0;
        int n = ground.samplesX() * ground.samplesZ();
        for (int k = 0; k < KINDS; k++) {
            if (fields[k] == null || fields[k].length < n) {
                fields[k] = new float[n];
            }
        }
    }

    /** The area taken last. */
    AreaGround area() {
        return area;
    }

    /**
     * Makes rows of the missing fields until {@code deadline} ({@link System#nanoTime}), at least one row; true once
     * all are made.
     */
    boolean makeNext(long deadline) {
        while (kind < KINDS) {
            row();
            if (System.nanoTime() >= deadline) {
                break;
            }
        }
        return kind >= KINDS;
    }

    /** Makes every missing field. */
    void makeAll() {
        makeNext(Long.MAX_VALUE);
    }

    /** The distance of kind {@code kind} at the sample nearest local (x, z) metres. */
    float at(int kind, float x, float z) {
        return fields[kind][nearest(x, z)];
    }

    /** The distance of kind {@code kind} at local sample (sx, sz), clamped to the area. */
    float atSample(int kind, int sx, int sz) {
        int w = area.samplesX();
        sx = Math.max(0, Math.min(w - 1, sx));
        sz = Math.max(0, Math.min(area.samplesZ() - 1, sz));
        return fields[kind][sz * w + sx];
    }

    private int nearest(float x, float z) {
        int sx = Math.round(x / GroundRule.SAMPLE_SPACING);
        int sz = Math.round(z / GroundRule.SAMPLE_SPACING);
        int w = area.samplesX();
        sx = Math.max(0, Math.min(w - 1, sx));
        sz = Math.max(0, Math.min(area.samplesZ() - 1, sz));
        return sz * w + sx;
    }

    /** One row of the current pass, then on to the next row, pass or field. */
    private void row() {
        int d = area.samplesZ();
        switch (pass) {
            case SEED -> seedRow(row);
            case FORWARD -> forwardRow(row);
            default -> backwardRow(d - 1 - row);
        }
        row++;
        if (row < d) {
            return;
        }
        if (pass == SEED && kind == GATE) {
            gates();
        }
        row = 0;
        pass++;
        if (pass > BACKWARD) {
            pass = SEED;
            kind++;
        }
    }

    private void seedRow(int z) {
        int w = area.samplesX();
        float[] f = fields[kind];
        for (int x = 0; x < w; x++) {
            boolean seed = switch (kind) {
                case CLIFF -> area.steeper(x, z, CLIFF_TAN_SQUARED);
                case WATER -> area.underWater(x, z);
                case PATH -> area.onPath(x, z);
                default -> false;
            };
            f[z * w + x] = seed ? 0f : FAR;
        }
    }

    private void gates() {
        int w = area.samplesX();
        int d = area.samplesZ();
        AreaPlan plan = area.plan();
        for (AreaPlan.Gate g : plan.gates()) {
            int sx = Math.floorDiv(g.xMm(), GroundRule.SAMPLE_MM) - plan.minSampleX();
            int sz = Math.floorDiv(g.zMm(), GroundRule.SAMPLE_MM) - plan.minSampleZ();
            sx = Math.max(0, Math.min(w - 1, sx));
            sz = Math.max(0, Math.min(d - 1, sz));
            fields[GATE][sz * w + sx] = 0f;
        }
    }

    private void forwardRow(int z) {
        int w = area.samplesX();
        float[] f = fields[kind];
        for (int x = 0; x < w; x++) {
            int i = z * w + x;
            float v = f[i];
            if (x > 0) {
                v = Math.min(v, f[i - 1] + STRAIGHT);
            }
            if (z > 0) {
                v = Math.min(v, f[i - w] + STRAIGHT);
                if (x > 0) {
                    v = Math.min(v, f[i - w - 1] + DIAGONAL);
                }
                if (x < w - 1) {
                    v = Math.min(v, f[i - w + 1] + DIAGONAL);
                }
            }
            f[i] = v;
        }
    }

    private void backwardRow(int z) {
        int w = area.samplesX();
        int d = area.samplesZ();
        float[] f = fields[kind];
        for (int x = w - 1; x >= 0; x--) {
            int i = z * w + x;
            float v = f[i];
            if (x < w - 1) {
                v = Math.min(v, f[i + 1] + STRAIGHT);
            }
            if (z < d - 1) {
                v = Math.min(v, f[i + w] + STRAIGHT);
                if (x < w - 1) {
                    v = Math.min(v, f[i + w + 1] + DIAGONAL);
                }
                if (x > 0) {
                    v = Math.min(v, f[i + w - 1] + DIAGONAL);
                }
            }
            f[i] = v;
        }
    }
}
