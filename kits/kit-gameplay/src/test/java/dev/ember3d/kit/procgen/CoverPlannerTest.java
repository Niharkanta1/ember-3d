package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.ModelInstances;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Planning grass and trees (F3-080): fixed results, the rules, one pass and bounded steps. */
class CoverPlannerTest {

    static final long SEED = 42L;
    /** The hash of 20 areas' grass records and trees; the same on every device (criterion 1). */
    static final long GOLDEN = -5128945055748694631L;

    final GroundRule rule = new GroundRule(SEED, TestGround.themes());
    final CoverRules rules = TestCover.forest();

    /** The first {@code count} areas of sectors (0, 0), (1, 0) and on. */
    List<AreaGround> areas(GroundRule rule, long seed, int count) {
        List<AreaGround> list = new ArrayList<>();
        for (int sx = 0; list.size() < count; sx++) {
            SectorLayout layout = TestGround.generator().generate(seed, sx, 0);
            for (int r = 0; r < layout.roomCount() && list.size() < count; r++) {
                list.add(TestScatter.area(rule, layout, r));
            }
        }
        return list;
    }

    @Test
    void theGrassAndTreesOfTwentyAreasHashToAFixedValue() {
        CoverPlanner planner = new CoverPlanner(TestCover.FOOTPRINTS);
        CoverArea cover = new CoverArea();
        long hash = 17L;
        int tufts = 0;
        int trees = 0;
        Set<Integer> kinds = new HashSet<>();
        for (AreaGround a : areas(rule, SEED, 20)) {
            planner.plan(a, rules, SEED, cover);
            for (int k = 0; k < cover.grassKinds(); k++) {
                ModelInstances m = cover.grass(k);
                ByteBuffer b = m.records(m.count());
                for (int i = 0; i < m.count() * ModelInstances.RECORD_BYTES; i++) {
                    hash = hash * 31 + b.get(i);
                }
                tufts += m.count();
            }
            for (CoverTree t : cover.trees()) {
                hash = hash * 31 + t.hashCode();
                kinds.add(t.kind());
            }
            trees += cover.treeCount();
        }
        System.out.println("CoverPlannerTest: " + tufts + " tufts, " + trees + " trees, hash " + hash + "L");
        assertThat(kinds).as("every tree kind grows somewhere").containsExactlyInAnyOrder(0, 1, 2);
        assertThat(hash).isEqualTo(GOLDEN);
    }

    @Test
    void noGrassUnderWaterOnThePathOrSteeperThanItsKindAndNoTreeNearThePathOrAGate() {
        CoverPlanner planner = new CoverPlanner(TestCover.FOOTPRINTS);
        CoverArea cover = new CoverArea();
        int tufts = 0;
        int trees = 0;
        for (AreaGround a : areas(rule, SEED, 20)) {
            planner.plan(a, rules, SEED, cover);
            for (int k = 0; k < cover.grassKinds(); k++) {
                ModelInstances m = cover.grass(k);
                ByteBuffer b = m.records(m.count());
                float tan = AreaGround.tanSquared(rules.grass().get(k).slope());
                for (int i = 0; i < m.count(); i++) {
                    int sx = Math.round(InstanceRecord.x(b, i) / GroundRule.SAMPLE_SPACING);
                    int sz = Math.round(InstanceRecord.z(b, i) / GroundRule.SAMPLE_SPACING);
                    assertThat(a.underWater(sx, sz) || a.onPath(sx, sz) || a.steeper(sx, sz, tan))
                            .as(a.plan().name() + " tuft " + i).isFalse();
                    assertThat(InstanceRecord.tint(b, i)).isIn((Object[]) box(rules.grass().get(k).tints()));
                }
                assertThat(m.bounds.isValid() || m.count() == 0).isTrue();
                tufts += m.count();
            }
            for (CoverTree t : cover.trees()) {
                float x = t.x() - a.minX();
                float z = t.z() - a.minZ();
                float reach = Math.max(t.radius(), CoverPlanner.DEFAULT_TRUNK) + CoverPlanner.PATH_CLEAR;
                for (int sz = 0; sz < a.samplesZ(); sz++) {
                    for (int sx = 0; sx < a.samplesX(); sx++) {
                        if (a.onPath(sx, sz)) {
                            float dx = sx * GroundRule.SAMPLE_SPACING - x;
                            float dz = sz * GroundRule.SAMPLE_SPACING - z;
                            assertThat(dx * dx + dz * dz).as(a.plan().name() + " tree " + t.index())
                                    .isGreaterThan(reach * reach - GroundRule.SAMPLE_SPACING);
                        }
                    }
                }
                for (AreaPlan.Gate g : a.plan().gates()) {
                    float dx = g.xMm() / 1000f - t.x();
                    float dz = g.zMm() / 1000f - t.z();
                    assertThat((float) Math.sqrt(dx * dx + dz * dz)).isGreaterThanOrEqualTo(CoverPlanner.GATE_CLEAR);
                }
            }
            trees += cover.treeCount();
        }
        assertThat(tufts).isGreaterThan(20 * 1000);
        assertThat(trees).isGreaterThan(100);
    }

