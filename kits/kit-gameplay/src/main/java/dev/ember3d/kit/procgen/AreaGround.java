package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * One built area of generated ground (F3-078): its heights every {@link GroundRule#SAMPLE_SPACING} metres, local
 * sample (0, 0) at the area's -X, -Z corner. Valid while its area is loaded; the builder reuses it afterwards. Hands
 * out values, not its arrays.
 */
@PublicApi
public final class AreaGround {

    private final int samplesX;
    private final int samplesZ;
    private final int[] millimetres;
    private final float[] metres;
    private final boolean[] path;
    private final boolean[] place;
    private AreaPlan plan;
    private int attempt;
    private int generation;
    /** {@link Ground#versionAt}. */
    int version;

    AreaGround(int samplesX, int samplesZ) {
        this.samplesX = samplesX;
        this.samplesZ = samplesZ;
        this.millimetres = new int[samplesX * samplesZ];
        this.metres = new float[samplesX * samplesZ];
        this.path = new boolean[samplesX * samplesZ];
        this.place = new boolean[samplesX * samplesZ];
    }

    /**
     * The whole ground of {@code plan} made at once, outside a builder: for tools and checks, such as a place's sample
     * ground in the map editor (F3-090). Allocates.
     */
    public static AreaGround of(GroundRule rule, AreaPlan plan) {
        AreaGround out = new AreaGround(plan.samplesX(), plan.samplesZ());
        out.reset(plan);
        out.fill(rule, 0, plan.samplesZ());
        return out;
    }

    /** Takes a new plan of the same size; the heights are filled by {@link #fill}. */
    void reset(AreaPlan plan) {
        if (plan.samplesX() != samplesX || plan.samplesZ() != samplesZ) {
            throw new IllegalArgumentException(plan.name() + " has " + plan.samplesX() + " x " + plan.samplesZ()
                    + " samples, this ground " + samplesX + " x " + samplesZ);
        }
        this.plan = plan;
        this.attempt = 0;
        generation++;
    }

    /**
     * Which attempt of the area's scattering stands (F3-079): 0 unless the checks failed and it was scattered again
     * with the next number. Part of the area's identity for saving.
     */
    public int attempt() {
        return attempt;
    }

    void setAttempt(int attempt) {
        this.attempt = attempt;
    }

    /** Changes with every new plan; tells reused grounds apart. */
    int generation() {
        return generation;
    }

    /** Fills rows {@code fromRow} to {@code toRow} (exclusive) from the rule. */
    void fill(GroundRule rule, int fromRow, int toRow) {
        for (int z = fromRow; z < toRow; z++) {
            for (int x = 0; x < samplesX; x++) {
                long v = rule.sample(plan, plan.minSampleX() + x, plan.minSampleZ() + z);
                int i = z * samplesX + x;
                millimetres[i] = (int) v;
                metres[i] = (int) v / 1000f;
                path[i] = (v >>> 32) >= GroundRule.ONE / 2;
                place[i] = GroundRule.inPlace(plan, plan.minSampleX() + x, plan.minSampleZ() + z);
            }
        }
    }

    public AreaPlan plan() {
        return plan;
    }

    public int samplesX() {
        return samplesX;
    }

    public int samplesZ() {
        return samplesZ;
    }

    /** The world X of local sample 0, in metres. */
    public float minX() {
        return plan.minX();
    }

    /** The world Z of local sample 0, in metres. */
    public float minZ() {
        return plan.minZ();
    }

    /** The height of local sample (sx, sz) in metres. */
    public float height(int sx, int sz) {
        return metres[index(sx, sz)];
    }

    /** The height of local sample (sx, sz) in whole millimetres, as the rule gave it. */
    public int heightMm(int sx, int sz) {
        return millimetres[index(sx, sz)];
    }

    /** The ground's slope at local sample (sx, sz) in degrees, from its neighbours (one-sided at the edges). */
    public float slopeDegrees(int sx, int sz) {
        index(sx, sz);
        float gx = gradient(sx, sz, 1, 0);
        float gz = gradient(sx, sz, 0, 1);
        return (float) Math.toDegrees(StrictMath.atan(Math.sqrt(gx * gx + gz * gz)));   // the same on every device
    }

    /**
     * Whether the ground at local sample (sx, sz) is steeper than the slope whose tangent squared is
     * {@code tanSquared} ({@link #tanSquared}): the same test as {@link #slopeDegrees} without its arc tangent.
     */
    boolean steeper(int sx, int sz, float tanSquared) {
        float gx = gradient(sx, sz, 1, 0);
        float gz = gradient(sx, sz, 0, 1);
        return gx * gx + gz * gz > tanSquared;
    }

    /** The tangent squared of {@code degrees}, for {@link #steeper}; 90 and more is never exceeded. */
    static float tanSquared(float degrees) {
        if (degrees >= 90f) {
            return Float.MAX_VALUE;
        }
        double t = StrictMath.tan(StrictMath.toRadians(degrees));
        return (float) (t * t);
    }

    /** Whether local sample (sx, sz) lies on a path or a gate's pad. */
    public boolean onPath(int sx, int sz) {
        return path[index(sx, sz)];
    }

    /**
     * Whether local sample (sx, sz) lies in the footprint of the area's hand-made place (F3-090): scattering and cover
     * leave it free.
     */
    public boolean inPlace(int sx, int sz) {
        return place[index(sx, sz)];
    }

    /** Whether local sample (sx, sz) lies below the theme's water level. */
    public boolean underWater(int sx, int sz) {
        return metres[index(sx, sz)] < plan.theme().waterLevel();
    }

    /** Copies a block of {@code size} x {@code size} heights in metres from local sample (sx, sz), x fastest. */
    public void copyHeights(int sx, int sz, int size, float[] out) {
        index(sx, sz);
        index(sx + size - 1, sz + size - 1);
        for (int z = 0; z < size; z++) {
            System.arraycopy(metres, (sz + z) * samplesX + sx, out, z * size, size);
        }
    }

    /**
     * The height in metres at local (x, z) metres from the area's -X, -Z corner, on the ground's triangles (the
     * diagonal from (x, z) to (x + 1, z + 1) of each sample square); clamped to the area.
     */
    public float heightAtLocal(float x, float z) {
        float fx = x / GroundRule.SAMPLE_SPACING;
        float fz = z / GroundRule.SAMPLE_SPACING;
        int cx = Math.max(0, Math.min(samplesX - 2, (int) Math.floor(fx)));
        int cz = Math.max(0, Math.min(samplesZ - 2, (int) Math.floor(fz)));
        float u = Math.max(0f, Math.min(1f, fx - cx));
        float v = Math.max(0f, Math.min(1f, fz - cz));
        int i = cz * samplesX + cx;
        float h00 = metres[i];
        float h10 = metres[i + 1];
        float h01 = metres[i + samplesX];
        float h11 = metres[i + samplesX + 1];
        return u >= v ? h00 + (h10 - h00) * u + (h11 - h10) * v : h00 + (h01 - h00) * v + (h11 - h01) * u;
    }

    /** The rise per metre along (dx, dz), one of the axes. */
    float gradient(int sx, int sz, int dx, int dz) {
        int x0 = Math.max(0, sx - dx);
        int z0 = Math.max(0, sz - dz);
        int x1 = Math.min(samplesX - 1, sx + dx);
        int z1 = Math.min(samplesZ - 1, sz + dz);
        int steps = (x1 - x0) + (z1 - z0);
        return (metres[z1 * samplesX + x1] - metres[z0 * samplesX + x0]) / (steps * GroundRule.SAMPLE_SPACING);
    }

    /** The height in metres of local sample index i, unchecked. */
    float heightAt(int i) {
        return metres[i];
    }

    private int index(int sx, int sz) {
        if (sx < 0 || sz < 0 || sx >= samplesX || sz >= samplesZ) {
            throw new IndexOutOfBoundsException("sample " + sx + ", " + sz + " of " + samplesX + " x " + samplesZ);
        }
        return sz * samplesX + sx;
    }
}
