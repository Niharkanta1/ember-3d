package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Version 3 of the map format (F3-104): objects with parents. */
class MapFileParentsTest {

    private final List<String> problems = new ArrayList<>();

    private MapFile read(int version, String objects) {
        problems.clear();
        return MapFile.read("map.camp", new JsonReader().parse(("{ 'version': " + version + ", 'objects': [" + objects
                + "] }").replace('\'', '"')), problems);
    }

    private static Vector3 at(MapFile map, int index) {
        return map.worldPose(map.objects().get(index), new Matrix4()).getTranslation(new Vector3());
    }

    @Test
    void aPoseIsRelativeToTheParentsWhereverItIsInTheFile() {
        MapFile map = read(3, "{ 'name': 'pot', 'parent': 'tent', 'position': [0, 0, 1] },"
                + "{ 'name': 'tent', 'parent': 'camp', 'position': [2, 0, 0], 'scale': 2 },"
                + "{ 'name': 'camp', 'position': [10, 0, 4], 'rotation': [90, 0, 0] }, { 'name': 'tree' }");
        assertThat(problems).isEmpty();
        assertThat(at(map, 2)).isEqualTo(new Vector3(10f, 0f, 4f));
        assertThat(at(map, 1).epsilonEquals(10f, 0f, 2f, 1e-4f)).isTrue();
        assertThat(at(map, 0).epsilonEquals(12f, 0f, 2f, 1e-4f)).as("%s", at(map, 0)).isTrue();

        assertThat(map.objects().get(0).position()).as("as written").isEqualTo(new Vector3(0f, 0f, 1f));
        MapFile.MapObject placed = map.placed().get(0);
        assertThat(placed.position().epsilonEquals(12f, 0f, 2f, 1e-4f)).isTrue();
        assertThat(placed.scale().epsilonEquals(2f, 2f, 2f, 1e-4f)).isTrue();
        assertThat(placed.rotation().getYaw()).isBetween(89.9f, 90.1f);
        assertThat(map.placed()).extracting(MapFile.MapObject::name).containsExactly("pot", "tent", "camp", "tree");
    }

    @Test
    void withoutParentsNothingIsWorkedOut() {
        MapFile map = read(2, "{ 'name': 'a', 'position': [1, 2, 3] }");
        assertThat(map.placed()).isSameAs(map.objects());
        assertThat(at(map, 0)).isEqualTo(new Vector3(1f, 2f, 3f));
    }

    @Test
    void whatHasNoPlaceIsLeftOutByName() {
        assertThat(read(3, "{ 'name': 'a', 'parent': 'gone' }, { 'name': 'b', 'parent': 'a' }, { 'name': 'c' }")
                .objects()).extracting(MapFile.MapObject::name).containsExactly("c");
        assertThat(problems).containsExactly(
                "map.camp, object \"a\": the map has no object \"gone\" to be its parent",
                "map.camp, object \"b\": its parent \"a\" cannot be used");

        assertThat(read(3, "{ 'name': 'a', 'parent': 'b' }, { 'name': 'b', 'parent': 'a' },"
                + "{ 'name': 'c', 'parent': 'a' }, { 'name': 'd', 'parent': 'd' }").objects()).isEmpty();
        assertThat(problems).hasSize(4).anyMatch(p -> p.contains("\"a\": is its own parent, over \"b\""))
                .anyMatch(p -> p.contains("\"d\": is its own parent"));

        assertThat(read(3, "{ 'name': 'a', 'scale': [2, 1, 1] }, "
                + "{ 'name': 'b', 'parent': 'a', 'rotation': [45, 0, 0] },"
                + "{ 'name': 'c', 'parent': 'a', 'rotation': [90, 0, 0] }").objects()).hasSize(2);
        assertThat(problems).singleElement().asString().contains("\"b\": is turned below an uneven scale");
    }

    @Test
    void wrongValuesAndOlderVersionsAreNamed() {
        assertThat(read(2, "{ 'name': 'a' }, { 'name': 'b', 'parent': 'a', 'position': [1, 0, 0] }").objects())
                .hasSize(2).allMatch(o -> o.parent() == null);
        assertThat(problems).containsExactly(
                "map.camp, object \"b\": \"parent\" needs version 3 (the file says 2); it is left out");
        assertThat(read(3, "{ 'name': 'a', 'parent': 5 }").objects()).isEmpty();
        assertThat(problems).singleElement().asString().contains("\"parent\" must be text");
        assertThat(read(3, "{ 'name': 'a', 'attached': true }").objects().get(0).attached()).isFalse();
        assertThat(problems).singleElement().asString().contains("\"attached\" needs a \"parent\"");
        read(3, "{ 'name': 'a' }, { 'name': 'b', 'parent': 'a', 'attached': 'yes' }");
        assertThat(problems).singleElement().asString().contains("\"attached\" must be true or false");
    }

    @Test
    void aVeryDeepChainIsRead() {
        StringBuilder objects = new StringBuilder("{ 'name': 'o0' }");
        for (int i = 1; i < 5000; i++) {
            objects.insert(0, "{ 'name': 'o" + i + "', 'parent': 'o" + (i - 1) + "', 'position': [1, 0, 0] },");
        }
        MapFile map = read(3, objects.toString());
        assertThat(problems).isEmpty();
        assertThat(at(map, 0).x).isEqualTo(4999f);
    }
}