    @Test
    void eachLatticePointHoldsOneTuftAtMostAndTheDeadlinesDoNotChangeThePlan() {
        AreaGround a = largest(areas(rule, SEED, 20));
        CoverPlanner planner = new CoverPlanner(TestCover.FOOTPRINTS);
        CoverArea whole = new CoverArea();
        int steps = 0;
        planner.start(a, rules, SEED, whole);
        do {
            steps++;
        } while (!planner.step(Long.MAX_VALUE));
        CoverArea split = new CoverArea();
        int splitSteps = 0;
        planner.start(a, rules, SEED, split);
        do {
            splitSteps++;
        } while (!planner.step(0L));

        int points = (int) ((a.samplesX() - 1) * GroundRule.SAMPLE_SPACING / CoverPlanner.GRASS_LATTICE)
                * (int) ((a.samplesZ() - 1) * GroundRule.SAMPLE_SPACING / CoverPlanner.GRASS_LATTICE);
        int tufts = 0;
        for (int k = 0; k < whole.grassKinds(); k++) {
            tufts += whole.grass(k).count();
            assertThat(bytes(split.grass(k))).isEqualTo(bytes(whole.grass(k)));
        }
        assertThat(tufts).isLessThanOrEqualTo(points);
        assertThat(split.trees()).isEqualTo(whole.trees());
        assertThat(steps).as("an area of " + a.samplesX() + " samples in at most 20 steps").isLessThanOrEqualTo(20);
        assertThat(splitSteps).isGreaterThan(steps);
    }

    @Test
    void canopiesShadeTheGroundAndTheRootsUnderThem() {
        CoverPlanner planner = new CoverPlanner(TestCover.FOOTPRINTS);
        CoverArea cover = new CoverArea();
        for (AreaGround a : areas(rule, SEED, 20)) {
            planner.plan(a, rules, SEED, cover);
            for (CoverTree t : cover.trees()) {
                if (rules.trees().get(t.kind()).canopy() == 0f) {
                    continue;
                }
                int sx = Math.round((t.x() - a.minX()) / GroundRule.SAMPLE_SPACING);
                int sz = Math.round((t.z() - a.minZ()) / GroundRule.SAMPLE_SPACING);
                assertThat(cover.shade(sx, sz)).isGreaterThan(0.9f);
                ModelInstances short_ = cover.grass(1);
                ByteBuffer b = short_.records(short_.count());
                float[] root = new float[3];
                Color ground = new Color();
                for (int i = 0; i < short_.count(); i++) {
                    int x = Math.round(InstanceRecord.x(b, i) / GroundRule.SAMPLE_SPACING);
                    int z = Math.round(InstanceRecord.z(b, i) / GroundRule.SAMPLE_SPACING);
                    if (x == sx && z == sz) {
                        assertThat(InstanceRecord.root(b, i, root)).isTrue();
                        GroundBuilder.groundColour(a, x, z, ground, new Color());
                        assertThat(root[1]).as("darker than the open ground").isLessThan(ground.g * 0.75f);
                        return;
                    }
                }
            }
        }
        throw new AssertionError("no tuft under a canopy");
    }

