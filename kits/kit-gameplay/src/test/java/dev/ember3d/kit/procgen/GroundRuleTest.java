package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.RoomGrid;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The heights rule of generated ground (F3-078). */
class GroundRuleTest {

    static final long SEED = 42L;
    final SectorGenerator generator = TestGround.generator();
    final GroundRule rule = new GroundRule(SEED, TestGround.themes());

    /** Every area of the sectors (0..2, 0..2). */
    List<AreaPlan> plans(GroundRule r, SectorGenerator g) {
        List<AreaPlan> plans = new ArrayList<>();
        for (int sz = 0; sz < 3; sz++) {
            for (int sx = 0; sx < 3; sx++) {
                SectorLayout layout = g.generate(SEED, sx, sz);
                for (int room = 0; room < layout.roomCount(); room++) {
                    plans.add(r.plan(layout, room));
                }
            }
        }
        return plans;
    }

    static int[] heights(GroundRule r, AreaPlan p) {
        int[] h = new int[p.samplesX() * p.samplesZ()];
        for (int z = 0; z < p.samplesZ(); z++) {
            for (int x = 0; x < p.samplesX(); x++) {
                h[z * p.samplesX() + x] = r.heightMm(p, p.minSampleX() + x, p.minSampleZ() + z);
            }
        }
        return h;
    }

    static long hash(int[] values) {
        long h = 0xcbf29ce484222325L;
        for (int v : values) {
            for (int b = 0; b < 4; b++) {
                h ^= (v >>> (b * 8)) & 0xff;
                h *= 0x100000001b3L;
            }
        }
        return h;
    }

    @Test
    void theHeightsOfTwentyFixedAreasHashToFixedValues() {
        List<AreaPlan> plans = plans(rule, generator);
        long[] hashes = new long[20];
        for (int i = 0; i < 20; i++) {
            hashes[i] = hash(heights(rule, plans.get(i)));
        }
        long all = hash(java.util.Arrays.stream(hashes).mapToInt(h -> (int) (h ^ (h >>> 32))).toArray());

        assertThat(GroundRule.VERSION).as("raise VERSION and these hashes together").isEqualTo(1);
        assertThat(hashes[0]).isEqualTo(FIRST);
        assertThat(all).isEqualTo(ALL);
    }

    static final long FIRST = -8447976633340035634L;
    static final long ALL = 4011460301129712926L;

    @Test
    void theSameSeedGivesTheSameGroundWhateverTheOrderAndAnotherSeedOther() {
        GroundRule again = new GroundRule(SEED, TestGround.themes());
        List<AreaPlan> plans = plans(rule, generator);
        for (int i = plans.size() - 1; i >= 0; i -= 7) {
            assertThat(heights(again, plans.get(i))).isEqualTo(heights(rule, plans.get(i)));
        }
        GroundRule other = new GroundRule(SEED + 1, TestGround.themes());
        assertThat(heights(other, plans.get(0))).isNotEqualTo(heights(rule, plans.get(0)));
    }

    @Test
    void neighbouringAreasShareTheirEdgeHeightsExactlyAcrossSectorsToo() {
        Map<Long, Integer> seen = new HashMap<>();
        Map<Long, String> by = new HashMap<>();
        int shared = 0;
        int acrossSectors = 0;
        for (AreaPlan p : plans(rule, generator)) {
            int[] h = heights(rule, p);
            for (int z = 0; z < p.samplesZ(); z++) {
                for (int x = 0; x < p.samplesX(); x++) {
                    if (x != 0 && z != 0 && x != p.samplesX() - 1 && z != p.samplesZ() - 1) {
                        continue;
                    }
                    long key = ((long) (p.minSampleX() + x) << 32) | ((p.minSampleZ() + z) & 0xffffffffL);
                    Integer before = seen.put(key, h[z * p.samplesX() + x]);
                    String owner = by.put(key, p.name());
                    if (before != null) {
                        assertThat(h[z * p.samplesX() + x]).as("sample %d, %d of %s and %s", p.minSampleX() + x,
                                p.minSampleZ() + z, p.name(), owner).isEqualTo(before);
                        shared++;
                        if (!owner.endsWith("(" + p.sectorX() + "," + p.sectorZ() + ")")) {
                            acrossSectors++;
                        }
                    }
                }
            }
        }
        assertThat(shared).as("edge samples seen twice").isGreaterThan(2_000);
        assertThat(acrossSectors).isGreaterThan(100);
    }

