package dev.ember3d.devtools.internal.editor;

import static dev.ember3d.devtools.internal.editor.MapDocumentTest.json;
import static dev.ember3d.devtools.internal.editor.ReparentEditTest.item;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.ComponentRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Objects of a map to a prefab, and back (F3-105, criterion 4). */
class MakePrefabEditTest {

    private static final String MAP = """
            { "version": 3, "objects": [
              { "name": "yard", "position": [10, 0, 4], "rotation": [30, 0, 0] },
              { "name": "post", "parent": "yard", "attached": true, "model": "model.post", "position": [2, 0, 1],
                "rotation": [45, 0, 0], "scale": 2, "properties": { "team": "red" } },
              { "name": "lamp.1", "parent": "post", "position": [0, 3, 0], "set": { "PointLight.range": 8 } },
              { "name": "board", "parent": "post", "prefab": "sign", "position": [0, 2, 0.5],
                "set": { "nail.Outline.width": 6 }, "properties": { "text": "x" } },
              { "name": "gate", "prefab": "post", "position": [-4, 0, 0], "rotation": [20, 0, 0],
                "set": { "arm/lamp.PointLight.range": 5, "sign/nail.Outline.width": 9, "Outline.width": 2 } },
              { "name": "start", "spawn": "player" } ] }""";

    private final MapDocument map = new MapDocument("map.yard", json(MAP));
    private final EditHistory history = new EditHistory(20);
    private final Map<String, JsonValue> prefabs = new HashMap<>(PrefabTreeTest.PREFABS);
    private final Schema schema = new Schema(new ComponentRegistry());

    private int number(String name) {
        return item(map.state(), name).number();
    }

    private static JsonValue components(MapDocument.Item item) {
        JsonValue out = MapDocument.value(MapDocument.components(item, null), "components");
        return item.text("model").isEmpty() ? out
                : PrefabPanel.with(out, "Model", json("{ \"asset\": \"" + item.text("model") + "\" }"));
    }

    private PrefabMaker.Made make(String... names) {
        return PrefabMaker.make(map.state(), List.of(names).stream().map(this::number).toList(), "made", 1,
                map.make("made", new JsonValue(JsonValue.ValueType.object)), MakePrefabEditTest::components,
                name -> schema.component(name) != null);
    }

    /** The world matrix of an object, or of a child of its prefab. */
    private Matrix4 at(MapDocument.State state, String name, String path) {
        MapDocument.Item item = item(state, name);
        Matrix4 out = new Matrix4(new MapTree(state).matrix(item));
        if (!path.isEmpty()) {
            out.mul(new PrefabTree(prefabs.get(item.text("prefab")), prefabs::get)
                    .with(MapDocument.value(item.json(), "set")).matrix(path));
        }
        return out;
    }

    private static void same(Matrix4 a, Matrix4 b, String what) {
        assertThat(a.getTranslation(new Vector3()).dst(b.getTranslation(new Vector3()))).as(what).isLessThan(0.005f);
        assertThat(Math.abs(a.getRotation(new Quaternion(), true).dot(b.getRotation(new Quaternion(), true))))
                .as(what).isGreaterThan(0.9999f);
        assertThat(a.getScale(new Vector3()).epsilonEquals(b.getScale(new Vector3()), 0.005f)).as(what).isTrue();
    }

    @Test
    void oneObjectBecomesTheRootAndThoseBelowItsChildren() {
        MapDocument.State before = map.state();
        PrefabMaker.Made made = make("post");
        prefabs.put("made", made.prefab());

        PrefabTree tree = new PrefabTree(made.prefab(), prefabs::get);
        assertThat(tree.nodes()).extracting(n -> n.path).containsExactly("", "lamp-1", "board", "board/nail");
        assertThat(tree.node("").components.get("Model").getString("asset")).isEqualTo("model.post");
        assertThat(tree.node("board/nail").components.get("Outline").getFloat("width")).isEqualTo(6f);
        assertThat(made.lost()).containsExactly("board");
        MapDocument.Item instance = item(made.state(), "post");
        assertThat(instance.text("prefab")).isEqualTo("made");
        assertThat(instance.parent()).isEqualTo("yard");
        assertThat(instance.json().has("properties")).isTrue();
        assertThat(made.state().items()).extracting(MapDocument.Item::name)
                .containsExactly("yard", "post", "gate", "start");
        same(at(made.state(), "post", ""), at(before, "post", ""), "post");
        same(at(made.state(), "post", "lamp-1"), at(before, "lamp.1", ""), "lamp");

        history.run(map.edit(before, made.state(), "Make"));
        history.undo();
        assertThat(map.state().items()).extracting(MapDocument.Item::name)
                .containsExactlyElementsOf(before.items().stream().map(MapDocument.Item::name).toList());
    }

