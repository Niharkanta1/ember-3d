package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import java.util.List;
import java.util.Locale;

/**
 * Checks one area of generated ground as scattered, before it is used (F3-079), on the area's walkability grid: every
 * sample of ground no steeper than {@value #WALK_SLOPE}° and no deeper under water than {@value #MAX_WADE} m is
 * walkable, except under a prop; neighbours are joined when their heights differ by at most {@value #MAX_STEP} m. In
 * order:
 * <ol>
 *   <li>every gate reaches every other gate ({@link Failure#GATE_UNREACHABLE});</li>
 *   <li>no two objects overlap ({@link Failure#OVERLAP});</li>
 *   <li>every item is reached from a gate ({@link Failure#ITEM_UNREACHABLE});</li>
 *   <li>no prop stands across a step or on unwalkable ground ({@link Failure#PROP_ON_EDGE}).</li>
 * </ol>
 * A flood fill over the area's samples (about 4,200 a cell), in parts until a deadline when the builder runs it (a
 * large area takes several steps on a phone). Single-threaded; reuses its arrays.
 */
@PublicApi
public final class AreaChecks {

    /** What failed. */
    public enum Failure { NONE, GATE_UNREACHABLE, OVERLAP, ITEM_UNREACHABLE, PROP_ON_EDGE }

    /** The steepest walkable ground, in degrees. */
    public static final float WALK_SLOPE = 45f;
    /** The highest step between neighbouring samples walked over, in metres. */
    public static final float MAX_STEP = 0.4f;
    /** The deepest water walked through, in metres. */
    public static final float MAX_WADE = 0.9f;
    /** How far inside the area a gate is entered, in samples (1 m). */
    static final int GATE_INSET = 2;
    /** Overlaps under this are rounding, in metres. */
    private static final float OVERLAP_SLACK = 0.001f;
    private static final float WALK_TAN_SQUARED = AreaGround.tanSquared(WALK_SLOPE);
    /** Samples taken from the flood's queue between looks at the clock. */
    private static final int FLOOD_CHUNK = 512;

    private static final int PREPARE = 0;
    private static final int BLOCK = 1;
    private static final int FLOOD_START = 2;
    private static final int FLOOD = 3;
    private static final int GATES = 4;
    private static final int OVERLAP = 5;
    private static final int ITEMS = 6;
    private static final int EDGES = 7;
    private static final int DONE = 8;

    private boolean[] ground = new boolean[0];
    private boolean[] walkable = new boolean[0];
    private boolean[] reached = new boolean[0];
    private int[] queue = new int[0];
    private AreaGround area;
    private Array<Scattered> planned;
    private CheckReport report;
    private int phase = DONE;
    private int cursor;
    private int head;
    private int tail;
    private Failure result = Failure.NONE;

    /**
     * Checks the area with its planned objects; fills {@code report} with what failed, if anything.
     *
     * @return the first failure in the order above, or {@link Failure#NONE}
     */
    public Failure check(AreaGround ground, Array<Scattered> planned, CheckReport report) {
        start(ground, planned, report);
        run(Long.MAX_VALUE);
        return result;
    }

    /**
     * Checks that the gates reach each other over the bare ground, before anything is scattered: a failure here is a
     * fault of the ground's paths (F3-078), which scattering again cannot mend.
     */
    public Failure checkGround(AreaGround ground, CheckReport report) {
        start(ground, null, report);
        run(Long.MAX_VALUE);
        return result;
    }

    /** Starts a check to be run in parts by {@link #run}; {@code planned} null checks the bare ground's gates only. */
    void start(AreaGround ground, Array<Scattered> planned, CheckReport report) {
        report.clear();
        this.area = ground;
        this.planned = planned;
        this.report = report;
        int n = ground.samplesX() * ground.samplesZ();
        if (this.ground.length < n) {
            this.ground = new boolean[n];
            walkable = new boolean[n];
            reached = new boolean[n];
            queue = new int[n];
        }
        phase = PREPARE;
        cursor = 0;
        result = Failure.NONE;
    }

    /**
     * Runs the check started last until it is done or {@code deadline} ({@link System#nanoTime}) has passed, at least
     * one part; true once it is done, with its failure in {@link #result()}.
     */
    boolean run(long deadline) {
        while (phase != DONE) {
            part();
            if (System.nanoTime() >= deadline) {
                break;
            }
        }
        return phase == DONE;
    }

    /** The failure of the check run last. */
    Failure result() {
        return result;
    }

    /** Whether local sample (sx, sz) was walkable in the last check. */
    public boolean walkable(int sx, int sz) {
        return walkable[sz * area.samplesX() + sx];
    }

