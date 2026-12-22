package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.ecs.Transform;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** A component of the played game goes back into the map it came from (F3-108). */
class ApplyBackTest {

    private final Schema schema = new Schema(new ComponentRegistry());
    private final JsonValue lamp = MapDocumentTest.json("{ \"Outline\": { \"width\": 2 } }");

    @Test
    void onlyWhatDiffersFromThePrefabIsWritten() {
        MapDocument map = new MapDocument("map.a", MapDocumentTest.json("{ \"version\": 1, \"objects\": ["
                + "{ \"name\": \"lamp\", \"prefab\": \"prefab.lamp\", \"set\": { \"Outline.width\": 9 } } ] }"));
        MapEditor.Shown shown = MapEditor.Shown.of(map.state().items().get(0), "", lamp,
                schema.over(PrefabTree.form(lamp)));
        Map<String, JsonValue> game = new LinkedHashMap<>();
        game.put("width", new JsonValue(5));
        assertThat(taken(map, shown, game)).isEqualTo("{ \"Outline.width\": 5 }");
        game.clear();
        game.put("width", new JsonValue(2));
        assertThat(taken(map, shown, game)).as("the prefab's own value").isNull();
        map.history.undo();
        map.history.undo();
        assertThat(set(map)).isEqualTo("{ \"Outline.width\": 9 }");
    }

    private String taken(MapDocument map, MapEditor.Shown shown, Map<String, JsonValue> values) {
        map.beginStep("Take");
        map.change(MapEditor.changed(map.stepStart(), List.of(shown),
                (of, root) -> of.withValues(root, "Outline", values), schema));
        map.endStep();
        return set(map);
    }

    private static String set(MapDocument map) {
        JsonValue set = MapDocument.value(map.state().items().get(0).json(), "set");
        return set == null ? null : PrefabFiles.inline(set);
    }

    @Test
    void aPoseInTheWorldCountsFromTheParentInTheMap() {
        MapDocument map = new MapDocument("map.a", MapDocumentTest.json("{ \"version\": 1, \"objects\": ["
                + "{ \"name\": \"house\", \"position\": [10, 0, 0] },"
                + "{ \"name\": \"lamp\", \"parent\": \"house\", \"model\": \"model.lamp\","
                + " \"position\": [1, 0, 0] } ] }"));
        MapTree tree = new MapTree(map.state());
        MapDocument.Item item = map.state().items().get(1);
        Pose was = Pose.of(tree.pose(item, new Transform()));
        assertThat(was.x()).isEqualTo(11f);
        Transform now = new Transform();
        now.position.set(12f, 3f, 0f);
        MapDocument.State state = MapDocument.transformed(map.state(), List.of(item.number()), was, now);
        assertThat(state.items().get(1).numbers("position")).containsExactly(2f, 3f, 0f);
        assertThat(state.items().get(0)).isEqualTo(map.state().items().get(0));
    }
}