    @Test
    void severalObjectsOrAPrefabGetAnEmptyRoot() {
        MapDocument.State before = map.state();
        PrefabMaker.Made several = make("post", "gate");
        prefabs.put("made", several.prefab());
        assertThat(several.prefab().get("components").child).isNull();
        assertThat(several.prefab().get("children").size).isEqualTo(2);
        same(at(several.state(), "made", "post"), at(before, "post", ""), "post");
        same(at(several.state(), "made", "gate"), at(before, "gate", "").mul(new Matrix4().setToScaling(2f, 2f, 2f)),
                "gate, whose prefab has a scale of its own");

        PrefabMaker.Made one = make("gate");
        prefabs.put("made", one.prefab());
        assertThat(item(one.state(), "made").text("prefab")).isEqualTo("made");
        assertThat(one.state().items()).extracting(MapDocument.Item::name).doesNotContain("gate");
        same(at(one.state(), "made", "gate/arm/lamp"), at(before, "gate", "arm/lamp"), "lamp");
    }

    @Test
    void aSpawnPointCannotBeInAPrefab() {
        assertThatThrownBy(() -> make("start")).hasMessageContaining("start is a spawn point");
    }

    @Test
    void unpackingKeepsEveryPlaceAndValue() {
        MapDocument.State before = map.state();
        MapDocument.State after = PrefabMaker.unpacked(before, number("gate"),
                new PrefabTree(prefabs.get("post"), prefabs::get), schema,
                name -> map.make(name, new JsonValue(JsonValue.ValueType.object)));

        assertThat(after.items()).extracting(MapDocument.Item::name)
                .containsExactly("yard", "post", "lamp.1", "board", "gate", "arm", "lamp", "sign", "start");
        assertThat(item(after, "gate").json().has("prefab")).isFalse();
        assertThat(PrefabFiles.inline(item(after, "gate").json().get("set"))).contains("\"Outline.width\": 2");
        assertThat(item(after, "arm").parent()).isEqualTo("gate");
        assertThat(item(after, "lamp").parent()).isEqualTo("arm");
        assertThat(item(after, "lamp").json().get("set").getFloat("PointLight.range")).isEqualTo(5f);
        assertThat(item(after, "sign").text("prefab")).isEqualTo("sign");
        assertThat(PrefabFiles.inline(item(after, "sign").json().get("set")))
                .isEqualTo("{ \"Outline.width\": 7, \"nail.Outline.width\": 9 }");
        same(at(after, "arm", ""), at(before, "gate", "arm"), "arm");
        same(at(after, "lamp", ""), at(before, "gate", "arm/lamp"), "lamp");
        same(at(after, "sign", "nail"), at(before, "gate", "sign/nail"), "nail");
    }

    @Test
    void changesGoIntoThePrefabAllOrOne() {
        JsonValue set = item(map.state(), "gate").json().get("set");
        PrefabTree tree = new PrefabTree(prefabs.get("post"), prefabs::get);

        PrefabMaker.Applied one = PrefabMaker.apply(tree, set, "arm/lamp.PointLight.range"::equals);
        assertThat(one.count()).isEqualTo(1);
        assertThat(one.set().size).isEqualTo(2);
        assertThat(tree.changed(one.prefab()).node("arm/lamp").components.get("PointLight").getFloat("range"))
                .isEqualTo(5f);

        PrefabMaker.Applied all = PrefabMaker.apply(tree, set, key -> true);
        assertThat(all.count()).isEqualTo(3);
        assertThat(all.set()).isNull();
        PrefabTree now = tree.changed(all.prefab());
        PrefabTree shown = tree.with(set);
        for (PrefabTree.Node node : shown.nodes()) {
            assertThat(PrefabDocument.same(now.node(node.path).components, node.components)).as(node.path).isTrue();
        }
    }

    @Test
    void undoWritesThePrefabsFileBackUnlessItChanged(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("post.json");
        Files.writeString(file, "new");
        MapDocument.State before = map.state();
        MapDocument.State after = before.with(item(before, "gate").with("set", null));
        history.run(new FileEdit(map.edit(before, after, "Apply"), file, "old", "new"));
        history.undo();
        assertThat(file).hasContent("old");
        assertThat(item(map.state(), "gate").json().has("set")).isTrue();
        history.redo();
        assertThat(file).hasContent("new");
        Files.writeString(file, "by hand");
        history.undo();
        assertThat(file).as("someone else's change stays").hasContent("by hand");
        assertThat(item(map.state(), "gate").json().has("set")).isTrue();
    }
}