    @Test
    void gatesAreFlatPadsLevelOnBothSides() {
        Map<Long, Integer> gateHeights = new HashMap<>();
        int pairs = 0;
        for (AreaPlan p : plans(rule, generator)) {
            assertThat(p.gates()).isNotEmpty();
            for (AreaPlan.Gate g : p.gates()) {
                int in = -1;
                for (int across = -4; across <= 4; across++) {
                    for (int inward = 0; inward <= 4; inward++) {
                        int x = g.xMm() + across * 500 * Math.abs(RoomGrid.stepZ(g.side()))
                                - inward * 500 * RoomGrid.stepX(g.side());
                        int z = g.zMm() + across * 500 * Math.abs(RoomGrid.stepX(g.side()))
                                - inward * 500 * RoomGrid.stepZ(g.side());
                        assertThat(rule.heightMm(p, x / 500, z / 500)).as("pad of %s at %d, %d", p.name(), across,
                                inward).isEqualTo(g.heightMm());
                        in++;
                    }
                }
                Integer other = gateHeights.put(((long) g.xMm() << 32) | (g.zMm() & 0xffffffffL), g.heightMm());
                if (other != null) {
                    assertThat(g.heightMm()).isEqualTo(other);
                    pairs++;
                }
            }
        }
        assertThat(pairs).as("gates met from both sides").isGreaterThan(50);
    }

    @Test
    void pathsAreThreeMetresWideAndNoSteeperThanTwentyDegrees() {
        double steepest = 0;
        int checked = 0;
        int core = 0;
        for (AreaPlan p : plans(rule, generator)) {
            for (AreaPlan.Gate g : p.gates()) {
                int ix = g.xMm() - RoomGrid.stepX(g.side()) * GroundRule.GATE_LEG_MM;
                int iz = g.zMm() - RoomGrid.stepZ(g.side()) * GroundRule.GATE_LEG_MM;
                double[][] legs = {{g.xMm(), g.zMm(), ix, iz}, {ix, iz, p.hubXMm(), p.hubZMm()}};
                // every sample within 1.5 m of the middle line is path
                for (double[] leg : legs) {
                    for (int z = p.minSampleZ(); z < p.minSampleZ() + p.samplesZ(); z++) {
                        for (int x = p.minSampleX(); x < p.minSampleX() + p.samplesX(); x++) {
                            if (distance(x * 500.0, z * 500.0, leg) <= 1_490.0) {
                                assertThat(rule.sample(p, x, z) >>> 32).as("%s, sample %d, %d on a path", p.name(), x,
                                        z).isEqualTo(GroundRule.ONE);
                                core++;
                            }
                        }
                    }
                }
                // the middle line, every 0.5 m from the gate to 1 m before the hub
                double before = Double.NaN;
                double[] last = null;
                for (double[] leg : legs) {
                    double length = Math.hypot(leg[2] - leg[0], leg[3] - leg[1]);
                    for (double s = 0; s <= length - (leg == legs[1] ? 1_000 : 0); s += 500) {
                        double[] at = {leg[0] + (leg[2] - leg[0]) * s / length, leg[1] + (leg[3] - leg[1]) * s / length};
                        double h = height(p, at[0], at[1]);
                        if (last != null && Math.hypot(at[0] - last[0], at[1] - last[1]) > 1) {
                            steepest = Math.max(steepest, Math.toDegrees(Math.atan(Math.abs(h - before)
                                    / Math.hypot(at[0] - last[0], at[1] - last[1]))));
                            checked++;
                        }
                        before = h;
                        last = at;
                    }
                }
            }
        }
        assertThat(core).isGreaterThan(10_000);
        assertThat(checked).isGreaterThan(1_000);
        assertThat(steepest).as("steepest path step").isLessThanOrEqualTo(20.0);
    }

    static double distance(double x, double z, double[] leg) {
        double dx = leg[2] - leg[0];
        double dz = leg[3] - leg[1];
        double t = Math.max(0, Math.min(1, ((x - leg[0]) * dx + (z - leg[1]) * dz) / (dx * dx + dz * dz)));
        return Math.hypot(x - leg[0] - dx * t, z - leg[1] - dz * t);
    }

    /** The ground at any point inside the area, between samples as the mesh's triangles. */
    double height(AreaPlan p, double xMm, double zMm) {
        double fx = xMm / 500.0;
        double fz = zMm / 500.0;
        int x0 = (int) Math.floor(fx);
        int z0 = (int) Math.floor(fz);
        double u = fx - x0;
        double v = fz - z0;
        double a = rule.heightMm(p, x0, z0);
        double b = rule.heightMm(p, x0 + 1, z0);
        double c = rule.heightMm(p, x0, z0 + 1);
        double d = rule.heightMm(p, x0 + 1, z0 + 1);
        return u >= v ? a + (b - a) * u + (d - b) * v : a + (c - a) * v + (d - c) * u;
    }

