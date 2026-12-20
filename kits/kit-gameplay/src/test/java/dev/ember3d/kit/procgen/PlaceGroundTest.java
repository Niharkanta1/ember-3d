package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.render.InstanceRecord;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.scene3d.RoomModule;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Places set into generated ground (F3-090): flattened, carved or kept, and placed and turned by the generator. */
class PlaceGroundTest {

    static final long SEED = 42L;
    static final String SMALL = "{ 'ground': 'flatten', 'rim': 3, 'baseHeight': 0.5, 'footprint': [20, 20],"
            + " 'gates': [ { 'side': 'south', 'offset': 10 }, { 'side': 'north', 'offset': 10 } ] }";

    private static GroundRule rule(String... headers) {
        List<PlaceRules> rules = new ArrayList<>();
        for (int i = 0; i < headers.length; i++) {
            rules.add(TestPlaces.rules("map.p" + i, TestPlaces.map(headers[i], "")));
        }
        return new GroundRule(SEED, TestGround.themes(), Places.of(rules));
    }

    private static AreaPlan bare(AreaPlan p) {
        return new AreaPlan(p.sectorX(), p.sectorZ(), p.room(), p.theme(), p.minSampleX(), p.minSampleZ(),
                p.samplesX(), p.samplesZ(), p.gates(), p.paths(), p.hubXMm(), p.hubZMm(), p.hubHeightMm());
    }

    @Test
    void aFlattenPlaceIsLevelInsideItsRimAndTheGroundOutsideIsUnchanged() {
        GroundRule rule = rule(SMALL);
        AreaPlan plan = rule.placePlan("map.p0", TestGround.themes().get("forest"), 3, 5);
        AreaPlan.Place place = plan.place();
        assertThat(place.floorMm()).isEqualTo(plan.hubHeightMm() + 500);
        int[] with = GroundRuleTest.heights(rule, plan);
        int[] without = GroundRuleTest.heights(rule, bare(plan));
        int level = 0;
        int blended = 0;
        for (int z = 0; z < plan.samplesZ(); z++) {
            for (int x = 0; x < plan.samplesX(); x++) {
                int i = z * plan.samplesX() + x;
                int inside = place.insideMm((plan.minSampleX() + x) * 500, (plan.minSampleZ() + z) * 500);
                if (inside <= 0) {
                    assertThat(with[i]).as("outside the footprint").isEqualTo(without[i]);
                } else if (inside >= 3000) {
                    assertThat(with[i]).isEqualTo(place.floorMm());
                    level++;
                } else {
                    int lo = Math.min(without[i], place.floorMm());
                    int hi = Math.max(without[i], place.floorMm());
                    assertThat(with[i]).as("the rim lies between the ground and the floor").isBetween(lo, hi);
                    blended++;
                }
            }
        }
        assertThat(level).as("samples 3 m inside a 20 m footprint: 14 m square").isEqualTo(29 * 29);
        assertThat(blended).isPositive();
    }

    @Test
    void aCarvePlaceSitsInItsHollowAndAKeepPlaceLeavesTheGround() {
        GroundRule rule = rule("{ 'ground': 'carve', 'depth': 2.5, 'rim': 0, 'footprint': [32, 32], 'gates': ["
                + " { 'side': 'east', 'offset': 16 } ] }", "{ 'ground': 'keep', 'footprint': [32, 32], 'gates': ["
                + " { 'side': 'east', 'offset': 16 } ] }");
        AreaPlan carve = rule.placePlan("map.p0", TestGround.themes().get("ruins"), 0, 0);
        int[] hollow = GroundRuleTest.heights(rule, carve);
        int middle = carve.samplesZ() / 2 * carve.samplesX() + carve.samplesX() / 2;
        assertThat(hollow[middle]).isEqualTo(carve.place().floorMm() - 2500);
        AreaPlan keep = rule.placePlan("map.p1", TestGround.themes().get("ruins"), 0, 0);
        assertThat(GroundRuleTest.heights(rule, keep)).isEqualTo(GroundRuleTest.heights(rule, bare(keep)));
        AreaGround ground = AreaGround.of(rule, keep);
        assertThat(ground.inPlace(middle % keep.samplesX(), middle / keep.samplesX())).isTrue();
    }

    @Test
    void theHeightsWithAPlaceHashToAFixedValue() {
        GroundRule rule = rule(SMALL, "{ 'ground': 'carve', 'depth': 3, 'rim': 6, 'footprint': [60, 28], 'gates': ["
                + " { 'side': 'west', 'offset': 14 }, { 'side': 'east', 'offset': 14 } ] }");
        long flatten = GroundRuleTest.hash(GroundRuleTest.heights(rule,
                rule.placePlan("map.p0", TestGround.themes().get("forest"), 3, 5)));
        long carve = GroundRuleTest.hash(GroundRuleTest.heights(rule,
                rule.placePlan("map.p1", TestGround.themes().get("quarry"), -2, 7)));
        assertThat(GroundRule.VERSION).as("raise VERSION and these hashes together").isEqualTo(1);
        assertThat(flatten).isEqualTo(FLATTEN);
        assertThat(carve).isEqualTo(CARVE);
    }

    static final long FLATTEN = 7638918398959512409L;
    static final long CARVE = -6749094643669925094L;