    /** Whether local sample (sx, sz) was reached from the first gate in the last check. */
    public boolean reached(int sx, int sz) {
        return reached[sz * area.samplesX() + sx];
    }

    private void part() {
        switch (phase) {
            case PREPARE -> {
                prepareRow(cursor++);
                if (cursor == area.samplesZ()) {
                    next(planned == null ? FLOOD_START : BLOCK);
                }
            }
            case BLOCK -> {
                int last = Math.min(planned.size, cursor + 16);
                for (; cursor < last; cursor++) {
                    Scattered o = planned.get(cursor);
                    if (o.layer() == ScatterEntry.Layer.PROP) {
                        block(o);
                    }
                }
                if (cursor == planned.size) {
                    next(FLOOD_START);
                }
            }
            case FLOOD_START -> {
                head = 0;
                tail = 0;
                if (!area.plan().gates().isEmpty()) {
                    int start = gateSample(area, area.plan().gates().get(0));
                    if (walkable[start]) {
                        queue[tail++] = start;
                        reached[start] = true;
                    }
                }
                next(FLOOD);
            }
            case FLOOD -> {
                flood(FLOOD_CHUNK);
                if (head == tail) {
                    next(GATES);
                }
            }
            case GATES -> {
                if (!gates()) {
                    next(planned == null ? DONE : OVERLAP);
                }
            }
            case OVERLAP -> {
                if (!overlaps(cursor++) && cursor >= planned.size) {
                    next(ITEMS);
                }
            }
            case ITEMS -> {
                if (!items()) {
                    next(EDGES);
                }
            }
            case EDGES -> {
                if (cursor >= planned.size) {
                    next(DONE);
                } else if (!onEdge(cursor++) && cursor >= planned.size) {
                    next(DONE);
                }
            }
            default -> {
            }
        }
    }

    private void next(int phase) {
        this.phase = phase;
        cursor = 0;
    }

    private void fail(Failure failure, String detail) {
        result = report.fail(failure, detail);
        phase = DONE;
    }

    private void prepareRow(int z) {
        int w = area.samplesX();
        float water = area.plan().theme().waterLevel();
        for (int x = 0; x < w; x++) {
            int i = z * w + x;
            boolean g = !area.steeper(x, z, WALK_TAN_SQUARED) && water - area.heightAt(i) <= MAX_WADE;
            ground[i] = g;
            walkable[i] = g;
            reached[i] = false;
        }
    }

    /** Takes a prop's footprint out of the walkable samples. */
    private void block(Scattered o) {
        int w = area.samplesX();
        float x = o.x() - area.minX();
        float z = o.z() - area.minZ();
        float r = o.radius();
        int x0 = Math.max(0, (int) Math.ceil((x - r) / GroundRule.SAMPLE_SPACING));
        int x1 = Math.min(w - 1, (int) Math.floor((x + r) / GroundRule.SAMPLE_SPACING));
        int z0 = Math.max(0, (int) Math.ceil((z - r) / GroundRule.SAMPLE_SPACING));
        int z1 = Math.min(area.samplesZ() - 1, (int) Math.floor((z + r) / GroundRule.SAMPLE_SPACING));
        for (int sz = z0; sz <= z1; sz++) {
            for (int sx = x0; sx <= x1; sx++) {
                float dx = sx * GroundRule.SAMPLE_SPACING - x;
                float dz = sz * GroundRule.SAMPLE_SPACING - z;
                if (dx * dx + dz * dz <= r * r) {
                    walkable[sz * w + sx] = false;
                }
            }
        }
    }

    /** Takes up to {@code most} samples from the queue, marking their walkable neighbours. */
    private void flood(int most) {
        int w = area.samplesX();
        int d = area.samplesZ();
        int last = Math.min(tail, head + most);
        while (head < last) {
            int i = queue[head++];
            int x = i % w;
            int z = i / w;
            float h = area.heightAt(i);
            if (x > 0) {
                visit(i - 1, h);
            }
            if (x < w - 1) {
                visit(i + 1, h);
            }
            if (z > 0) {
                visit(i - w, h);
            }
            if (z < d - 1) {
                visit(i + w, h);
            }
        }
    }

    private void visit(int j, float h) {
        if (!reached[j] && walkable[j] && Math.abs(area.heightAt(j) - h) <= MAX_STEP) {
            reached[j] = true;
            queue[tail++] = j;
        }
    }

