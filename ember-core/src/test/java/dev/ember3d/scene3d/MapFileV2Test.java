package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Version 2 of the map format (F3-090): a place header, and version 1 maps read unchanged. */
class MapFileV2Test {

    private final List<String> problems = new ArrayList<>();

    private MapFile read(String text) {
        problems.clear();
        JsonValue json = new JsonReader().parse(text.replace('\'', '"'));
        return MapFile.read("map.arena", json, problems);
    }

    @Test
    void aVersionTwoMapKeepsItsPlaceAsWritten() {
        MapFile map = read("{ 'version': 2, 'environment': 'env.quarry', 'place': { 'ground': 'flatten', 'rim': 4,"
                + " 'footprint': [32, 32] }, 'objects': [ { 'name': 'pillar-1', 'prefab': 'prefab.pillar',"
                + " 'position': [8, 0, 8] } ] }");
        assertThat(problems).isEmpty();
        assertThat(map.version()).isEqualTo(2);
        assertThat(map.place().getString("ground")).isEqualTo("flatten");
        assertThat(map.place().get("footprint").asFloatArray()).containsExactly(32f, 32f);
        assertThat(map.objects()).extracting(MapFile.MapObject::name).containsExactly("pillar-1");
    }

    @Test
    void aVersionOneMapReadsAsBeforeAndIsNoPlace() {
        MapFile map = read("{ 'version': 1, 'base': 'model.yard', 'objects': [ { 'name': 'crate', 'prefab':"
                + " 'prefab.crate', 'position': [1, 0, 2] } ] }");
        assertThat(problems).isEmpty();
        assertThat(map.version()).isEqualTo(1);
        assertThat(map.place()).isNull();
        assertThat(map.base()).isEqualTo("model.yard");
        assertThat(map.objects().get(0).position().z).isEqualTo(2f);
    }

    @Test
    void aPlaceInAVersionOneMapOrNotAnObjectIsLeftOutWithAProblem() {
        assertThat(read("{ 'version': 1, 'place': { 'ground': 'keep' }, 'objects': [] }").place()).isNull();
        assertThat(problems).containsExactly("map.arena: \"place\" needs version 2 (the file says 1); it is left out");
        assertThat(read("{ 'version': 2, 'place': 'flatten', 'objects': [] }").place()).isNull();
        assertThat(problems).singleElement().asString().contains("\"place\" must be an object");
    }
}
