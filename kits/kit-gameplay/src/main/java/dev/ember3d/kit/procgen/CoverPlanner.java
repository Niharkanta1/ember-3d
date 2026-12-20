package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.ModelInstances;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Plans the ground cover of an area (F3-080): trees on a lattice of {@value #TREE_LATTICE} m, then grass on one of
 * {@value #GRASS_LATTICE} m, where each lattice point decides its kind (or none) once, so every kind is placed in one
 * scan. Seeded per area from the world seed and the same on every device; no entities are made. Trees are planned
 * first: their canopies' shade darkens the ground's colours and the grass roots under them.
 *
 * <pre>{@code
 * CoverPlanner planner = new CoverPlanner(footprints);
 * planner.start(area, rules, worldSeed, cover);
 * while (!planner.step(System.nanoTime() + budget)) { ... next frame ... }
 * }</pre>
 *
 * Grass grows where it is dry, off the path and no steeper than its kind allows; trees also keep
 * {@value #PATH_CLEAR} m from the path and {@value #GATE_CLEAR} m from the gates, and stand on one level as the scatter
 * checks want a prop to (F3-079). Not thread-safe; one planner plans one area at a time.
 */
@PublicApi
public final class CoverPlanner {

    /** The grass lattice, in metres. */
    public static final float GRASS_LATTICE = 0.4f;
    /** The tree lattice, in metres. */
    public static final float TREE_LATTICE = 1.6f;
    /** How far a tree's trunk keeps from the path, in metres beyond its radius. */
    public static final float PATH_CLEAR = 1f;
    /** How far a tree keeps from a gate, in metres beyond its radius. */
    public static final float GATE_CLEAR = 3f;
    /** How much a canopy darkens the ground at its middle. */
    public static final float SHADE = 0.35f;
    /** The furthest {@code nearWater} may reach, in metres. */
    public static final float MAX_NEAR_WATER = 8f;
    /** The largest canopy shade, in metres. */
    public static final float MAX_CANOPY = 6f;
    /** Tree lattice rows a step plans at least, and at most; between the two, until the step's deadline. */
    public static final int TREE_ROWS = 2;
    public static final int MAX_TREE_ROWS = 16;
    /** Grass lattice rows a step plans at most; fewer once the step's deadline has passed. */
    public static final int GRASS_ROWS = 24;
    /** The trunk radius of a tree whose prefab has no footprint in the footprints given, in metres. */
    public static final float DEFAULT_TRUNK = 0.3f;

    private static final int GRASS_MM = 400;
    private static final int GRASS_JITTER_MM = 150;
    private static final int TREE_MM = 1600;
    private static final int TREE_JITTER_MM = 400;
    private static final int MEADOW_CELL_MM = 14_000;
    private static final int JUNGLE_CELL_MM = 18_000;
    /** The height of a tuft at size 1 for the bounds, in metres. */
    private static final float TUFT_HEIGHT = 1.2f;
    /** A tuft's root goes this far into the ground, and a tree's, in metres. */
    private static final float SINK = 0.02f;
    private static final float TREE_SINK = 0.05f;
    private static final float WALK_SLOPE_TAN_SQUARED = AreaGround.tanSquared(AreaChecks.WALK_SLOPE);
    private static final PrefabFootprints.Footprint DEFAULT_FOOTPRINT = new PrefabFootprints.Footprint(DEFAULT_TRUNK,
            0f, 0f);

    private static final int TREES = 0;
    private static final int GRASS = 1;
    private static final int DONE = 2;

    private final PrefabFootprints footprints;
    private final Map<String, PrefabFootprints.Footprint> footprintCache = new HashMap<>();
    private float density = 1f;
    private Set<String> drawnKinds;

    private AreaGround area;
    private CoverRules rules;
    private CoverArea out;
    private long areaSeed;
    private int noiseSeed;
    private int phase = DONE;
    private int row;
    private int[] grassOrder = new int[0];
    private float[] grassChance = new float[0];
    private float[] grassTan = new float[0];
    private boolean[] grassDrawn = new boolean[0];
    private boolean anyMeadow;
    private final Color colour = new Color();
    private final Color scratch = new Color();

    /** A planner that takes trunk radii from {@code footprints}; null gives every trunk {@link #DEFAULT_TRUNK}. */
    public CoverPlanner(PrefabFootprints footprints) {
        this.footprints = footprints;
    }

    /**
     * The share of each grass kind's density that is planted, 0 to 1 (1 by default): a quality tier's setting
     * (F3-083). The kinds' choice at each point does not change, so a lower share thins the grass evenly.
     */
    public void setGrassDensity(float share) {
        if (!(share >= 0f && share <= 1f)) {
            throw new IllegalArgumentException("A grass density share is 0 to 1 (was " + share + ")");
        }
        density = share;
    }

    /** The grass kinds planted, by name; null (the default) for all. Kinds left out leave their points bare. */
    public void setGrassKinds(Set<String> kinds) {
        drawnKinds = kinds == null ? null : Set.copyOf(kinds);
    }

    /**
     * Checks that every trunk prefab the rules name has a footprint.
     *
     * @throws ProcgenException naming the file and tree of each one that does not
     */
    public void check(CoverRules rules) {
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < rules.trees().size(); i++) {
            String trunk = rules.trees().get(i).trunk();
            if (trunk != null && footprints != null) {
                try {
                    footprint(trunk);
                } catch (IllegalArgumentException e) {
                    problems.add(rules.source() + ": tree " + i + ": " + e.getMessage());
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Cover rules name trunks that cannot be placed", problems);
        }
    }

    /** Plans the whole area at once (tests, tools). */
    public void plan(AreaGround ground, CoverRules rules, long worldSeed, CoverArea out) {
        start(ground, rules, worldSeed, out);
        while (!step(Long.MAX_VALUE)) {
            // every step plans at least one row
        }
    }

    /**
     * Starts planning {@code ground}'s cover into {@code out}, emptied first. The area's heights must be filled.
     *
     * @param worldSeed the world's seed: with the area's sector and room it seeds the area, and alone it seeds the
     *     meadow and jungle noise, which runs on across areas
     */
    public void start(AreaGround ground, CoverRules rules, long worldSeed, CoverArea out) {
        this.area = Objects.requireNonNull(ground, "ground");
        this.rules = Objects.requireNonNull(rules, "rules");
        this.out = Objects.requireNonNull(out, "out");
        AreaPlan plan = ground.plan();
        long s = SectorGenerator.sectorSeed(worldSeed, plan.sectorX(), plan.sectorZ(), SectorGenerator.VERSION);
        areaSeed = SectorGenerator.mix(s ^ SectorGenerator.mix(0xC0FE12L + plan.room() * 0x9E3779B97F4A7C15L));
        noiseSeed = (int) (SectorGenerator.mix(worldSeed ^ 0x6A09E667F3BCC909L) >>> 32);
        int kinds = rules.grass().size();
        out.reset(ground.samplesX(), ground.samplesZ(), kinds);
        out.originY = plan.hubHeightMm() / 1000f;
        if (grassOrder.length < kinds) {
            grassOrder = new int[kinds];
            grassChance = new float[kinds];
            grassTan = new float[kinds];
            grassDrawn = new boolean[kinds];
        }
        int n = 0;
        anyMeadow = false;
        for (int pass = 0; pass < 2; pass++) {
            for (int k = 0; k < kinds; k++) {
                CoverRules.Grass g = rules.grass().get(k);
                if (g.meadowOnly() == (pass == 0)) {
                    grassOrder[n++] = k;
                }
            }
        }
        for (int k = 0; k < kinds; k++) {
            CoverRules.Grass g = rules.grass().get(k);
            grassChance[k] = g.density() / CoverRules.MAX_DENSITY;
            grassTan[k] = AreaGround.tanSquared(g.slope());
            grassDrawn[k] = drawnKinds == null || drawnKinds.contains(g.kind());
            anyMeadow |= g.meadowOnly();
            ModelInstances m = out.grass(k);
            m.model = g.model();
            m.material = g.material();
        }
        phase = rules.trees().isEmpty() ? GRASS : TREES;
        row = 0;
    }

    /**
     * Plans until {@code deadline} ({@link System#nanoTime}): rows of trees (at least {@link #TREE_ROWS}, at most
     * {@link #MAX_TREE_ROWS}), or rows of grass (at least one, at most {@link #GRASS_ROWS}). True once the area is planned. The plan does not
     * depend on where the deadlines fall.
     */
    public boolean step(long deadline) {
        if (phase == TREES) {
            int rows = treeRows();
            int least = Math.min(rows, row + TREE_ROWS);
            int last = Math.min(rows, row + MAX_TREE_ROWS);
            while (row < least || row < last && System.nanoTime() < deadline) {
                treeRow(row++);
            }
            if (row >= rows) {
                phase = rules.grass().isEmpty() ? DONE : GRASS;
                row = 0;
            }
        } else if (phase == GRASS) {
            int rows = grassRows();
            int last = Math.min(rows, row + GRASS_ROWS);
            do {
                grassRow(row++);
            } while (row < last && System.nanoTime() < deadline);
            if (row >= rows) {
                for (int k = 0; k < rules.grass().size(); k++) {
                    out.grass(k).changed();
                }
                phase = DONE;
            }
        }
        return phase == DONE;
    }

    /** Whether the last area started is planned. */
    public boolean done() {
        return phase == DONE;
    }

    // ---- trees ----

    private int widthMm() {
        return (area.samplesX() - 1) * GroundRule.SAMPLE_MM;
    }

    private int depthMm() {
        return (area.samplesZ() - 1) * GroundRule.SAMPLE_MM;
    }

    private int treeRows() {
        return depthMm() / TREE_MM;
    }

    private int grassRows() {
        return depthMm() / GRASS_MM;
    }

    private void treeRow(int tz) {
        int columns = widthMm() / TREE_MM;
        for (int tx = 0; tx < columns; tx++) {
            long h = point(1, tx, tz);
            int xMm = tx * TREE_MM + TREE_MM / 2 + jitter(h, 0, TREE_JITTER_MM);
            int zMm = tz * TREE_MM + TREE_MM / 2 + jitter(h, 16, TREE_JITTER_MM);
            tree(xMm, zMm, h);
        }
    }

    private void tree(int xMm, int zMm, long h) {
        float x = xMm / 1000f;
        float z = zMm / 1000f;
        int sx = sample(x, area.samplesX());
        int sz = sample(z, area.samplesZ());
        if (area.underWater(sx, sz) || area.onPath(sx, sz) || area.inPlace(sx, sz)) {
            return;
        }
        float jungle = -1f;
        float water = -1f;
        List<CoverRules.Tree> kinds = rules.trees();
        for (int k = 0; k < kinds.size(); k++) {
            CoverRules.Tree t = kinds.get(k);
            float tan = AreaGround.tanSquared(Math.min(t.slope(), AreaChecks.WALK_SLOPE));
            if (area.steeper(sx, sz, tan)) {
                continue;
            }
            if (t.jungle() >= 0f) {
                if (jungle < 0f) {
                    jungle = noise(xMm, zMm, JUNGLE_CELL_MM, 1);
                }
                if (jungle < t.jungle()) {
                    continue;
                }
            }
            if (t.nearWater() > 0f) {
                if (water < 0f) {
                    water = waterDistance(sx, sz);
                }
                if (water > t.nearWater()) {
                    continue;
                }
            }
            // the first kind that may grow here decides the point
            float chance = (TREE_LATTICE / t.spacing()) * (TREE_LATTICE / t.spacing());
            long r = SectorGenerator.mix(h + 0x51ED2701L * (k + 1));
            if (unit(r, 0) >= chance) {
                return;
            }
            float radius = t.trunk() == null ? 0f : trunk(t.trunk()).radius();
            float footing = Math.max(radius, DEFAULT_TRUNK);
            if (!fits(x, z, footing, tan)) {
                return;
            }
            place(k, t, x, z, radius, r);
            return;
        }
    }

    /** Whether a trunk of radius {@code r} may stand at local (x, z): margins, footing, path, gates, other trunks. */
    private boolean fits(float x, float z, float r, float tanSquared) {
        float width = widthMm() / 1000f;
        float depth = depthMm() / 1000f;
        float margin = r + GroundRule.SAMPLE_SPACING;
        if (x < margin || z < margin || x > width - margin || z > depth - margin) {
            return false;
        }
        float reach = r + PATH_CLEAR;
        int x0 = Math.max(0, (int) Math.floor((x - reach) / GroundRule.SAMPLE_SPACING));
        int x1 = Math.min(area.samplesX() - 1, (int) Math.ceil((x + reach) / GroundRule.SAMPLE_SPACING));
        int z0 = Math.max(0, (int) Math.floor((z - reach) / GroundRule.SAMPLE_SPACING));
        int z1 = Math.min(area.samplesZ() - 1, (int) Math.ceil((z + reach) / GroundRule.SAMPLE_SPACING));
        for (int sz = z0; sz <= z1; sz++) {
            for (int sx = x0; sx <= x1; sx++) {
                if (area.onPath(sx, sz) || area.inPlace(sx, sz)) {
                    return false;
                }
            }
        }
        // the footprint: as AreaChecks' prop on one level, and as the scatterer's footing (F3-079)
        int f0 = Math.max(0, (int) Math.floor((x - r) / GroundRule.SAMPLE_SPACING));
        int f1 = Math.min(area.samplesX() - 1, (int) Math.ceil((x + r) / GroundRule.SAMPLE_SPACING));
        int g0 = Math.max(0, (int) Math.floor((z - r) / GroundRule.SAMPLE_SPACING));
        int g1 = Math.min(area.samplesZ() - 1, (int) Math.ceil((z + r) / GroundRule.SAMPLE_SPACING));
        for (int sz = g0; sz <= g1; sz++) {
            for (int sx = f0; sx <= f1; sx++) {
                if (area.underWater(sx, sz) || area.steeper(sx, sz, tanSquared)
                        || area.steeper(sx, sz, WALK_SLOPE_TAN_SQUARED)) {
                    return false;
                }
                float hh = area.height(sx, sz);
                if (sx < f1 && Math.abs(area.height(sx + 1, sz) - hh) > AreaChecks.MAX_STEP
                        || sz < g1 && Math.abs(area.height(sx, sz + 1) - hh) > AreaChecks.MAX_STEP) {
                    return false;
                }
            }
        }
        AreaPlan plan = area.plan();
        long wx = (long) plan.minSampleX() * GroundRule.SAMPLE_MM + Math.round(x * 1000f);
        long wz = (long) plan.minSampleZ() * GroundRule.SAMPLE_MM + Math.round(z * 1000f);
        long clear = Math.round((GATE_CLEAR + r) * 1000f);
        for (AreaPlan.Gate g : plan.gates()) {
            long dx = g.xMm() - wx;
            long dz = g.zMm() - wz;
            if (dx * dx + dz * dz < clear * clear) {
                return false;
            }
        }
        float worldX = area.minX() + x;
        float worldZ = area.minZ() + z;
        for (int i = out.trees.size - 1; i >= 0; i--) {
            CoverTree t = out.trees.get(i);
            if (t.z() < worldZ - 2f * TREE_LATTICE - 2f * MAX_TRUNK) {
                break;   // trees are planned row by row: none further back can be close
            }
            float dx = t.x() - worldX;
            float dz = t.z() - worldZ;
            float need = t.radius() + r;
            if (dx * dx + dz * dz < need * need) {
                return false;
            }
        }
        return true;
    }

    /** The widest trunk the overlap test looks back for, in metres. */
    private static final float MAX_TRUNK = 1f;

    private void place(int k, CoverRules.Tree t, float x, float z, float radius, long r) {
        float footing = Math.max(radius, DEFAULT_TRUNK);
        float ground = Math.min(Math.min(area.heightAtLocal(x - footing, z - footing),
                area.heightAtLocal(x + footing, z - footing)), Math.min(area.heightAtLocal(x - footing, z + footing),
                area.heightAtLocal(x + footing, z + footing)));
        float lift = t.trunk() == null ? 0f : trunk(t.trunk()).lift();
        float yaw = (int) ((r >>> 20) % 360);
        float scale = t.scaleMin() + (t.scaleMax() - t.scaleMin()) * unit(r, 40);
        AreaPlan plan = area.plan();
        long wxMm = (long) plan.minSampleX() * GroundRule.SAMPLE_MM + Math.round(x * 1000f);
        long wzMm = (long) plan.minSampleZ() * GroundRule.SAMPLE_MM + Math.round(z * 1000f);
        int yMm = Math.round((ground - TREE_SINK) * 1000f);
        int trunkMm = Math.round((ground + Scatterer.LIFT + lift) * 1000f);
        out.trees.add(new CoverTree(k, t.model(), t.material(), t.trunk(), wxMm / 1000f, yMm / 1000f,
                trunkMm / 1000f, wzMm / 1000f, yaw, scale, radius, out.trees.size));
        if (t.canopy() > 0f) {
            shade(x, z, t.canopy() * scale);
        }
    }

    /** Stamps a canopy's shade on the samples under it: full at the trunk, none at {@code radius}. */
    private void shade(float x, float z, float radius) {
        int w = area.samplesX();
        int x0 = Math.max(0, (int) Math.floor((x - radius) / GroundRule.SAMPLE_SPACING));
        int x1 = Math.min(w - 1, (int) Math.ceil((x + radius) / GroundRule.SAMPLE_SPACING));
        int z0 = Math.max(0, (int) Math.floor((z - radius) / GroundRule.SAMPLE_SPACING));
        int z1 = Math.min(area.samplesZ() - 1, (int) Math.ceil((z + radius) / GroundRule.SAMPLE_SPACING));
        float r2 = radius * radius;
        byte[] shade = out.shade;
        for (int sz = z0; sz <= z1; sz++) {
            float dz = sz * GroundRule.SAMPLE_SPACING - z;
            for (int sx = x0; sx <= x1; sx++) {
                float dx = sx * GroundRule.SAMPLE_SPACING - x;
                float d2 = dx * dx + dz * dz;
                if (d2 < r2) {
                    float t = 1f - d2 / r2;
                    int v = Math.round(t * t * (3f - 2f * t) * 255f);
                    int i = sz * w + sx;
                    if (v > (shade[i] & 255)) {
                        shade[i] = (byte) v;
                    }
                }
            }
        }
    }

    /** The distance to the nearest sample under water within {@link #MAX_NEAR_WATER}, in metres, every metre. */
    private float waterDistance(int sx, int sz) {
        int reach = Math.round(MAX_NEAR_WATER / GroundRule.SAMPLE_SPACING);
        int best = Integer.MAX_VALUE;
        for (int dz = -reach; dz <= reach; dz += 2) {
            int z = sz + dz;
            if (z < 0 || z >= area.samplesZ()) {
                continue;
            }
            for (int dx = -reach; dx <= reach; dx += 2) {
                int x = sx + dx;
                if (x >= 0 && x < area.samplesX() && area.underWater(x, z)) {
                    best = Math.min(best, dx * dx + dz * dz);
                }
            }
        }
        return best == Integer.MAX_VALUE ? Float.MAX_VALUE
                : (float) Math.sqrt(best) * GroundRule.SAMPLE_SPACING;
    }

    // ---- grass ----

    private void grassRow(int gz) {
        int columns = widthMm() / GRASS_MM;
        int kinds = rules.grass().size();
        for (int gx = 0; gx < columns; gx++) {
            long h = point(2, gx, gz);
            // on whole centimetres, as the record keeps them, so the ground tested is the ground under the record
            int xMm = (gx * GRASS_MM + GRASS_MM / 2 + jitter(h, 0, GRASS_JITTER_MM) + 5) / 10 * 10;
            int zMm = (gz * GRASS_MM + GRASS_MM / 2 + jitter(h, 16, GRASS_JITTER_MM) + 5) / 10 * 10;
            float x = xMm / 1000f;
            float z = zMm / 1000f;
            int sx = sample(x, area.samplesX());
            int sz = sample(z, area.samplesZ());
            if (area.underWater(sx, sz) || area.onPath(sx, sz) || area.inPlace(sx, sz)) {
                continue;
            }
            float meadow = anyMeadow ? noise(xMm, zMm, MEADOW_CELL_MM, 2) : 0f;
            float u = unit(h, 32);
            float sum = 0f;
            int chosen = -1;
            for (int i = 0; i < kinds; i++) {
                int k = grassOrder[i];
                CoverRules.Grass g = rules.grass().get(k);
                if (g.meadowOnly() && meadow < g.meadow() || area.steeper(sx, sz, grassTan[k])) {
                    continue;
                }
                sum += grassChance[k];
                if (u < sum) {
                    chosen = k;
                    break;
                }
            }
            if (chosen < 0 || !grassDrawn[chosen] || unit(h, 48) >= density) {
                continue;
            }
            tuft(chosen, rules.grass().get(chosen), x, z, sx, sz, SectorGenerator.mix(h ^ 0x7F4A7C15L));
        }
    }

    private void tuft(int k, CoverRules.Grass g, float x, float z, int sx, int sz, long r) {
        float y = area.heightAtLocal(x, z) - SINK - out.originY;
        if (Math.abs(y) > InstanceRecord.MAX_UP) {
            return;   // a tuft this far above or below the hub cannot be packed; never on the ground rules' heights
        }
        float size = g.sizeMin() + (g.sizeMax() - g.sizeMin()) * unit(r, 0);
        float turn = (r >>> 16 & 255) * (360f / 256f);
        int tint = g.tint((int) ((r >>> 24 & 0xFFFF) % g.tintCount()));
        float sway = 0.6f + 0.4f * unit(r, 40);
        ModelInstances m = out.grass(k);
        int n = m.count();
        ByteBuffer b = m.records(n + 1);
        InstanceRecord.put(b, n, x, y, z, size, turn, tint, sway);
        GroundBuilder.groundColour(area, sx, sz, colour, scratch);
        float dark = 1f - SHADE * out.shade(sx, sz);
        InstanceRecord.putRoot(b, n, colour.r * dark, colour.g * dark, colour.b * dark);
        m.bounds.ext(x, y, z);
        m.bounds.ext(x, y + TUFT_HEIGHT * size, z);
    }

    // ---- numbers ----

    private long point(int layer, int ix, int iz) {
        return SectorGenerator.mix(areaSeed ^ layer * 0xD1B54A32D192ED03L ^ ix * 0x9E3779B97F4A7C15L
                ^ iz * 0xC2B2AE3D27D4EB4FL);
    }

    /** -max to max millimetres from 16 bits of {@code h} at {@code shift}. */
    private static int jitter(long h, int shift, int max) {
        int bits = (int) (h >>> shift & 0xFFFF);
        return (int) ((long) bits * (2 * max + 1) >>> 16) - max;
    }

    /** 0 (inclusive) to 1 (exclusive) from 16 bits of {@code h} at {@code shift}. */
    private static float unit(long h, int shift) {
        return (h >>> shift & 0xFFFF) / 65536f;
    }

    /** Value noise of two octaves on a world lattice of {@code cell} mm, 0 to 1, the same in every area. */
    private float noise(int localXMm, int localZMm, int cell, int salt) {
        AreaPlan plan = area.plan();
        long x = (long) plan.minSampleX() * GroundRule.SAMPLE_MM + localXMm;
        long z = (long) plan.minSampleZ() * GroundRule.SAMPLE_MM + localZMm;
        int a = valueNoise(x, z, cell, salt);
        int b = valueNoise(x, z, cell / 2, salt + 16);
        return (a * 3 + b) / (4f * GroundRule.ONE);
    }

    /** 0 to 65536 at world (x, z) mm. */
    private int valueNoise(long x, long z, int cell, int salt) {
        long ix = Math.floorDiv(x, cell);
        long iz = Math.floorDiv(z, cell);
        int fx = GroundRule.smooth((int) ((x - ix * cell) * GroundRule.ONE / cell));
        int fz = GroundRule.smooth((int) ((z - iz * cell) * GroundRule.ONE / cell));
        int a = corner(ix, iz, salt);
        int b = corner(ix + 1, iz, salt);
        int c = corner(ix, iz + 1, salt);
        int d = corner(ix + 1, iz + 1, salt);
        int top = a + (int) ((long) (b - a) * fx >> 16);
        int bottom = c + (int) ((long) (d - c) * fx >> 16);
        return top + (int) ((long) (bottom - top) * fz >> 16);
    }

    private int corner(long ix, long iz, int salt) {
        int h = noiseSeed * 0x27d4eb2d ^ (int) ix * 0x165667b1 ^ (int) iz * 0x9e3779b1 ^ salt * 0x85ebca6b;
        h ^= h >>> 15;
        h *= 0x2c1b3c6d;
        h ^= h >>> 12;
        h *= 0x297a2d39;
        h ^= h >>> 15;
        return h & 0xffff;
    }

    private static int sample(float local, int samples) {
        return Math.max(0, Math.min(samples - 1, Math.round(local / GroundRule.SAMPLE_SPACING)));
    }

    private PrefabFootprints.Footprint trunk(String prefab) {
        if (footprints == null) {
            return DEFAULT_FOOTPRINT;
        }
        return footprint(prefab);
    }

    private PrefabFootprints.Footprint footprint(String prefab) {
        PrefabFootprints.Footprint f = footprintCache.get(prefab);
        if (f == null) {
            f = footprints.footprint(prefab);
            footprintCache.put(prefab, f);
        }
        return f;
    }
}
