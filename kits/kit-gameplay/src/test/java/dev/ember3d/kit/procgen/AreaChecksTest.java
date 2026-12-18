package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.Array;
import org.junit.jupiter.api.Test;

/** The checks of a scattered area, each failure on a case made for it (F3-079). */
class AreaChecksTest {

    static final long SEED = 42L;

    final GroundRule rule = new GroundRule(SEED, TestGround.themes());
    final SectorLayout layout = TestGround.generator().generate(SEED, 0, 0);
    final AreaChecks checks = new AreaChecks();
    final CheckReport report = new CheckReport();
    final Array<Scattered> planned = new Array<>();

    static Scattered prop(AreaGround a, float x, float z, float r) {
        return new Scattered("prefab.crate", null, a.minX() + x, 0f, a.minZ() + z, 0f, r,
                ScatterEntry.Layer.PROP, 0);
    }

    static Scattered item(AreaGround a, float x, float z) {
        return new Scattered(null, "loot.test", a.minX() + x, 0f, a.minZ() + z, 0f, Scatterer.ITEM_RADIUS,
                ScatterEntry.Layer.ITEM, 0);
    }

    /** A sample of {@code a} steeper than {@code degrees}, far from the path and the gates; null if none. */
    static int[] steep(AreaGround a, float degrees) {
        AreaFields f = new AreaFields();
        f.use(a);
        f.makeAll();
        for (int z = 4; z < a.samplesZ() - 4; z++) {
            for (int x = 4; x < a.samplesX() - 4; x++) {
                if (a.slopeDegrees(x, z) > degrees && f.atSample(AreaFields.PATH, x, z) > 4f
                        && f.atSample(AreaFields.GATE, x, z) > 6f) {
                    return new int[] {x, z};
                }
            }
        }
        return null;
    }

    /** The first area with a sample steeper than {@code degrees} away from its paths. */
    AreaGround withSteep(float degrees) {
        for (int r = 0; r < layout.roomCount(); r++) {
            AreaGround a = TestScatter.area(rule, layout, r);
            if (steep(a, degrees) != null) {
                return a;
            }
        }
        throw new AssertionError("no steep ground in the sector");
    }

    @Test
    void everyBareAreaOfTheSectorPasses() {
        for (int r = 0; r < layout.roomCount(); r++) {
            AreaGround a = TestScatter.area(rule, layout, r);
            assertThat(checks.checkGround(a, report)).as(a.plan().name()).isEqualTo(AreaChecks.Failure.NONE);
            assertThat(checks.check(a, planned, report)).isEqualTo(AreaChecks.Failure.NONE);
            assertThat(report.detail()).isEmpty();
        }
    }

    @Test
    void aPropOverAGateCutsItOff() {
        AreaGround a = TestScatter.area(rule, layout, 0);
        int i = AreaChecks.gateSample(a, a.plan().gates().get(0));
        float x = (i % a.samplesX()) * 0.5f;
        float z = (i / a.samplesX()) * 0.5f;
        planned.add(prop(a, x, z, 2.5f));
        assertThat(checks.check(a, planned, report)).isEqualTo(AreaChecks.Failure.GATE_UNREACHABLE);
        assertThat(report.gate()).isZero();
        assertThat(report.detail()).contains("gate 0 is blocked");
    }

    @Test
    void twoObjectsThatOverlapFail() {
        AreaGround a = TestScatter.area(rule, layout, 0);
        int[] s = steep(a, -1f);
        planned.add(item(a, s[0] * 0.5f, s[1] * 0.5f));
        planned.add(item(a, s[0] * 0.5f + 0.4f, s[1] * 0.5f));
        assertThat(checks.check(a, planned, report)).isEqualTo(AreaChecks.Failure.OVERLAP);
        assertThat(report.object()).isZero();
        assertThat(report.other()).isEqualTo(1);
        assertThat(report.detail()).contains("object 0 (loot.test) overlaps object 1 (loot.test)");
    }

    @Test
    void objectsThatTouchDoNotOverlap() {
        AreaGround a = TestScatter.area(rule, layout, 0);
        int[] s = steep(a, -1f);
        planned.add(item(a, s[0] * 0.5f, s[1] * 0.5f));
        planned.add(item(a, s[0] * 0.5f + 0.6f, s[1] * 0.5f));
        assertThat(checks.check(a, planned, report)).isNotEqualTo(AreaChecks.Failure.OVERLAP);
    }

    @Test
    void anItemOnGroundTooSteepToWalkIsNotReached() {
        AreaGround a = withSteep(AreaChecks.WALK_SLOPE);
        int[] s = steep(a, AreaChecks.WALK_SLOPE);
        planned.add(item(a, s[0] * 0.5f, s[1] * 0.5f));
        assertThat(checks.check(a, planned, report)).isEqualTo(AreaChecks.Failure.ITEM_UNREACHABLE);
        assertThat(report.object()).isZero();
        assertThat(report.detail()).contains("is not reached from a gate");
    }

    @Test
    void aPropOnACliffStandsOnAnEdge() {
        AreaGround a = withSteep(AreaFields.CLIFF_DEGREES);
        int[] s = steep(a, AreaFields.CLIFF_DEGREES);
        planned.add(prop(a, s[0] * 0.5f, s[1] * 0.5f, 0.3f));
        assertThat(checks.check(a, planned, report)).isEqualTo(AreaChecks.Failure.PROP_ON_EDGE);
        assertThat(report.detail()).contains("prop 0 (prefab.crate)").contains("stands across a step");
    }

    @Test
    void thePlannedObjectsOfTheSectorPassAtTheirAttempt() {
        Scatterer scatterer = new Scatterer(TestScatter.FOOTPRINTS);
        ScatterRules rules = TestScatter.forest();
        for (int r = 0; r < layout.roomCount(); r++) {
            AreaGround a = TestScatter.area(rule, layout, r);
            int attempt = TestScatter.scatter(scatterer, checks, report, SEED, a, rules, planned);
            assertThat(attempt).as("%s: %s", a.plan().name(), report).isLessThanOrEqualTo(GroundBuilder.MAX_ATTEMPT);
            assertThat(report.failure()).isEqualTo(AreaChecks.Failure.NONE);
        }
    }
}
