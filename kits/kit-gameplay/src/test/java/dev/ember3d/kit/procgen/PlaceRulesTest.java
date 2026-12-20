package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Reading a place's header (F3-090) and the module the generator places. */
class PlaceRulesTest {

    static final String ARENA = "{ 'ground': 'flatten', 'rim': 4, 'baseHeight': 0, 'role': 'boss', 'weight': 1,"
            + " 'footprint': [32, 32], 'gates': [ { 'side': 'south', 'offset': 16 } ] }";

    private static java.util.List<String> problems(String place, String objects) {
        return catchThrowableOfType(ProcgenException.class,
                () -> TestPlaces.rules("map.x", TestPlaces.map(place, objects))).problems();
    }

    @Test
    void theWorkedExampleIsABossAreaOfOneCellWithItsGateSouth() {
        PlaceRules r = TestPlaces.rules("map.arena", TestPlaces.map(ARENA,
                "{ 'name': 'pillar-1', 'prefab': 'prefab.pillar', 'position': [8, 0, 8] }"));
        assertThat(r.ground).isEqualTo(PlaceRules.Ground.FLATTEN);
        assertThat(r.rim).isEqualTo(4f);
        assertThat(r.gates).containsExactly(new PlaceGate(RoomGrid.MINUS_Z, 16f));
        RoomModule m = r.module();
        assertThat(m.asset()).isEqualTo("map.arena");
        assertThat(m.role()).isEqualTo("boss");
        assertThat(m.width()).isEqualTo(1);
        assertThat(m.depth()).isEqualTo(1);
        assertThat(m.tags()).containsExactly(PlaceRules.TAG);
        assertThat(m.socketCount()).isEqualTo(1);
        assertThat(m.socket(0).side()).isEqualTo(RoomGrid.MINUS_Z);
        assertThat(m.socket(0).tag()).isEqualTo(AreaModules.GATE_TAG);
    }

    @Test
    void aSmallerFootprintSitsInTheMiddleOfWholeCells() {
        PlaceRules r = TestPlaces.rules("map.yard", TestPlaces.map("{ 'ground': 'carve', 'depth': 3,"
                + " 'footprint': [40, 20], 'gates': [ { 'side': 'north', 'offset': 36 }, { 'side': 'west',"
                + " 'offset': 10 }, { 'side': '-Z', 'offset': 4 } ] }", ""));
        RoomModule m = r.module();
        assertThat(m.width()).isEqualTo(2);
        assertThat(m.depth()).isEqualTo(1);
        assertThat(m.socket(0).cellX()).as("north at 36 m: the second cell").isEqualTo(1);
        assertThat(m.socket(0).side()).isEqualTo(RoomGrid.PLUS_Z);
        assertThat(m.socket(1).side()).isEqualTo(RoomGrid.MINUS_X);
        assertThat(m.socket(2).cellX()).isZero();
        assertThat(r.depth).isEqualTo(3f);
        assertThat(r.role).isEqualTo("normal");
    }

    @Test
    void mistakesAreNamed() {
        assertThat(problems("{ 'footprint': [32, 32], 'gates': [ { 'side': 'south', 'offset': 16 } ], 'size': 1 }",
                "")).anySatisfy(p -> assertThat(p).contains("\"ground\" is required"))
                .anySatisfy(p -> assertThat(p).contains("unknown key \"size\""));
        assertThat(problems("{ 'ground': 'flatten', 'footprint': [100, 32], 'gates': [ { 'side': 'south',"
                + " 'offset': 16 } ] }", "")).singleElement().asString().contains("at most 96 m");
        assertThat(problems("{ 'ground': 'flatten', 'footprint': [32, 32], 'gates': [ { 'side': 'south',"
                + " 'offset': 40 } ] }", "")).singleElement().asString()
                .contains("gate 0 (south, offset 40.0 m)").contains("off the footprint's south edge");
        assertThat(problems("{ 'ground': 'flatten', 'footprint': [40, 20], 'gates': [ { 'side': 'north',"
                + " 'offset': 20 } ] }", "")).singleElement().asString()
                .contains("not at the middle of a 32 m cell edge").contains("offsets that are: 4, 36");
        assertThat(problems("{ 'ground': 'flatten', 'footprint': [32, 32], 'gates': [ { 'side': 'up',"
                + " 'offset': 16 } ] }", "")).singleElement().asString().contains("north, east, south or west");
        assertThat(problems(ARENA, "{ 'name': 'stray', 'prefab': 'prefab.pillar', 'position': [40, 0, 8] }"))
                .singleElement().asString().contains("object \"stray\"").contains("outside the footprint");
        assertThat(problems("{ 'ground': 'flatten', 'footprint': [32, 32], 'gates': [ { 'side': 'south',"
                + " 'offset': 16 }, { 'side': 'south', 'offset': 16 } ] }", "")).isNotEmpty();
    }

    @Test
    void aThemeTagsTheModuleAsAnAreaTagDoes() {
        PlaceRules r = TestPlaces.rules("map.ruin", TestPlaces.map("{ 'ground': 'keep', 'footprint': [32, 32],"
                + " 'theme': 'ruins', 'gates': [ { 'side': 'south', 'offset': 16 } ] }", ""));

        assertThat(r.theme).isEqualTo("ruins");
        assertThat(r.module().tags()).containsExactly(PlaceRules.TAG, "theme:ruins");
        assertThat(TestPlaces.rules("map.arena", TestPlaces.map(ARENA, "")).module().tags())
                .containsExactly(PlaceRules.TAG);
        assertThat(problems("{ 'ground': 'keep', 'footprint': [32, 32], 'theme': 3,"
                + " 'gates': [ { 'side': 'south', 'offset': 16 } ] }", ""))
                .contains("map.x: \"theme\" must be a theme's ID");
    }

    @Test
    void placesAreNamedByAreasJson() {
        JsonValue areas = TestPlaces.json("{ 'version': 1, 'places': ['map.arena'], 'areas': [] }");
        Places places = Places.read(areas, "areas.json", Map.of("map.arena", TestPlaces.map(ARENA, ""))::get);
        assertThat(places.list()).extracting(p -> p.id).containsExactly("map.arena");
        assertThat(places.modules()).extracting(RoomModule::asset).containsExactly("map.arena");
        assertThat(Places.read(TestPlaces.json("{ 'version': 1 }"), "a", id -> null)).isSameAs(Places.NONE);
        assertThat(catchThrowableOfType(ProcgenException.class, () -> Places.read(
                TestPlaces.json("{ 'places': ['map.gone'] }"), "areas.json", id -> null)).problems())
                .containsExactly("areas.json: the place \"map.gone\" is not loaded");
    }
}