    /** True if a gate was not reached (the check is then done). */
    private boolean gates() {
        List<AreaPlan.Gate> gates = area.plan().gates();
        for (int g = 0; g < gates.size(); g++) {
            if (!reached[gateSample(area, gates.get(g))]) {
                report.gate = g;
                fail(Failure.GATE_UNREACHABLE, "gate " + g + (g == 0 ? " is blocked" : " is not reached from gate 0")
                        + " in " + area.plan().name());
                return true;
            }
        }
        return false;
    }

    /** True if object {@code i} overlaps one after it. */
    private boolean overlaps(int i) {
        if (i >= planned.size) {
            return false;
        }
        Scattered a = planned.get(i);
        for (int j = i + 1; j < planned.size; j++) {
            Scattered b = planned.get(j);
            float dx = a.x() - b.x();
            float dz = a.z() - b.z();
            float need = a.radius() + b.radius() - OVERLAP_SLACK;
            if (dx * dx + dz * dz < need * need) {
                report.object = i;
                report.other = j;
                fail(Failure.OVERLAP, "object " + i + " (" + name(a) + ") overlaps object " + j + " (" + name(b) + ")");
                return true;
            }
        }
        return false;
    }

    /** True if an item is not reached. */
    private boolean items() {
        for (int i = 0; i < planned.size; i++) {
            Scattered o = planned.get(i);
            if (o.layer() == ScatterEntry.Layer.ITEM && !reached[sample(o.x() - area.minX(), o.z() - area.minZ())]) {
                report.object = i;
                fail(Failure.ITEM_UNREACHABLE, "item " + i + " (" + name(o) + ") at " + at(o)
                        + " is not reached from a gate");
                return true;
            }
        }
        return false;
    }

    /** True if prop {@code i} stands across a step or on unwalkable ground. */
    private boolean onEdge(int i) {
        Scattered o = planned.get(i);
        if (o.layer() != ScatterEntry.Layer.PROP || onOneLevel(o)) {
            return false;
        }
        report.object = i;
        fail(Failure.PROP_ON_EDGE, "prop " + i + " (" + name(o) + ") at " + at(o)
                + " stands across a step or on ground too steep to walk");
        return true;
    }

    /** The sample where gate {@code g} is entered: its middle, {@link #GATE_INSET} samples inside the area. */
    static int gateSample(AreaGround area, AreaPlan.Gate g) {
        AreaPlan plan = area.plan();
        int sx = Math.floorDiv(g.xMm(), GroundRule.SAMPLE_MM) - plan.minSampleX();
        int sz = Math.floorDiv(g.zMm(), GroundRule.SAMPLE_MM) - plan.minSampleZ();
        sx -= RoomGrid.stepX(g.side()) * GATE_INSET;
        sz -= RoomGrid.stepZ(g.side()) * GATE_INSET;
        sx = Math.max(0, Math.min(area.samplesX() - 1, sx));
        sz = Math.max(0, Math.min(area.samplesZ() - 1, sz));
        return sz * area.samplesX() + sx;
    }

    /** Whether a prop's footprint is all walkable ground without a step. */
    private boolean onOneLevel(Scattered o) {
        int w = area.samplesX();
        float x = o.x() - area.minX();
        float z = o.z() - area.minZ();
        float r = o.radius();
        int x0 = Math.max(0, (int) Math.floor((x - r) / GroundRule.SAMPLE_SPACING));
        int x1 = Math.min(w - 1, (int) Math.ceil((x + r) / GroundRule.SAMPLE_SPACING));
        int z0 = Math.max(0, (int) Math.floor((z - r) / GroundRule.SAMPLE_SPACING));
        int z1 = Math.min(area.samplesZ() - 1, (int) Math.ceil((z + r) / GroundRule.SAMPLE_SPACING));
        for (int sz = z0; sz <= z1; sz++) {
            for (int sx = x0; sx <= x1; sx++) {
                int i = sz * w + sx;
                if (!ground[i]) {
                    return false;
                }
                float h = area.heightAt(i);
                if (sx < x1 && Math.abs(area.heightAt(i + 1) - h) > MAX_STEP
                        || sz < z1 && Math.abs(area.heightAt(i + w) - h) > MAX_STEP) {
                    return false;
                }
            }
        }
        return true;
    }

    private int sample(float x, float z) {
        int sx = Math.max(0, Math.min(area.samplesX() - 1, Math.round(x / GroundRule.SAMPLE_SPACING)));
        int sz = Math.max(0, Math.min(area.samplesZ() - 1, Math.round(z / GroundRule.SAMPLE_SPACING)));
        return sz * area.samplesX() + sx;
    }

    private static String name(Scattered o) {
        return o.prefab() != null ? o.prefab() : o.loot();
    }

    private static String at(Scattered o) {
        return String.format(Locale.ROOT, "(%.2f, %.2f)", o.x(), o.z());
    }
}
