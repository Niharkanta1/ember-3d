package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.ComponentRegistry;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** One change to many objects in one step (F3-107), each by its own prefab's values. */
class MultiEditTest {

    private final Schema schema = new Schema(new ComponentRegistry());
    private final JsonValue crate = MapDocumentTest.json("{ \"Outline\": { \"width\": 2 } }");
    private final JsonValue barrel = MapDocumentTest.json("{ \"Outline\": { \"width\": 5 }, \"Flicker\": {} }");

    private MapEditor.Shown shown(MapDocument.Item item, JsonValue own) {
        return MapEditor.Shown.of(item, "", own, own == null ? schema : schema.over(PrefabTree.form(own)));
    }

    private static MapDocument map(int crates) {
        StringBuilder objects = new StringBuilder();
        for (int i = 0; i < crates; i++) {
            objects.append(i == 0 ? "" : ",").append("{ \"name\": \"crate-").append(i)
                    .append("\", \"prefab\": \"prefab.crate\" }");
        }
        return new MapDocument("map.many", MapDocumentTest.json(
                "{ \"version\": 1, \"base\": \"room.yard\", \"objects\": [" + objects + "] }"));
    }

    private static PrefabPanel.Change set(String component, String field, JsonValue value) {
        return (document, root) -> document.withValue(root, component, field, value);
    }

    private static String set(MapDocument map, int index) {
        JsonValue set = MapDocument.value(map.state().items().get(index).json(), "set");
        return set == null ? null : PrefabFiles.inline(set);
    }

    @Test
    void fiftyCratesGetAValueInOneStep() {
        MapDocument map = map(50);
        List<MapEditor.Shown> all = new ArrayList<>();
        map.state().items().forEach(item -> all.add(shown(item, crate)));
        map.beginStep("Change 50 objects");
        for (double width : new double[] {10, 20, 30}) {   // a drag
            map.change(MapEditor.changed(map.stepStart(), all, set("Outline", "width", new JsonValue(width)), schema));
        }
        map.endStep();
        for (int i = 0; i < 50; i++) {
            assertThat(set(map, i)).isEqualTo("{ \"Outline.width\": 30 }");
        }
        assertThat(map.history.changesSinceOpen()).isEqualTo(1);
        map.history.undo();
        assertThat(set(map, 0)).isNull();
        assertThat(set(map, 49)).isNull();
    }

    /** 5 is what a barrel has already, so only the crate's differs from its prefab. */
    @Test
    void aValueThatIsThePrefabsOwnIsNotWritten() {
        MapDocument map = map(2);
        List<MapEditor.Shown> both = List.of(shown(map.state().items().get(0), crate),
                shown(map.state().items().get(1), barrel));
        map.beginStep("Change 2 objects");
        map.change(MapEditor.changed(map.stepStart(), both, set("Outline", "width", new JsonValue(5.0)), schema));
        map.endStep();
        assertThat(set(map, 0)).isEqualTo("{ \"Outline.width\": 5 }");
        assertThat(set(map, 1)).isNull();
    }

    @Test
    void whatObjectsHaveInCommonIsTold() {
        MapDocument map = map(2);
        PrefabDocument a = shown(map.state().items().get(0), crate).document();
        PrefabDocument b = shown(map.state().items().get(1), barrel).document();
        assertThat(a.has("Outline")).isTrue();
        assertThat(a.has("Flicker")).isFalse();
        assertThat(b.has("Flicker")).isTrue();
        assertThat(a.shown("Outline", "width").asFloat()).isEqualTo(2f);
        assertThat(b.shown("Outline", "width").asFloat()).isEqualTo(5f);
        assertThat(PrefabDocument.same(a.shown("Outline", "color"), b.shown("Outline", "color"))).isTrue();
        assertThat(a.shown("Flicker", "speed")).isNull();
    }

    @Test
    void oneAxisOfAVectorLeavesTheOthersAlone() {
        JsonValue out = PrefabPanel.withPart("vector3", MapDocumentTest.json("[1, 2, 3]"), 1, new JsonValue(9.0));
        assertThat(PrefabFiles.inline(out)).isEqualTo("[1, 9, 3]");
        out = PrefabPanel.withPart("rotation", MapDocumentTest.json("{ \"yaw\": 10, \"roll\": 5 }"), 0,
                new JsonValue(90.0));
        assertThat(PrefabFiles.inline(out)).isEqualTo("[90, 0, 5]");
    }

    @Test
    void helpAndRangesComeWithTheFields() {
        Schema.Field range = schema.component("PointLight").field("range");
        assertThat(range.help().unit()).isEqualTo("m");
        assertThat(range.help().text()).isNotBlank();
        assertThat(range.help().min()).isEqualTo(0f);
        Schema over = schema.over(MapDocumentTest.json("{ \"components\": { \"PointLight\": { \"range\": 3 } } }"));
        assertThat(over.component("PointLight").field("range").help()).isEqualTo(range.help());
        assertThat(new Schema.Help("", "%", 0f, 1f).format()).isEqualTo("%.3f %%");
    }
}
