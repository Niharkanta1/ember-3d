package dev.ember3d.scene3d;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Reading map files and the mistakes in them (F3-057), without a world or assets. */
class MapFileTest {

    private final List<String> problems = new ArrayList<>();

    private static JsonValue json(String text) {
        return new JsonReader().parse(text.replace('\'', '"'));
    }

    private MapFile read(String objects) {
        problems.clear();
        return MapFile.read("map.yard", json("{ 'version': 1, 'objects': [" + objects + "] }"), Set.of(), problems);
    }

    /** The only problem of a map with this one object; whether the object stays is checked too. */
    private String problem(String object, boolean stays) {
        assertThat(read(object).objects()).as(object).hasSize(stays ? 1 : 0);
        assertThat(problems).as(object).hasSize(1);
        return problems.get(0);
    }

    @Test
    void defaultsAndOneNumberAsScale() {
        MapFile map = read("{ 'name': 'a' }, { 'name': 'b', 'position': [1, 2.5, -3], 'rotation': [90, 0, 0], "
                + "'scale': 2, 'model': 'model.crate' }");

        assertThat(problems).isEmpty();
        assertThat(map.base()).isNull();
        MapFile.MapObject a = map.objects().get(0);
        assertThat(a.position()).isEqualTo(new Vector3());
        assertThat(a.rotation().isIdentity()).isTrue();
        assertThat(a.scale()).isEqualTo(new Vector3(1f, 1f, 1f));
        assertThat(a.properties()).isEqualTo("{}");
        MapFile.MapObject b = map.objects().get(1);
        assertThat(b.position()).isEqualTo(new Vector3(1f, 2.5f, -3f));
        assertThat(b.rotation().getYaw()).isCloseTo(90f, within(0.01f));
        assertThat(b.scale()).isEqualTo(new Vector3(2f, 2f, 2f));
        assertThat(b.model()).isEqualTo("model.crate");
    }

    @Test
    void propertiesAreTheFlatTextOfAGltfNode() {
        MapFile map = read("{ 'name': 'a', 'prefab': 'prefab.box', 'set': { 'Outline.width': 5 }, "
                + "'properties': { 'note': 'a \\'b\\'', 'list': [1, 2], 'on': true, 'more': { 'x': null } } }");

        assertThat(problems).isEmpty();
        JsonValue flat = new JsonReader().parse(map.objects().get(0).properties());
        assertThat(flat.getString("prefab")).isEqualTo("prefab.box");
        assertThat(flat.getInt("Outline.width")).isEqualTo(5);
        assertThat(flat.getString("note")).isEqualTo("a \"b\"");
        assertThat(flat.get("list").asIntArray()).containsExactly(1, 2);
        assertThat(flat.getBoolean("on")).isTrue();
        assertThat(flat.get("more").get("x").isNull()).isTrue();
    }

    @Test
    void mistakesThatLeaveTheObjectOut() {
        assertThat(problem("{ 'prefab': 'p' }", false)).isEqualTo("map.yard, object 1: \"name\" is required");
        assertThat(problem("5", false)).startsWith("map.yard, object 1: must be an object");
        assertThat(problem("{ 'name': 'a', 'prefab': 'p', 'model': 'm' }", false))
                .isEqualTo("map.yard, object \"a\": has both \"prefab\" and \"model\"; use one");
        assertThat(problem("{ 'name': 'a', 'position': [1, 2] }", false))
                .isEqualTo("map.yard, object \"a\": \"position\" must be [x, y, z]");
        assertThat(problem("{ 'name': 'a', 'rotation': 90 }", false)).endsWith("must be [yaw, pitch, roll]");
        assertThat(problem("{ 'name': 'a', 'scale': 0 }", false)).endsWith("\"scale\" must be above 0");
        assertThat(problem("{ 'name': 'a', 'scale': [1, -1, 1] }", false)).endsWith("\"scale\" must be above 0");
        assertThat(problem("{ 'name': 'a', 'scale': 'big' }", false)).endsWith("must be [x, y, z] or one number");
        assertThat(problem("{ 'name': 'a', 'spawn': 3 }", false)).endsWith("\"spawn\" must be text");
        assertThat(problem("{ 'name': 'a', 'prefab': 'p', 'set': { 'max': 3 } }", false))
                .isEqualTo("map.yard, object \"a\": \"max\": write Component.field");
    }

    @Test
    void mistakesThatKeepTheObject() {
        assertThat(problem("{ 'name': 'a', 'postion': [1, 2, 3] }", true))
                .startsWith("map.yard, object \"a\": unknown key \"postion\" (known: name, position, ");
        assertThat(problem("{ 'name': 'a', 'prefab': 'p', 'collider': 'box' }", true))
                .endsWith("\"collider\" is not used with \"prefab\"; set Collider fields instead");
        assertThat(problem("{ 'name': 'a', 'properties': { 'spawn': 'x' } }", true))
                .endsWith("\"spawn\" in \"properties\" belongs to the object itself");
        assertThat(problem("{ 'name': 'a', 'properties': { 'Outline.width': 1 } }", true))
                .endsWith("\"Outline.width\" in \"properties\" belongs in \"set\"");
        assertThat(problem("{ 'name': 'a', 'set': [] }", true)).contains("\"set\" must be an object");
    }

    @Test
    void aNameIsUsedOnce() {
        assertThat(read("{ 'name': 'a' }, { 'name': 'a', 'spawn': 'x' }").objects()).hasSize(1);
        assertThat(problems).containsExactly("map.yard, object \"a\": another object has the same name");
    }

    @Test
    void aFileThatIsNoMapIsRefused() {
        for (String[] each : new String[][] {
                {"{ 'version': 1 }", "\"objects\" is required"},
                {"{ 'objects': [] }", "\"version\" is required"},
                {"{ 'version': 6, 'objects': [] }", "version 6 is not supported (current is 5)"},
                {"[1]", "\"objects\" is required"},
                {"", "\"objects\" is required"}}) {
            LevelException e = catchThrowableOfType(LevelException.class,
                    () -> MapFile.read("map.yard", json(each[0]), Set.of(), problems));
            assertThat(e.problems()).as(each[0]).anyMatch(p -> p.startsWith("map.yard: " + each[1]));
        }
        assertThat(problems).isEmpty();
        MapFile.read("map.yard", json("{ 'version': 1, 'base': 4, 'extra': 1, 'objects': [] }"), Set.of(), problems);
        assertThat(problems).containsExactlyInAnyOrder("map.yard: \"base\" must be text",
                "map.yard: unknown key \"extra\" (known: version, base, environment, objects, place (version 2), "
                        + "tiles (version 4), terrain (version 5))");
    }
}
