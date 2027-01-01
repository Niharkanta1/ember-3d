package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.ecs.Transform;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The open map as JSON, its edits and its layout (F3-058). */
class MapDocumentTest {

    static final String YARD = """
            {
              "version": 1,
              "base": "room.yard",
              "objects": [
                { "name": "crate-1", "prefab": "prefab.crate", "position": [2, 0, 0], "set": { "Outline.width": 4 } },
                { "name": "crate-2", "prefab": "prefab.crate", "position": [4, 0, 0], "rotation": [90, 0, 0], "scale": 2 },
                { "name": "start", "spawn": "player" },
                { "name": "lamp", "position": [0, 3, 0],
                  "set": { "PointLight.range": 8, "PointLight.color": "#FFCC88FF" },
                  "properties": { "trigger": "lamp", "steps": [1, 2, 3], "more": { "on": true, "times": 2.5 } } }
              ]
            }
            """;

    private final MapDocument map = new MapDocument("map.yard", json(YARD));
    private final EditHistory history = new EditHistory(200);
    private final Schema schema = new Schema(new ComponentRegistry());

    static JsonValue json(String text) {
        return new JsonReader().parse(text);
    }

    private MapDocument.Item item(String name) {
        return map.state().items().stream().filter(i -> i.name().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void theLayoutKeepsAMapAsItWasWritten() {
        assertThat(MapFiles.text(map.json())).isEqualTo(YARD);
        assertThat(MapFiles.text(MapDocument.empty(null)))
                .isEqualTo("{\n  \"version\": 1,\n  \"objects\": []\n}\n");
        assertThat(MapDocument.isMap(map.json())).isTrue();
        assertThat(MapDocument.isMap(json("{\"version\": 1, \"components\": {}}"))).isFalse();
    }

    @Test
    void theEnvironmentStaysBesideTheBaseAndCanBeChanged() {
        String dusk = YARD.replace("  \"objects\"", "  \"environment\": \"env.dusk\",\n  \"objects\"");
        assertThat(MapFiles.text(new MapDocument("map.yard", json(dusk)).json())).isEqualTo(dusk);

        MapDocument.State before = map.state();
        assertThat(before.environment()).isNull();
        history.run(map.edit(before, before.withEnvironment("env.dusk"), "Change the environment"));
        assertThat(MapFiles.text(map.json())).isEqualTo(dusk);
        assertThat(map.state().withBase("level.other").without(Set.of()).environment()).isEqualTo("env.dusk");
        history.undo();
        assertThat(MapFiles.text(map.json())).isEqualTo(YARD);
        assertThatThrownBy(() -> new MapDocument("map.yard", json(dusk.replace("\"env.dusk\"", "3"))))
                .hasMessageContaining("\"environment\" must be text");
    }

    @Test
    void everyChangeIsUndoneExactly() {
        MapDocument.State before = map.state();
        history.run(map.edit(before, before.withBase(null), "Take the base away"));
        MapDocument.Item made = map.make("rack-1", json("{ \"position\": [1, 0, 1], \"model\": \"model.rack\" }"));
        history.run(map.edit(map.state(), map.state().with(made), "Place rack-1"));
        history.run(map.edit(map.state(), map.state().without(Set.of(item("start").number())), "Delete start"));

        assertThat(MapFiles.text(map.json())).doesNotContain("base").doesNotContain("start")
                .contains("{ \"name\": \"rack-1\", \"model\": \"model.rack\", \"position\": [1, 0, 1] }");
        while (history.undo()) {
            // back to the start
        }
        assertThat(MapFiles.text(map.json())).isEqualTo(YARD);
        assertThat(history.unsaved()).isFalse();
        while (history.redo()) {
            // and forward again
        }
        assertThat(map.state().items()).hasSize(4);
    }

    @Test
    void untouchedObjectsKeepTheirJson() {
        JsonValue second = item("crate-2").json();
        map.show(map.state().with(item("crate-1").withNumbers("position", 1f, 2f, 3f)));
        assertThat(item("crate-2").json()).isSameAs(second);
    }

    @Test
    void defaultsAreLeftOutAndNewKeysGoToTheirPlace() {
        MapDocument.Item start = item("start");
        assertThat(PrefabFiles.inline(start.withNumbers("scale", 2f, 2f, 2f).withNumbers("position", 1f, 0f, 0f).json()))
                .isEqualTo("{ \"name\": \"start\", \"spawn\": \"player\", \"position\": [1, 0, 0], \"scale\": 2 }");
        assertThat(PrefabFiles.inline(item("crate-2").withNumbers("rotation", 0f, 0f, 0f)
                .withNumbers("scale", 1f, 1f, 1f).json()))
                .isEqualTo("{ \"name\": \"crate-2\", \"prefab\": \"prefab.crate\", \"position\": [4, 0, 0] }");
        assertThat(start.withNumbers("position", 0.1234567f, -0.00001f, 0f).numbers("position"))
                .containsExactly(0.123f, 0f, 0f);
        assertThat(start.withNumbers("scale", 0f, 1f, -2f).numbers("scale")).as("above 0")
                .containsExactly(0.001f, 1f, 0.001f);
    }

    @Test
    void namesAreTheNextFreeOnes() {
        assertThat(MapDocument.freeName(map.state(), Set.of(), "crate")).isEqualTo("crate-3");
        assertThat(MapDocument.freeName(map.state(), Set.of("crate-3"), "crate-1")).isEqualTo("crate-4");
        assertThat(MapDocument.freeName(map.state(), Set.of(), "wall-x")).isEqualTo("wall-x-1");
        assertThat(MapDocument.stem("prefab.crate.big")).isEqualTo("big");
        assertThat(MapDocument.stem("enemy/bat")).isEqualTo("bat");

        List<MapDocument.Item> copies = map.copies(Set.of(item("crate-1").number(), item("crate-2").number(),
                item("start").number()), Set.of());
        assertThat(copies).extracting(MapDocument.Item::name).containsExactly("crate-3", "crate-4", "start-1");
        assertThat(copies.get(1).numbers("scale")).containsExactly(2f, 2f, 2f);
    }

    @Test
    void aGroupTurnsAroundTheLastSelectedObject() {
        MapDocument.Item main = item("crate-1");
        Transform t = main.pose(new Transform());
        Pose from = Pose.of(t);
        List<Integer> both = List.of(item("crate-2").number(), main.number());

        t.rotation.setEulerAngles(90f, 0f, 0f);
        MapDocument.State turned = MapDocument.transformed(map.state(), both, from, t);
        assertThat(turned.item(main.number()).numbers("position")).containsExactly(2f, 0f, 0f);
        assertThat(turned.item(main.number()).numbers("rotation")).containsExactly(90f, 0f, 0f);
        assertThat(turned.item(both.get(0)).numbers("position")).containsExactly(2f, 0f, -2f);
        assertThat(Math.abs(turned.item(both.get(0)).numbers("rotation")[0])).isEqualTo(180f);

        main.pose(t);
        t.position.add(0f, 0f, 0.5f);
        MapDocument.State moved = MapDocument.transformed(map.state(), both, from, t);
        assertThat(moved.item(both.get(0)).numbers("position")).containsExactly(4f, 0f, 0.5f);
        assertThat(moved.item(both.get(0)).numbers("rotation")).as("unchanged").containsExactly(90f, 0f, 0f);

        main.pose(t);
        t.scale.set(1f, 3f, 1f);
        MapDocument.State scaled = MapDocument.transformed(map.state(), both, from, t);
        assertThat(scaled.item(both.get(0)).numbers("scale")).containsExactly(2f, 6f, 2f);
        assertThat(scaled.item(both.get(0)).numbers("position")).as("in place").containsExactly(4f, 0f, 0f);
    }

    @Test
    void overridesOfAPrefabAreItsComponentsAndGoBackToItsValues() {
        JsonValue prefab = json("{ \"version\": 1, \"components\": { \"Transform\": { \"scale\": [2, 2, 2] }, "
                + "\"Outline\": { \"width\": 3 }, \"Model\": { \"asset\": \"model.crate\" } } }");
        Schema over = schema.over(prefab);
        assertThat(over.component("Outline").field("width").standard().asFloat()).isEqualTo(3f);
        assertThat(schema.component("Outline").field("width").standard().asFloat()).isNotEqualTo(3f);

        MapDocument.Item crate = item("crate-1");
        PrefabDocument view = new PrefabDocument("crate-1", MapDocument.components(crate, prefab), over);
        assertThat(view.components().size).as("no Transform").isEqualTo(2);
        assertThat(view.value("Outline", "width").asInt()).isEqualTo(4);
        assertThat(view.value("Model", "asset")).isNull();

        JsonValue hidden = view.withValue(view.json(), "Model", "visible", new JsonValue(false));
        assertThat(PrefabFiles.inline(MapDocument.withComponents(crate, hidden, true, schema).json()))
                .endsWith("\"set\": { \"Outline.width\": 4, \"Model.visible\": false } }");
        JsonValue standard = view.withValue(view.json(), "Outline", "width", new JsonValue(3L));
        assertThat(PrefabFiles.inline(MapDocument.withComponents(crate, standard, true, schema).json()))
                .as("the prefab's value is not written").doesNotContain("set");
    }

    @Test
    void aComponentAddedToAMarkerIsWrittenWithItsFirstField() {
        MapDocument.Item start = item("start");
        PrefabDocument view = new PrefabDocument("start", MapDocument.components(start, null), schema);
        MapDocument.Item lit = MapDocument.withComponents(start, view.withComponent(view.json(), "PointLight"), false,
                schema);
        JsonValue set = MapDocument.value(lit.json(), "set");
        assertThat(set.size).isEqualTo(1);
        assertThat(set.child.name).startsWith("PointLight.");

        MapDocument.Item lamp = item("lamp");
        PrefabDocument components = new PrefabDocument("lamp", MapDocument.components(lamp, null), schema);
        assertThat(MapDocument.value(MapDocument.withComponents(lamp,
                components.withoutComponent(components.json(), "PointLight"), false, schema).json(), "set")).isNull();
    }

    @Test
    void whatCouldNotBeKeptIsNotOpened() {
        for (String[] each : new String[][] {
                {"{ \"version\": 7, \"objects\": [] }", "not a map of version 1 to 6"},
                {"{ \"version\": 1, \"components\": {} }", "not a map of version 1 to 6"},
                {"{ \"version\": 1, \"objects\": [ { \"spawn\": \"x\" } ] }", "object 1 has no name"},
                {"{ \"version\": 1, \"objects\": [ 5 ] }", "object 1 has no name"},
                {"{ \"version\": 1, \"objects\": [ { \"name\": \"a\" }, { \"name\": \"a\" } ] }", "two objects are called"},
                {"{ \"version\": 1, \"objects\": [ { \"name\": \"a\", \"position\": [1, 2] } ] }", "wrong position"}}) {
            assertThatThrownBy(() -> new MapDocument("map.x", json(each[0]))).as(each[0])
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining(each[1]);
        }
        MapDocument tiled = new MapDocument("map.x", json("{ \"version\": 4, \"objects\": [], "
                + "\"tiles\": [ { \"map\": \"tilemap.house\" } ] }"));
        assertThat(MapFiles.text(tiled.json())).as("tiles are kept in a version that has them (F3-109)")
                .contains("\"version\": 4").contains("\"map\": \"tilemap.house\"");
        MapDocument odd = new MapDocument("map.x", json("{ \"version\": 1, \"note\": \"mine\", \"objects\": [ "
                + "{ \"name\": \"a\", \"postion\": [1, 2, 3] } ] }"));
        assertThat(MapFiles.text(odd.json())).as("unknown keys are kept; the loader reports them")
                .contains("\"note\": \"mine\"").contains("\"postion\": [1, 2, 3]");
    }

    @Test
    void aTerrainIsAnObjectOfItsOwnKind() {
        String text = "{ \"version\": 5, \"objects\": [ { \"name\": \"terrain\" } ], \"terrain\": { \"map\": "
                + "\"terrain.hills\", \"position\": [1, 2, 3] } }";
        MapDocument map = new MapDocument("map.m", new JsonReader().parse(text));
        MapDocument.Item land = map.state().items().get(1);
        assertThat(land.kind()).isEqualTo(MapDocument.TERRAIN);
        assertThat(land.name()).as("a name that is free").isEqualTo("terrain-2");
        assertThat(PrefabDocument.same(map.json(), new JsonReader().parse(text))).isTrue();
        assertThat(land.withNumbers("rotation", 90f, 0f, 0f)).isSameAs(land);
        assertThat(land.withNumbers("position", 0f, 5f, 0f).numbers("position")).containsExactly(0f, 5f, 0f);
        assertThat(new MapTree(map.state()).reparented(List.of(land.number()), map.state().items().get(0).number()))
                .as("it has no parent").isSameAs(map.state());
    }

    @Test
    void aShapeIsKeptAsItIsInVersionSix() {
        String text = "{ \"version\": 6, \"objects\": [ { \"name\": \"wall\", \"shape\": { \"kind\": \"wall\", "
                + "\"size\": [12, 3, 0.2], \"openings\": [ { \"at\": [2, 0], \"size\": [1, 2] } ] }, "
                + "\"position\": [1, 2, 3], \"seen\": false, \"collider\": \"none\" }, { \"name\": \"a\" } ] }";
        MapDocument map = new MapDocument("map.m", new JsonReader().parse(text));
        MapDocument.Item wall = map.state().items().get(0);
        assertThat(wall.kind()).isEqualTo(MapDocument.SHAPE);
        assertThat(wall.text(wall.kind())).isEqualTo("wall");
        assertThat(MapFiles.text(map.json())).isEqualTo(MapFiles.text(new JsonReader().parse(text)));
        assertThat(wall.withNumbers("rotation", 90f, 0f, 0f).json().toString()).as("keys in their order")
                .containsSubsequence("shape", "position", "rotation", "seen", "collider");
        assertThat(map.json(null, null, List.of(map.state().items().get(1))).getInt("version"))
                .as("the oldest version that can hold it").isEqualTo(1);
    }
}
