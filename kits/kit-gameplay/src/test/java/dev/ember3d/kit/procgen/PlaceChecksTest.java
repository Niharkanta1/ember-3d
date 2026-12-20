package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A place's checks over its sample ground (F3-090): a floor over a floor, a gate cut off, a platform outside. The place
 * is a 32 m flatten arena with gates south and north, its rim 12 m so that the paths' ground blends gently into the
 * floor; positions are map metres from its -X, -Z corner, heights from the floor.
 */
class PlaceChecksTest {

    static final String ARENA = "{ 'ground': 'flatten', 'rim': 12, 'footprint': [32, 32], 'gates': ["
            + " { 'side': 'south', 'offset': 16 }, { 'side': 'north', 'offset': 16 } ] }";
    /** A wall across the whole arena, 6 m high and as deep into the ground. */
    static final String WALL = TestPlaces.box("wall", 16f, 0f, 16f, 16f, 6f, 1f);

    private final PlaceChecks checks = new PlaceChecks(TestPlaces.SOLIDS);

    private PlaceChecks.Failure check(String objects) {
        return check(ARENA, objects);
    }

    private PlaceChecks.Failure check(String header, String objects) {
        JsonValue map = TestPlaces.map(header, objects);
        PlaceRules rules = TestPlaces.rules("map.arena", map);
        GroundRule rule = new GroundRule(42L, TestGround.themes(), Places.of(List.of(rules)));
        for (String theme : new String[] {"forest", "quarry", "ruins"}) {
            AreaGround sample = AreaGround.of(rule, rule.placePlan("map.arena", TestGround.themes().get(theme), 2, 3));
            PlaceChecks.Failure f = checks.check(TestPlaces.read("map.arena", map), sample);
            if (f != PlaceChecks.Failure.NONE) {
                return f;
            }
        }
        return PlaceChecks.Failure.NONE;
    }

    @Test
    void pillarsOnTheFloorPass() {
        assertThat(check(TestPlaces.box("pillar-1", 8f, 2f, 8f, 0.5f, 2f, 0.5f) + ", "
                + TestPlaces.box("pillar-2", 24f, 2f, 24f, 0.5f, 2f, 0.5f) + ", "
                + TestPlaces.box("crate", 20f, 0.4f, 10f, 0.4f, 0.4f, 0.4f))).isEqualTo(PlaceChecks.Failure.NONE);
        assertThat(checks.problems()).isEmpty();
    }

    @Test
    void aDeckOverTheFloorIsAFloorOverAFloor() {
        assertThat(check(TestPlaces.box("deck", 16f, 3f, 24f, 5f, 0.2f, 3f))).isEqualTo(
                PlaceChecks.Failure.FLOOR_OVER_FLOOR);
        assertThat(checks.problems()).first().asString().startsWith("map.arena: a floor at ")
                .contains("lies above one at");
    }

    @Test
    void aWallAcrossCutsTheGatesOffAndLiftsOverItJoinThemAgain() {
        assertThat(check(WALL)).isEqualTo(PlaceChecks.Failure.GATE_UNREACHABLE);
        assertThat(checks.problems()).singleElement().asString()
                .contains("gate 1 (north) is not reached on foot from gate 0 (south)");
        assertThat(check(WALL + ", " + TestPlaces.lift("lift-south", 16f, 0.1f, 14f, 1f, 0.1f, 1f, 0f, 6f, 0f)
                + ", " + TestPlaces.lift("lift-north", 16f, 0.1f, 18f, 1f, 0.1f, 1f, 0f, 6f, 0f)))
                .isEqualTo(PlaceChecks.Failure.NONE);
    }

    @Test
    void aPlatformGoingOutOfTheFootprintOrWithoutPointsIsRefused() {
        assertThat(check(TestPlaces.lift("ferry", 16f, 0.1f, 8f, 1f, 0.1f, 1f, 0f, 0f, 30f)))
                .isEqualTo(PlaceChecks.Failure.PLATFORM_OUTSIDE);
        assertThat(checks.problems()).singleElement().asString().contains("platform \"ferry\" at point 1 of its way")
                .contains("reaches outside the footprint (0 to 32, 0 to 32 m)");
        assertThat(check("{ 'name': 'raft', 'position': [16, 0.1, 8], 'set': { 'Box.half': [1, 0.1, 1],"
                + " 'Mover.path': 'river' } }, { 'name': 'river-1', 'position': [16, 0.1, 31.5], 'set': {"
                + " 'Point.path': 'river', 'Point.order': 1 } }")).isEqualTo(PlaceChecks.Failure.PLATFORM_OUTSIDE);
        assertThat(check("{ 'name': 'raft', 'position': [16, 0.1, 8], 'set': { 'Box.half': [1, 0.1, 1],"
                + " 'Mover.path': 'none' } }")).isEqualTo(PlaceChecks.Failure.PLATFORM_OUTSIDE);
        assertThat(checks.problems()).singleElement().asString().contains("which has no points");
    }

    @Test
    void aPlaceUnderTheThemesWaterIsSwumNotWalked() {
        JsonValue map = TestPlaces.map(ARENA, "");
        PlaceRules rules = TestPlaces.rules("map.arena", map);
        Theme dry = TestGround.themes().get("forest");
        GroundRule rule = new GroundRule(42L, Themes.of(dry), Places.of(List.of(rules)));
        AreaGround sample = AreaGround.of(rule, rule.placePlan("map.arena", dry, 2, 3));
        assertThat(checks.check(TestPlaces.read("map.arena", map), sample)).isEqualTo(PlaceChecks.Failure.NONE);
        float floor = sample.height(sample.samplesX() / 2, sample.samplesZ() / 2);
        Theme wet = Theme.parse("forest", new JsonReader().parse(TestGround.FOREST.replace("\"waterLevel\": -0.5",
                "\"waterLevel\": " + (floor + AreaChecks.MAX_WADE + 0.3f))), "wet");
        GroundRule wetRule = new GroundRule(42L, Themes.of(wet), Places.of(List.of(rules)));
        AreaGround flooded = AreaGround.of(wetRule, wetRule.placePlan("map.arena", wet, 2, 3));
        assertThat(flooded.height(flooded.samplesX() / 2, flooded.samplesZ() / 2)).isEqualTo(floor);
        assertThat(checks.check(TestPlaces.read("map.arena", map), flooded))
                .as("the floor is deeper under water than wading").isEqualTo(PlaceChecks.Failure.GATE_UNREACHABLE);
    }

    @Test
    void aCarvedPlaceNeedsItsOwnFloorAndRequireNamesThePlace() {
        String pit = "{ 'ground': 'carve', 'depth': 5, 'rim': 2, 'footprint': [32, 32], 'gates': ["
                + " { 'side': 'south', 'offset': 16 }, { 'side': 'north', 'offset': 16 } ] }";
        assertThat(check(pit, "")).isEqualTo(PlaceChecks.Failure.GATE_UNREACHABLE);
        JsonValue map = TestPlaces.map(pit, "");
        PlaceRules rules = TestPlaces.rules("map.pit", map);
        GroundRule rule = new GroundRule(42L, TestGround.themes(), Places.of(List.of(rules)));
        AreaGround sample = AreaGround.of(rule, rule.placePlan("map.pit", TestGround.themes().get("forest"), 2, 3));
        ProcgenException e = catchThrowableOfType(ProcgenException.class,
                () -> checks.require(TestPlaces.read("map.pit", map), sample));
        assertThat(e.getMessage()).contains("map.pit").contains("GATE_UNREACHABLE");
        assertThat(e.problems()).singleElement().asString().contains(" at (");
    }
}
