package dev.ember3d.kit.procgen;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Plans the props and items of one area of generated ground by its theme's {@link ScatterRules} (F3-079), the same on
 * every device and in any load order. Candidates lie on a lattice of {@value #LATTICE} m, each moved up to
 * {@value #JITTER} m from the seed; each entry takes them in an order of its own and keeps those its rules allow.
 * Positions are whole millimetres; an object's bottom is set on the lowest corner of its footprint, 1 cm up.
 *
 * <p>Items stand only where the gates reach over the bare ground. Always: nothing on a path, within
 * {@value #PATH_CLEAR} m of one (props) or within {@value #GATE_CLEAR} m of a gate; nothing in water or across a step
 * of over {@value #MAX_STEP} m. Linear in candidates (about 700 a cell) times entries; makes no entities.
 * Single-threaded; reuses its arrays.
 *
 * <pre>{@code
 * Scatterer scatterer = new Scatterer(new PhysicsFootprints(prefabs));
 * scatterer.plan(area, rules, Scatterer.seed(worldSeed, area.plan(), 0), planned);
 * }</pre>
 */
@PublicApi
public final class Scatterer {

    /** The candidates' lattice, in metres. */
    public static final float LATTICE = 1.2f;
    /** How far a candidate moves from its lattice point at most, in metres. */
    public static final float JITTER = 0.4f;
    /** How far props keep from the path, beyond their own radius, in metres: its shoulder. */
    public static final float PATH_CLEAR = 2f;
    /** How far everything keeps from a gate's middle, beyond its own radius, in metres. */
    public static final float GATE_CLEAR = 3f;
    /** The highest step under a footprint, in metres. */
    public static final float MAX_STEP = 0.4f;
    /** How far above the ground's lowest corner an object's bottom is set, in metres. */
    public static final float LIFT = 0.01f;
    /** The footprint of an item, in metres. */
    public static final float ITEM_RADIUS = 0.3f;

    private static final int LATTICE_MM = 1200;
    private static final int JITTER_MM = 400;
    /** Extra room between members of one group, in metres. */
    private static final float GROUP_GAP = 0.05f;
    private static final int GROUP_TRIES = 8;
    /** Within this of a cliff, a {@code face-cliff} object faces it, in metres. */
    private static final float FACE_CLIFF_RANGE = 4f;

    private final PrefabFootprints footprints;
    private final Map<String, PrefabFootprints.Footprint> footprintCache = new HashMap<>();
    private final AreaFields fields = new AreaFields();
    private final AreaChecks reach = new AreaChecks();
    private final CheckReport groundReport = new CheckReport();

    private int[] candX = new int[0];
    private int[] candZ = new int[0];
    private int[] order = new int[0];
    private int candidates;

    private AreaGround area;
    private ScatterRules rules;
    private long seed;
    private Array<Scattered> out;
    private int nextEntry;
    /** The entry being planned: its random numbers, count, placed objects and next candidate; null between entries. */
    private RandomXS128 entryRandom;
    private int entryCount;
    private int entryPlaced;
    private int entryCursor;
    private float entryTanSquared;
    private final List<Float> spacings = new ArrayList<>();
    private final List<String> tags = new ArrayList<>();
    private int groupStart;

    public Scatterer(PrefabFootprints footprints) {
        this.footprints = Objects.requireNonNull(footprints, "footprints");
    }

    /**
     * The seed of an area's scattering: from the world seed, the area's sector ({@link SectorGenerator#sectorSeed}) and
     * room, and the attempt (0 first, one more after each failed check).
     */
    public static long seed(long worldSeed, AreaPlan plan, int attempt) {
        long s = SectorGenerator.sectorSeed(worldSeed, plan.sectorX(), plan.sectorZ(), SectorGenerator.VERSION);
        return SectorGenerator.mix(s ^ SectorGenerator.mix(0x5CA77E2L + plan.room() * 0x9E3779B97F4A7C15L + attempt));
    }

    /**
     * Checks that every prefab the rules name has a footprint.
     *
     * @throws ProcgenException naming the file and entry of each one that does not
     */
    public void check(ScatterRules rules) {
        List<String> problems = new ArrayList<>();
        for (int i = 0; i < rules.entryCount(); i++) {
            for (String prefab : rules.entry(i).prefabs()) {
                try {
                    footprint(prefab);
                } catch (IllegalArgumentException e) {
                    problems.add(rules.source() + ": entry " + i + ": " + e.getMessage());
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Scatter rules name prefabs that cannot be placed", problems);
        }
    }

    /**
     * Plans the objects of one area into {@code out} (cleared first), set at rest on {@code ground}; seeded, no
     * entities made. The area's heights must be filled.
     */
    public void plan(AreaGround ground, ScatterRules rules, long seed, Array<Scattered> out) {
        prepare(ground);
        fields.makeAll();
        checkGround(groundReport);
        begin(ground, rules, seed, out);
        planNext(Long.MAX_VALUE);
    }

    // ---- in steps, for GroundBuilder ----

    /** Takes {@code ground} for the next steps; its distance fields are made by {@link #prepareNext}. */
    void prepare(AreaGround ground) {
        fields.use(ground);
    }

    /** Makes the area's distance fields until {@code deadline} ({@link System#nanoTime}); true once all are made. */
    boolean prepareNext(long deadline) {
        return fields.makeNext(deadline);
    }

    /**
     * Checks that the gates of the area taken reach each other over the bare ground ({@link AreaChecks#checkGround})
     * and keeps what they reach: items are placed only there.
     */
    AreaChecks.Failure checkGround(CheckReport report) {
        startGroundCheck(report);
        reach.run(Long.MAX_VALUE);
        return reach.result();
    }

    /** {@link #checkGround} in parts: starts it. */
    void startGroundCheck(CheckReport report) {
        reach.start(fields.area(), null, report);
    }

    /** Runs the ground check until {@code deadline}; true once done, with its failure in {@link #groundResult()}. */
    boolean groundCheckNext(long deadline) {
        return reach.run(deadline);
    }

    AreaChecks.Failure groundResult() {
        return reach.result();
    }

    /** Starts planning; the fields must be made and the ground checked. */
    void begin(AreaGround ground, ScatterRules rules, long seed, Array<Scattered> out) {
        fields.use(ground);
        this.area = ground;
        this.rules = rules;
        this.seed = seed;
        this.out = out;
        out.clear();
        spacings.clear();
        tags.clear();
        nextEntry = 0;
        entryRandom = null;
        lattice(new RandomXS128(seed));
    }

    /**
     * Adds an object planned elsewhere, such as a tree's trunk (F3-080), after {@link #begin}: the objects planned next
     * keep clear of it, and the checks count it.
     */
    void addFixed(Scattered o) {
        out.add(o);
        spacings.add(0f);
        tags.add(null);
    }

    /**
     * Plans candidates until {@code deadline} ({@link System#nanoTime}), at least one; true once every entry is
     * planned. The plan does not depend on where the deadlines fall.
     */
    boolean planNext(long deadline) {
        while (nextEntry < rules.entryCount()) {
            ScatterEntry e = rules.entry(nextEntry);
            if (entryRandom == null) {
                startEntry(e, nextEntry);
            }
            if (!candidate(e)) {
                entryRandom = null;
                nextEntry++;
            }
            if (System.nanoTime() >= deadline) {
                break;
            }
        }
        return nextEntry >= rules.entryCount();
    }

    /** The fields of the area last taken, for the checks' debug view. */
    AreaFields fields() {
        return fields;
    }

    // ---- planning ----

    private void lattice(RandomXS128 random) {
        int widthMm = (area.samplesX() - 1) * GroundRule.SAMPLE_MM;
        int depthMm = (area.samplesZ() - 1) * GroundRule.SAMPLE_MM;
        int nx = widthMm / LATTICE_MM;
        int nz = depthMm / LATTICE_MM;
        int n = nx * nz;
        if (candX.length < n) {
            candX = new int[n];
            candZ = new int[n];
            order = new int[n];
        }
        int startX = (widthMm - (nx - 1) * LATTICE_MM) / 2;
        int startZ = (depthMm - (nz - 1) * LATTICE_MM) / 2;
        int i = 0;
        for (int z = 0; z < nz; z++) {
            for (int x = 0; x < nx; x++, i++) {
                candX[i] = startX + x * LATTICE_MM + random.nextInt(2 * JITTER_MM + 1) - JITTER_MM;
                candZ[i] = startZ + z * LATTICE_MM + random.nextInt(2 * JITTER_MM + 1) - JITTER_MM;
            }
        }
        candidates = n;
    }

    private void startEntry(ScatterEntry e, int index) {
        RandomXS128 random = new RandomXS128(SectorGenerator.mix(seed + 0x2545F4914F6CDD1DL * (index + 1)));
        int count = e.countMin() + random.nextInt(e.countMax() - e.countMin() + 1);
        if (!e.perArea()) {
            float squareMetres = (area.samplesX() - 1) * (area.samplesZ() - 1)
                    * GroundRule.SAMPLE_SPACING * GroundRule.SAMPLE_SPACING;
            count = Math.round(count * squareMetres / 100f);
        }
        for (int i = 0; i < candidates; i++) {
            order[i] = i;
        }
        for (int i = candidates - 1; i > 0; i--) {
            int j = random.nextInt(i + 1);
            int t = order[i];
            order[i] = order[j];
            order[j] = t;
        }
        entryRandom = random;
        entryCount = count;
        entryPlaced = 0;
        entryCursor = 0;
        entryTanSquared = AreaGround.tanSquared(e.slope());
    }

    /** Tries the entry's next candidate, with its group; false once the entry is done. */
    private boolean candidate(ScatterEntry e) {
        if (entryCursor >= candidates || entryPlaced >= entryCount) {
            return false;
        }
        RandomXS128 random = entryRandom;
        int k = order[entryCursor++];
        String prefab = choose(e, random);
        float radius = e.isLoot() ? ITEM_RADIUS : footprint(prefab).radius();
        if (!fits(e, candX[k], candZ[k], radius, false)) {
            return true;
        }
        groupStart = out.size;
        add(e, prefab, candX[k], candZ[k], radius, random);
        entryPlaced++;
        int size = e.groupMin() + random.nextInt(e.groupMax() - e.groupMin() + 1);
        int leaderX = candX[k];
        int leaderZ = candZ[k];
        for (int m = 1; m < size && entryPlaced < entryCount; m++) {
            String member = choose(e, random);
            float r = e.isLoot() ? ITEM_RADIUS : footprint(member).radius();
            for (int t = 0; t < GROUP_TRIES; t++) {
                int angle = random.nextInt(360);
                int least = Math.round((radius + r + GROUP_GAP) * 1000f);
                int most = Math.max(least, Math.round(e.groupSpread() * 1000f));
                int dist = least + random.nextInt(most - least + 1);
                int x = leaderX + Math.round(dist * (float) StrictMath.sin(Math.toRadians(angle)));
                int z = leaderZ + Math.round(dist * (float) StrictMath.cos(Math.toRadians(angle)));
                if (fits(e, x, z, r, true)) {
                    add(e, member, x, z, r, random);
                    entryPlaced++;
                    break;
                }
            }
        }
        return true;
    }

    private String choose(ScatterEntry e, RandomXS128 random) {
        if (e.prefabs().size() <= 1) {
            return e.prefabs().isEmpty() ? null : e.prefabs().get(0);
        }
        int total = 0;
        for (int w : e.weights()) {
            total += w;
        }
        int pick = random.nextInt(total);
        for (int i = 0; i < e.prefabs().size(); i++) {
            pick -= e.weights().get(i);
            if (pick < 0) {
                return e.prefabs().get(i);
            }
        }
        return e.prefabs().get(e.prefabs().size() - 1);
    }

    /** Whether an object of radius {@code r} may stand at local (xMm, zMm) by the entry's rules and the fixed ones. */
    private boolean fits(ScatterEntry e, int xMm, int zMm, float r, boolean member) {
        float x = xMm / 1000f;
        float z = zMm / 1000f;
        float width = (area.samplesX() - 1) * GroundRule.SAMPLE_SPACING;
        float depth = (area.samplesZ() - 1) * GroundRule.SAMPLE_SPACING;
        float margin = r + GroundRule.SAMPLE_SPACING;
        if (x < margin || z < margin || x > width - margin || z > depth - margin) {
            return false;
        }
        if (!footing(x, z, r, entryTanSquared)) {
            return false;
        }
        boolean prop = e.layer() == ScatterEntry.Layer.PROP;
        if (!prop && !reach.reached(sample(x, area.samplesX()), sample(z, area.samplesZ()))) {
            return false;
        }
        float path = fields.at(AreaFields.PATH, x, z);
        if (path < r + (prop ? PATH_CLEAR : 0f) || fields.at(AreaFields.GATE, x, z) < r + GATE_CLEAR) {
            return false;
        }
        if (!member) {
            for (Map.Entry<ScatterEntry.Near, Float> n : e.near().entrySet()) {
                if (n.getKey() == ScatterEntry.Near.DETOUR) {
                    if (path < ScatterRules.DETOUR_MIN || path > n.getValue()) {
                        return false;
                    }
                } else if (fields.at(kind(n.getKey()), x, z) > n.getValue()) {
                    return false;
                }
            }
            for (Map.Entry<String, Float> n : e.nearGroup().entrySet()) {
                if (!nearTag(n.getKey(), x, z, n.getValue())) {
                    return false;
                }
            }
        }
        for (Map.Entry<ScatterEntry.Near, Float> a : e.away().entrySet()) {
            if (fields.at(kind(a.getKey()), x, z) < a.getValue()) {
                return false;
            }
        }
        float wx = area.minX() + x;
        float wz = area.minZ() + z;
        for (int i = 0; i < out.size; i++) {
            Scattered o = out.get(i);
            float dx = o.x() - wx;
            float dz = o.z() - wz;
            boolean sameGroup = member && i >= groupStart;
            float need = sameGroup ? r + o.radius() + GROUP_GAP
                    : Math.max(r + o.radius(), Math.max(e.spacing(), spacings.get(i)));
            if (dx * dx + dz * dz < need * need) {
                return false;
            }
        }
        return true;
    }

    /** Whether the ground under a footprint is dry, no steeper than {@code tanSquared} and without a step. */
    private boolean footing(float x, float z, float r, float tanSquared) {
        int x0 = (int) Math.floor((x - r) / GroundRule.SAMPLE_SPACING);
        int x1 = (int) Math.ceil((x + r) / GroundRule.SAMPLE_SPACING);
        int z0 = (int) Math.floor((z - r) / GroundRule.SAMPLE_SPACING);
        int z1 = (int) Math.ceil((z + r) / GroundRule.SAMPLE_SPACING);
        for (int sz = z0; sz <= z1; sz++) {
            for (int sx = x0; sx <= x1; sx++) {
                if (area.onPath(sx, sz) || area.inPlace(sx, sz) || area.underWater(sx, sz)
                        || area.steeper(sx, sz, tanSquared)) {
                    return false;
                }
                float h = area.height(sx, sz);
                if (sx < x1 && Math.abs(area.height(sx + 1, sz) - h) > MAX_STEP
                        || sz < z1 && Math.abs(area.height(sx, sz + 1) - h) > MAX_STEP) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean nearTag(String tag, float x, float z, float distance) {
        float wx = area.minX() + x;
        float wz = area.minZ() + z;
        for (int i = 0; i < out.size; i++) {
            if (tag.equals(tags.get(i))) {
                float dx = out.get(i).x() - wx;
                float dz = out.get(i).z() - wz;
                if (dx * dx + dz * dz <= distance * distance) {
                    return true;
                }
            }
        }
        return false;
    }

    private void add(ScatterEntry e, String prefab, int xMm, int zMm, float r, RandomXS128 random) {
        float x = xMm / 1000f;
        float z = zMm / 1000f;
        float ground = Math.min(Math.min(area.heightAtLocal(x - r, z - r), area.heightAtLocal(x + r, z - r)),
                Math.min(area.heightAtLocal(x - r, z + r), area.heightAtLocal(x + r, z + r)));
        float lift = e.isLoot() ? 0f : footprint(prefab).lift();
        float yaw = switch (e.turn()) {
            case NONE -> 0f;
            case RANDOM -> random.nextInt(360);
            case FACE_CLIFF -> faceCliff(x, z, random);
        };
        long wx = (long) area.plan().minSampleX() * GroundRule.SAMPLE_MM + xMm;
        long wz = (long) area.plan().minSampleZ() * GroundRule.SAMPLE_MM + zMm;
        int yMm = Math.round((ground + LIFT + lift) * 1000f);
        out.add(new Scattered(prefab, e.loot(), wx / 1000f, yMm / 1000f, wz / 1000f, yaw, r, e.layer(), out.size));
        spacings.add(e.spacing());
        tags.add(e.tag());
    }

    /** The yaw, in whole degrees, that turns +Z towards the nearest cliff sample; random where none is close. */
    private float faceCliff(float x, float z, RandomXS128 random) {
        if (fields.at(AreaFields.CLIFF, x, z) > FACE_CLIFF_RANGE) {
            return random.nextInt(360);
        }
        int reach = (int) Math.ceil((FACE_CLIFF_RANGE + 1f) / GroundRule.SAMPLE_SPACING);
        int cx = Math.round(x / GroundRule.SAMPLE_SPACING);
        int cz = Math.round(z / GroundRule.SAMPLE_SPACING);
        float best = Float.MAX_VALUE;
        float dx = 0f;
        float dz = 0f;
        for (int sz = Math.max(0, cz - reach); sz <= Math.min(area.samplesZ() - 1, cz + reach); sz++) {
            for (int sx = Math.max(0, cx - reach); sx <= Math.min(area.samplesX() - 1, cx + reach); sx++) {
                if (area.steeper(sx, sz, AreaFields.CLIFF_TAN_SQUARED)) {
                    float ex = sx * GroundRule.SAMPLE_SPACING - x;
                    float ez = sz * GroundRule.SAMPLE_SPACING - z;
                    float d = ex * ex + ez * ez;
                    if (d < best) {
                        best = d;
                        dx = ex;
                        dz = ez;
                    }
                }
            }
        }
        if (best == Float.MAX_VALUE || best == 0f) {
            return random.nextInt(360);
        }
        return Math.floorMod(Math.round((float) Math.toDegrees(StrictMath.atan2(dx, dz))), 360);
    }

    private static int sample(float local, int samples) {
        return Math.max(0, Math.min(samples - 1, Math.round(local / GroundRule.SAMPLE_SPACING)));
    }

    private static int kind(ScatterEntry.Near near) {
        return switch (near) {
            case CLIFF -> AreaFields.CLIFF;
            case WATER -> AreaFields.WATER;
            case GATE -> AreaFields.GATE;
            case PATH, DETOUR -> AreaFields.PATH;
        };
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