    @Test
    void aLowerDensityThinsTheSameTuftsAndLeftOutKindsLeaveTheirPointsBare() {
        AreaGround a = largest(areas(rule, SEED, 20));
        CoverPlanner planner = new CoverPlanner(TestCover.FOOTPRINTS);
        CoverArea full = new CoverArea();
        planner.plan(a, rules, SEED, full);
        int fullShort = full.grass(1).count();
        Set<Long> fullPlaces = places(full.grass(1));

        planner.setGrassDensity(0.5f);
        planner.setGrassKinds(Set.of("short"));
        CoverArea thin = new CoverArea();
        planner.plan(a, rules, SEED, thin);

        assertThat(thin.grass(0).count()).as("tall grass left out").isZero();
        assertThat(thin.grass(1).count()).isBetween((int) (fullShort * 0.45f), (int) (fullShort * 0.55f));
        assertThat(fullPlaces).containsAll(places(thin.grass(1)));
        assertThat(thin.trees()).as("trees always").isEqualTo(full.trees());
    }

    @Test
    void trunksAmongThePropsLetEveryAreaPassItsChecksAcrossTwoHundredSeeds() {
        Themes themes = TestGround.themes();
        ScatterRules scatter = TestScatter.forest();
        AtomicInteger areas = new AtomicInteger();
        AtomicInteger retried = new AtomicInteger();
        ConcurrentLinkedQueue<String> failures = new ConcurrentLinkedQueue<>();
        IntStream.range(0, 200).parallel().forEach(i -> {
            long seed = 5000L + i;
            GroundRule rule = new GroundRule(seed, themes);
            SectorLayout layout = TestGround.generator().generate(seed, 0, 0);
            Scatterer scatterer = new Scatterer(TestCover.FOOTPRINTS);
            CoverPlanner planner = new CoverPlanner(TestCover.FOOTPRINTS);
            AreaChecks checks = new AreaChecks();
            CheckReport report = new CheckReport();
            CoverArea cover = new CoverArea();
            Array<Scattered> out = new Array<>();
            for (int r = 0; r < layout.roomCount(); r++) {
                AreaGround a = TestScatter.area(rule, layout, r);
                planner.plan(a, rules, seed, cover);
                scatterer.prepare(a);
                scatterer.prepareNext(Long.MAX_VALUE);
                if (scatterer.checkGround(report) != AreaChecks.Failure.NONE) {
                    continue;   // ManySeedsTest covers the bare ground
                }
                int attempt = 0;
                for (; attempt <= GroundBuilder.MAX_ATTEMPT; attempt++) {
                    scatterer.begin(a, scatter, Scatterer.seed(seed, a.plan(), attempt), out);
                    for (CoverTree t : cover.trees()) {
                        if (t.radius() > 0f) {
                            scatterer.addFixed(t.asObstacle());
                        }
                    }
                    scatterer.planNext(Long.MAX_VALUE);
                    if (checks.check(a, out, report) == AreaChecks.Failure.NONE) {
                        break;
                    }
                }
                areas.incrementAndGet();
                if (attempt > 0) {
                    retried.incrementAndGet();
                }
                if (attempt > GroundBuilder.MAX_ATTEMPT) {
                    failures.add("seed " + seed + ", " + a.plan().name() + ": " + report);
                }
            }
        });
        System.out.println("CoverPlannerTest: " + areas + " areas with trees, " + retried + " needed a second attempt");
        assertThat(failures).isEmpty();
        assertThat(retried.get()).isLessThanOrEqualTo(areas.get() / 10);
    }

    private static AreaGround largest(List<AreaGround> areas) {
        AreaGround best = areas.get(0);
        for (AreaGround a : areas) {
            if (a.samplesX() * a.samplesZ() > best.samplesX() * best.samplesZ()) {
                best = a;
            }
        }
        return best;
    }

    private static byte[] bytes(ModelInstances m) {
        ByteBuffer b = m.records(m.count());
        byte[] out = new byte[m.count() * ModelInstances.RECORD_BYTES];
        b.get(0, out);
        return out;
    }

    private static Set<Long> places(ModelInstances m) {
        ByteBuffer b = m.records(m.count());
        Set<Long> set = new HashSet<>();
        for (int i = 0; i < m.count(); i++) {
            set.add((long) b.getInt(i * ModelInstances.RECORD_BYTES) << 16 | b.getShort(i * 16 + 4) & 0xFFFF);
        }
        return set;
    }

    private static Integer[] box(int[] v) {
        Integer[] out = new Integer[v.length];
        for (int i = 0; i < v.length; i++) {
            out[i] = v[i];
        }
        return out;
    }
}