    @Test
    void theGeneratorPlacesAndTurnsPlacesAndScatteringLeavesThemFree() {
        String arena = SMALL.replace("'gates': [ { 'side': 'south', 'offset': 10 }, { 'side': 'north', 'offset': 10 } ]",
                "'role': 'arena', 'gates': [ { 'side': 'south', 'offset': 10 } ]");
        PlaceRules rules = TestPlaces.rules("map.arena", TestPlaces.map(arena, ""));
        GroundRule rule = new GroundRule(SEED, TestGround.themes(), Places.of(List.of(rules)));
        List<RoomModule> modules = new ArrayList<>(TestGround.modules());
        modules.add(rules.module());
        SectorGenerator generator = new SectorGenerator(TestModules.rules("""
                { "version": 1, "grid": 6, "rooms": [9, 13],
                  "modules": ["area.camp", "area.cross", "area.bend", "area.pass", "area.fork", "map.arena"],
                  "specials": [ { "role": "arena", "place": "deepest" } ] }
                """), modules);
        int[] turns = new int[4];
        Scatterer scatterer = new Scatterer(TestScatter.FOOTPRINTS);
        CoverPlanner planner = new CoverPlanner(TestCover.FOOTPRINTS);
        Array<Scattered> scattered = new Array<>();
        CoverArea cover = new CoverArea();
        int[] outside = new int[3];   // props, tufts and trees set beside the places
        for (int s = 0; s < 12; s++) {
            SectorLayout layout = generator.generate(SEED, s, 0);
            for (int room = 0; room < layout.roomCount(); room++) {
                AreaPlan plan = rule.plan(layout, room);
                if (plan.place() == null) {
                    continue;
                }
                turns[plan.place().turns()]++;
                Vector3 middle = plan.place().toWorld(10f, 0f, 10f, new Vector3());
                float cx = plan.minX() + (plan.samplesX() - 1) * GroundRule.SAMPLE_SPACING / 2f;
                float cz = plan.minZ() + (plan.samplesZ() - 1) * GroundRule.SAMPLE_SPACING / 2f;
                assertThat(middle.x).isEqualTo(cx);
                assertThat(middle.z).isEqualTo(cz);
                AreaPlan.Gate gate = plan.gates().get(0);
                Vector3 south = plan.place().toWorld(10f, 0f, 0f, new Vector3());
                assertThat(Math.abs(gate.xMm() / 1000f - south.x) + Math.abs(gate.zMm() / 1000f - south.z))
                        .as("the gate lies straight out from the footprint's south edge").isEqualTo(6f);
                AreaGround ground = AreaGround.of(rule, plan);
                int in = 0;
                for (int z = 0; z < ground.samplesZ(); z++) {
                    for (int x = 0; x < ground.samplesX(); x++) {
                        in += ground.inPlace(x, z) ? 1 : 0;
                    }
                }
                assertThat(in).isEqualTo(41 * 41);
                scatterer.plan(ground, TestScatter.forest(), Scatterer.seed(SEED, plan, 0), scattered);
                for (Scattered p : scattered) {
                    assertThat(inPlace(ground, p.x(), p.z(), p.radius())).as("a prop in the footprint").isFalse();
                    outside[0]++;
                }
                planner.plan(ground, TestCover.forest(), SEED, cover);
                for (int k = 0; k < cover.grassKinds(); k++) {
                    ModelInstances m = cover.grass(k);
                    ByteBuffer b = m.records(m.count());
                    for (int i = 0; i < m.count(); i++) {
                        assertThat(ground.inPlace(Math.round(InstanceRecord.x(b, i) / GroundRule.SAMPLE_SPACING),
                                Math.round(InstanceRecord.z(b, i) / GroundRule.SAMPLE_SPACING)))
                                .as("a tuft in the footprint").isFalse();
                        outside[1]++;
                    }
                }
                for (CoverTree t : cover.trees()) {
                    assertThat(inPlace(ground, t.x(), t.z(), 0f)).as("a tree in the footprint").isFalse();
                    outside[2]++;
                }
            }
        }
        // trees too are kept off the footprint above, but its 6 m margins by the gate's path leave them no room
        assertThat(outside[0]).as("props beside the places").isPositive();
        assertThat(outside[1]).as("grass beside the places").isPositive();
        assertThat(turns[0] + turns[1] + turns[2] + turns[3]).isEqualTo(12);
        assertThat(java.util.Arrays.stream(turns).filter(t -> t > 0).count()).as("turned more than one way")
                .isGreaterThan(1);
    }

    /** Whether a thing at world (x, z) stands on the footprint's samples, its own sample or one within its radius. */
    private static boolean inPlace(AreaGround ground, float x, float z, float radius) {
        float sx = (x - ground.minX()) / GroundRule.SAMPLE_SPACING;
        float sz = (z - ground.minZ()) / GroundRule.SAMPLE_SPACING;
        int r = (int) Math.floor(radius / GroundRule.SAMPLE_SPACING);
        for (int dz = -r; dz <= r; dz++) {
            for (int dx = -r; dx <= r; dx++) {
                int ix = Math.round(sx) + dx;
                int iz = Math.round(sz) + dz;
                if (ix >= 0 && iz >= 0 && ix < ground.samplesX() && iz < ground.samplesZ()
                        && (dx * dx + dz * dz) * GroundRule.SAMPLE_SPACING * GroundRule.SAMPLE_SPACING
                        <= radius * radius && ground.inPlace(ix, iz)) {
                    return true;
                }
            }
        }
        return false;
    }

}
