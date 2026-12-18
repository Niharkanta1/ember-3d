package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Planning props and items over generated ground (F3-079). */
class ScattererTest {

    static final long SEED = 42L;

    final GroundRule rule = new GroundRule(SEED, TestGround.themes());
    final SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);
    final Scatterer scatterer = new Scatterer(TestScatter.FOOTPRINTS);
    final ScatterRules rules = TestScatter.forest();

    /** Every area of the sector with its plan at attempt 0. */
    List<Planned> planAll() {
        List<Planned> all = new ArrayList<>();
        for (int r = 0; r < layout.roomCount(); r++) {
            AreaGround a = TestScatter.area(rule, layout, r);
            Array<Scattered> out = new Array<>();
            scatterer.plan(a, rules, Scatterer.seed(SEED, a.plan(), 0), out);
            all.add(new Planned(a, out));
        }
        return all;
    }

    record Planned(AreaGround area, Array<Scattered> objects) {
    }

    @Test
    void theSameSeedGivesTheSamePlanInAnyOrderAndThePlanIsFixed() {
        List<Planned> first = planAll();
        long hash = 17;
        int total = 0;
        for (int r = layout.roomCount() - 1; r >= 0; r--) {
            AreaGround a = TestScatter.area(rule, layout, r);
            Array<Scattered> again = new Array<>();
            new Scatterer(TestScatter.FOOTPRINTS).plan(a, rules, Scatterer.seed(SEED, a.plan(), 0), again);
            assertThat(again).containsExactlyElementsOf(first.get(r).objects());
        }
        // a second sector makes 20 or more areas in all
        SectorLayout other = TestGround.generator().generate(SEED, 1, 0);
        List<AreaGround> areas = new ArrayList<>();
        for (Planned p : first) {
            areas.add(p.area());
        }
        for (int r = 0; areas.size() < 20; r++) {
            areas.add(TestScatter.area(rule, other, r));
        }
        Array<Scattered> out = new Array<>();
        for (AreaGround a : areas) {
            scatterer.plan(a, rules, Scatterer.seed(SEED, a.plan(), 0), out);
            for (Scattered o : out) {
                hash = hash * 31 + Math.round(o.x() * 1000f);
                hash = hash * 31 + Math.round(o.y() * 1000f);
                hash = hash * 31 + Math.round(o.z() * 1000f);
                hash = hash * 31 + Math.round(o.yawDegrees());
                hash = hash * 31 + (o.prefab() != null ? o.prefab() : o.loot()).hashCode();
                total++;
            }
        }
        assertThat(total).isGreaterThan(200);
        assertThat(hash).as("the plan of 20 areas; a change here changes every world").isEqualTo(GOLDEN);
    }

    /** The hash of the plan above; changes only with SectorGenerator.VERSION and a note in F3-079. */
    static final long GOLDEN = 3507467253571040537L;

    @Test
    void anotherAttemptGivesAnotherPlan() {
        AreaGround a = TestScatter.area(rule, layout, 0);
        Array<Scattered> first = new Array<>();
        Array<Scattered> second = new Array<>();
        scatterer.plan(a, rules, Scatterer.seed(SEED, a.plan(), 0), first);
        scatterer.plan(a, rules, Scatterer.seed(SEED, a.plan(), 1), second);
        assertThat(second).isNotEqualTo(first);
    }

    @Test
    void objectsKeepTheirSpacingAndStayOffPathsGatesAndWater() {
        for (Planned p : planAll()) {
            AreaGround a = p.area();
            AreaFields fields = new AreaFields();
            fields.use(a);
            fields.makeAll();
            Array<Scattered> objects = p.objects();
            for (int i = 0; i < objects.size; i++) {
                Scattered o = objects.get(i);
                float x = o.x() - a.minX();
                float z = o.z() - a.minZ();
                float clear = o.radius() + (o.layer() == ScatterEntry.Layer.PROP ? Scatterer.PATH_CLEAR : 0f);
                assertThat(fields.at(AreaFields.PATH, x, z)).as("%s from the path", o).isGreaterThanOrEqualTo(clear);
                assertThat(fields.at(AreaFields.GATE, x, z)).isGreaterThanOrEqualTo(o.radius() + Scatterer.GATE_CLEAR);
                assertThat(a.underWater(Math.round(x * 2f), Math.round(z * 2f))).isFalse();
                assertThat(Math.round(o.x() * 1000f) / 1000f).isEqualTo(o.x());
                for (int j = i + 1; j < objects.size; j++) {
                    Scattered b = objects.get(j);
                    double d = Math.hypot(o.x() - b.x(), o.z() - b.z());
                    assertThat(d).as("%s and %s", o, b).isGreaterThanOrEqualTo(o.radius() + b.radius() - 1e-3);
                }
            }
        }
    }

    @Test
    void groundUnderAFootprintIsNoSteeperThanTheEntryAllowsAndObjectsRestOnItsLowestCorner() {
        for (Planned p : planAll()) {
            AreaGround a = p.area();
            for (Scattered o : p.objects()) {
                float most = switch (o.prefab() == null ? "item" : o.prefab()) {
                    case "prefab.barrel" -> 5f;
                    case "prefab.ball" -> 20f;
                    case "item" -> 30f;
                    default -> 30f;
                };
                float x = o.x() - a.minX();
                float z = o.z() - a.minZ();
                float r = o.radius();
                for (int sz = (int) Math.floor((z - r) * 2f); sz <= (int) Math.ceil((z + r) * 2f); sz++) {
                    for (int sx = (int) Math.floor((x - r) * 2f); sx <= (int) Math.ceil((x + r) * 2f); sx++) {
                        assertThat(a.slopeDegrees(sx, sz)).as("%s", o).isLessThanOrEqualTo(Math.max(most, 30f));
                        assertThat(a.onPath(sx, sz)).isFalse();
                    }
                }
                float low = Math.min(Math.min(a.heightAtLocal(x - r, z - r), a.heightAtLocal(x + r, z - r)),
                        Math.min(a.heightAtLocal(x - r, z + r), a.heightAtLocal(x + r, z + r)));
                float lift = o.prefab() == null ? 0f : TestScatter.FOOTPRINTS.footprint(o.prefab()).lift();
                assertThat(o.y()).isCloseTo(low + Scatterer.LIFT + lift, within(1.5e-3f));
            }
        }
    }

    @Test
    void barrelsStandOnFlatGroundInGroupsNearCliffs() {
        int barrels = 0;
        int grouped = 0;
        for (Planned p : planAll()) {
            AreaGround a = p.area();
            for (Scattered o : p.objects()) {
                if (!"prefab.barrel".equals(o.prefab())) {
                    continue;
                }
                barrels++;
                float x = o.x() - a.minX();
                float z = o.z() - a.minZ();
                for (int sz = (int) Math.floor((z - o.radius()) * 2f); sz <= (int) Math.ceil((z + o.radius()) * 2f);
                        sz++) {
                    for (int sx = (int) Math.floor((x - o.radius()) * 2f);
                            sx <= (int) Math.ceil((x + o.radius()) * 2f); sx++) {
                        assertThat(a.slopeDegrees(sx, sz)).isLessThanOrEqualTo(5f);
                    }
                }
                for (int j = 0; j < p.objects().size; j++) {
                    Scattered b = p.objects().get(j);
                    if (b != o && "prefab.barrel".equals(b.prefab())
                            && Math.hypot(o.x() - b.x(), o.z() - b.z()) <= 1.2f + 1e-3f) {
                        grouped++;
                        break;
                    }
                }
            }
        }
        assertThat(barrels).isGreaterThan(10);
        assertThat(grouped).as("barrels with another within the spread").isGreaterThanOrEqualTo(barrels * 7 / 10);
    }

    @Test
    void nearAndAwayHoldByTheStraightDistance() {
        for (Planned p : planAll()) {
            AreaGround a = p.area();
            for (Scattered o : p.objects()) {
                float x = o.x() - a.minX();
                float z = o.z() - a.minZ();
                if ("prefab.barrel".equals(o.prefab()) && leader(p, o)) {
                    assertThat(nearest(a, x, z, true)).isLessThanOrEqualTo(6f + 0.6f);
                }
                if (o.loot() != null) {
                    float path = nearestPath(a, x, z);
                    assertThat(path).isBetween(ScatterRules.DETOUR_MIN - 0.6f, 8f + 0.6f);
                }
                if ("prefab.ball".equals(o.prefab())) {
                    assertThat(nearest(a, x, z, false)).isGreaterThanOrEqualTo(2f - 0.6f);
                }
            }
        }
    }

    /** Whether {@code o} is the first barrel of its group: no barrel planned before it is within the spread. */
    static boolean leader(Planned p, Scattered o) {
        for (int j = 0; j < p.objects().size; j++) {
            Scattered b = p.objects().get(j);
            if (b == o) {
                return true;
            }
            if ("prefab.barrel".equals(b.prefab()) && Math.hypot(o.x() - b.x(), o.z() - b.z()) <= 1.2f) {
                return false;
            }
        }
        return true;
    }

    /** The straight distance to the nearest cliff (or water) sample. */
    static float nearest(AreaGround a, float x, float z, boolean cliff) {
        double best = 1e9;
        for (int sz = 0; sz < a.samplesZ(); sz++) {
            for (int sx = 0; sx < a.samplesX(); sx++) {
                boolean hit = cliff ? a.slopeDegrees(sx, sz) > AreaFields.CLIFF_DEGREES : a.underWater(sx, sz);
                if (hit) {
                    best = Math.min(best, Math.hypot(sx * 0.5 - x, sz * 0.5 - z));
                }
            }
        }
        return (float) best;
    }

    /** The nearest cliff sample, the first in row order of equals. */
    static int[] nearestCliff(AreaGround a, float x, float z) {
        double best = 1e9;
        int[] at = null;
        for (int sz = 0; sz < a.samplesZ(); sz++) {
            for (int sx = 0; sx < a.samplesX(); sx++) {
                double d = Math.hypot(sx * 0.5 - x, sz * 0.5 - z);
                if (a.slopeDegrees(sx, sz) > AreaFields.CLIFF_DEGREES && d < best - 1e-6) {
                    best = d;
                    at = new int[] {sx, sz};
                }
            }
        }
        return at;
    }

    static float nearestPath(AreaGround a, float x, float z) {
        double best = 1e9;
        for (int sz = 0; sz < a.samplesZ(); sz++) {
            for (int sx = 0; sx < a.samplesX(); sx++) {
                if (a.onPath(sx, sz)) {
                    best = Math.min(best, Math.hypot(sx * 0.5 - x, sz * 0.5 - z));
                }
            }
        }
        return (float) best;
    }

    @Test
    void faceCliffTurnsCratesTowardsTheNearestCliff() {
        ScatterRules crates = ScatterRules.parse(new JsonReader().parse("""
                { "entries": [ { "prefab": "prefab.crate", "count": [10, 10], "near": { "cliff": 3 },
                                 "turn": "face-cliff" } ] }
                """), "crates.scatter.json");
        int checked = 0;
        Array<Scattered> out = new Array<>();
        for (int r = 0; r < layout.roomCount(); r++) {
            AreaGround a = TestScatter.area(rule, layout, r);
            scatterer.plan(a, crates, Scatterer.seed(SEED, a.plan(), 0), out);
            for (Scattered o : out) {
                float x = o.x() - a.minX();
                float z = o.z() - a.minZ();
                int[] cliff = nearestCliff(a, x, z);
                double toward = Math.toDegrees(Math.atan2(cliff[0] * 0.5 - x, cliff[1] * 0.5 - z));
                double off = Math.abs(((o.yawDegrees() - toward) % 360 + 540) % 360 - 180);
                assertThat(off).as("%s", o).isLessThanOrEqualTo(1.0);
                checked++;
            }
        }
        assertThat(checked).isGreaterThan(5);
    }

    @Test
    void aPrefabWithoutAFootprintIsAnErrorWhenTheRulesAreTaken() {
        ScatterRules bad = ScatterRules.parse(new JsonReader().parse(
                "{ \"entries\": [ { \"prefab\": \"prefab.ghost\", \"count\": [1, 1] } ] }"), "bad.scatter.json");
        assertThatThrownBy(() -> scatterer.check(bad)).isInstanceOf(ProcgenException.class)
                .hasMessageContaining("bad.scatter.json: entry 0: prefab \"prefab.ghost\" is not in the manifest");
    }
}