    @Test
    void edgesWithoutAGateRiseToARimOfCliffs() {
        int profiles = 0;
        double gentlest = 90;
        for (AreaPlan p : plans(rule, generator)) {
            int cellsX = (p.samplesX() - 1) / 64;
            int cellsZ = (p.samplesZ() - 1) / 64;
            for (int side = 0; side < 4; side++) {
                int cells = (side & 1) == 0 ? cellsX : cellsZ;
                for (int c = 0; c < cells; c++) {
                    // the middle of this outer cell edge, and the step inwards
                    int mx;
                    int mz;
                    if ((side & 1) == 0) {
                        mx = p.minSampleX() + c * 64 + 32;
                        mz = side == RoomGrid.PLUS_Z ? p.minSampleZ() + p.samplesZ() - 1 : p.minSampleZ();
                    } else {
                        mz = p.minSampleZ() + c * 64 + 32;
                        mx = side == RoomGrid.PLUS_X ? p.minSampleX() + p.samplesX() - 1 : p.minSampleX();
                    }
                    boolean gate = false;
                    for (AreaPlan.Gate g : p.gates()) {
                        gate |= g.xMm() == mx * 500 && g.zMm() == mz * 500;
                    }
                    if (gate) {
                        continue;
                    }
                    int sx = -RoomGrid.stepX(side);
                    int sz = -RoomGrid.stepZ(side);
                    // the ramp runs from 1 m to 4 m in: samples 2 to 8
                    for (int i = 2; i < 8; i++) {
                        int high = rule.heightMm(p, mx + sx * i, mz + sz * i);
                        int low = rule.heightMm(p, mx + sx * (i + 1), mz + sz * (i + 1));
                        double deg = Math.toDegrees(Math.atan((high - low) / 500.0));
                        gentlest = Math.min(gentlest, deg);
                    }
                    profiles++;
                }
            }
        }
        assertThat(profiles).isGreaterThan(100);
        assertThat(gentlest).as("gentlest step of a rim").isGreaterThan(60.0);
    }

    @Test
    void atMostFivePercentOfTheGroundIsBetweenWalkableAndCliff() {
        int cells = 0;
        int between = 0;
        int walkable = 0;
        for (AreaPlan p : plans(rule, generator)) {
            int[] h = heights(rule, p);
            int w = p.samplesX();
            for (int z = 0; z + 1 < p.samplesZ(); z++) {
                for (int x = 0; x + 1 < w; x++) {
                    int a = h[z * w + x];
                    int b = h[z * w + x + 1];
                    int c = h[(z + 1) * w + x];
                    int d = h[(z + 1) * w + x + 1];
                    double gx = ((b - a) + (d - c)) / 1000.0;
                    double gz = ((c - a) + (d - b)) / 1000.0;
                    double deg = Math.toDegrees(Math.atan(Math.hypot(gx, gz)));
                    cells++;
                    if (deg > 45 && deg < 60) {
                        between++;
                    } else if (deg <= 45) {
                        walkable++;
                    }
                }
            }
        }
        assertThat(100.0 * between / cells).as("percent between 45 and 60 degrees").isLessThanOrEqualTo(5.0);
        assertThat(100.0 * walkable / cells).as("percent walkable").isGreaterThan(60.0);
    }

    @Test
    void anUnknownThemeOrAnAreaTooLargeIsReported() {
        String areas = TestGround.AREAS.replace("\"theme:quarry\"", "\"theme:swamp\"");
        SectorGenerator g = new SectorGenerator(TestModules.rules(TestGround.RULES),
                AreaModules.parse(new JsonReader().parse(areas), "areas.json"));
        ProcgenException e = null;
        for (int s = 0; s < 20 && e == null; s++) {
            SectorLayout layout = g.generate(SEED, s, 0);
            for (int room = 0; room < layout.roomCount() && e == null; room++) {
                if (layout.room(room).module().asset().equals("area.basin")) {
                    int r = room;
                    e = catchThrowableOfType(ProcgenException.class, () -> rule.plan(layout, r));
                }
            }
        }
        assertThat(e).isNotNull();
        assertThat(e.problems()).singleElement().asString()
                .matches("area \\d+ of sector \\(\\d+,0\\): theme 'swamp' is not among the themes");
    }
}
