package dev.ember3d.devtools.internal.editor;

import static dev.ember3d.devtools.internal.editor.MapDocumentTest.json;
import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.ComponentRegistry;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** A prefab with children in the editor (F3-105). */
class PrefabTreeTest {

    static final String POST = """
            { "version": 1, "components": { "Outline": { "width": 3 }, "Transform": { "scale": [2, 2, 2] } },
              "children": [
                { "name": "arm", "position": [0, 3, 0], "rotation": [90, 0, 0], "children": [
                    { "name": "lamp", "position": [0, 0, 1], "components": { "PointLight": { "range": 8 } } } ] },
                { "name": "sign", "position": [0, 2, 0.1], "prefab": "sign", "set": { "Outline.width": 7 } } ] }""";
    static final String SIGN = """
            { "version": 1, "components": { "Outline": { "width": 1 }, "Transform": { "rotation": [0, 90, 0] } },
              "children": [ { "name": "nail", "position": [1, 0, 0],
                "components": { "Outline": { "width": 2 } } } ] }""";
    static final Map<String, JsonValue> PREFABS = Map.of("post", json(POST), "sign", json(SIGN),
            "loop", json("{ \"version\": 1, \"components\": {}, "
                    + "\"children\": [ { \"name\": \"a\", \"prefab\": \"loop\" } ] }"));

    private final PrefabTree tree = new PrefabTree(json(POST), PREFABS::get);

    static Vector3 at(PrefabTree tree, String path) {
        return tree.matrix(path).getTranslation(new Vector3());
    }

    private static float width(PrefabTree tree, String path) {
        return tree.node(path).components.get("Outline").getFloat("width");
    }

    @Test
    void readsAllEntitiesWithThoseOfOtherPrefabs() {
        assertThat(tree.nodes()).extracting(n -> n.path)
                .containsExactly("", "arm", "arm/lamp", "sign", "sign/nail");
        assertThat(tree.node("sign/nail").parent).isEqualTo("sign");
        assertThat(tree.node("sign/nail").owner).isEqualTo("sign");
        assertThat(tree.node("sign/nail").isOwnChild()).isFalse();
        assertThat(tree.node("arm/lamp").isOwnChild()).isTrue();
        assertThat(tree.node("arm/lamp").depth()).isEqualTo(2);
        assertThat(width(tree, "sign")).isEqualTo(7f);
        assertThat(at(tree, "arm/lamp").epsilonEquals(2f, 6f, 0f, 1e-4f)).as("%s", at(tree, "arm/lamp")).isTrue();
    }

    @Test
    void aPrefabInItselfOrAMissingOneIsAnEmptyEntity() {
        PrefabTree loop = new PrefabTree(PREFABS.get("loop"), PREFABS::get);
        assertThat(loop.nodes()).hasSizeLessThan(5);
        PrefabTree missing = new PrefabTree(json("{ \"version\": 1, \"components\": {}, \"children\": ["
                + " { \"name\": \"a\", \"prefab\": \"gone\" } ] }"), PREFABS::get);
        assertThat(missing.node("a").components.child).isNull();
    }

    @Test
    void theBonesAreOfTheNearestModelAbove() {
        PrefabTree hero = new PrefabTree(json("""
                { "version": 1, "components": { "Model": { "asset": "model.hero" } }, "children": [
                    { "name": "hand", "children": [
                      { "name": "lamp", "components": { "Model": { "asset": "model.lamp" } },
                        "children": [ { "name": "flame" } ] } ] } ] }"""), PREFABS::get);
        assertThat(hero.hangsOn("hand")).isEqualTo("model.hero");
        assertThat(hero.hangsOn("hand/lamp")).isEqualTo("model.hero");
        assertThat(hero.hangsOn("hand/lamp/flame")).isEqualTo("model.lamp");
        assertThat(hero.hangsOn("")).isNull();
        assertThat(tree.hangsOn("arm/lamp")).isNull();
    }

    @Test
    void overridesReachAChildByItsPath() {
        assertThat(PrefabTree.childOf("Outline.width")).isEmpty();
        assertThat(PrefabTree.childOf("Material.u_a.b")).isEmpty();
        assertThat(PrefabTree.childOf("lamp.PointLight.range")).isEqualTo("lamp");
        assertThat(PrefabTree.childOf("arm/lamp.PointLight.range")).isEqualTo("arm/lamp");
        PrefabTree with = tree.with(json("{ \"sign/nail.Outline.width\": 9, \"arm.Transform.position\": [1, 1, 1] }"));
        assertThat(width(with, "sign/nail")).isEqualTo(9f);
        assertThat(at(with, "arm").epsilonEquals(2f, 2f, 2f, 1e-4f)).isTrue();
        assertThat(width(tree, "sign/nail")).as("the prefab itself stays").isEqualTo(2f);
    }

    @Test
    void valuesGoToTheComponentsOrIntoTheSetThatReachesThem() {
        JsonValue lamp = tree.withValue("arm/lamp", "PointLight", "range", new JsonValue(6f));
        assertThat(lamp.get("children").get(0).get("children").get(0).get("components").get("PointLight")
                .getFloat("range")).isEqualTo(6f);
        JsonValue nail = tree.withValue("sign/nail", "Outline", "width", new JsonValue(5f));
        assertThat(PrefabFiles.inline(nail.get("children").get(1).get("set")))
                .isEqualTo("{ \"Outline.width\": 7, \"nail.Outline.width\": 5 }");
        assertThat(width(tree.changed(nail), "sign/nail")).isEqualTo(5f);
        JsonValue root = tree.withValue("", "Outline", "width", new JsonValue(4f));
        assertThat(width(tree.changed(root), "")).isEqualTo(4f);
        assertThat(root.get("children").size).isEqualTo(2);
    }

    @Test
    void anotherParentKeepsThePlace() {
        for (String parent : new String[] {"", "sign"}) {
            PrefabTree moved = tree.changed(tree.reparented("arm/lamp", parent));
            String path = PrefabTree.join(parent, "lamp");
            assertThat(moved.node("arm/lamp")).isNull();
            assertThat(at(moved, path).dst(at(tree, "arm/lamp"))).as(path).isLessThan(0.003f);
        }
        assertThat(tree.reparented("arm", "arm/lamp")).as("not below itself").isSameAs(tree.root());
    }

    @Test
    void aHandleWritesOnlyItsOwnKey() {
        Matrix4 to = new Matrix4().setToTranslation(4f, 4f, 4f);
        PrefabTree moved = tree.changed(tree.placed("sign", to, Set.of("position")));
        assertThat(at(moved, "sign").epsilonEquals(4f, 4f, 4f, 0.003f)).isTrue();
        assertThat(moved.node("sign").json.has("rotation")).isFalse();
    }

    @Test
    void childrenAreAddedRenamedAndRemoved() {
        PrefabTree added = tree.changed(tree.withChild("arm", json("{ \"name\": \"hook\", \"components\": {} }")));
        assertThat(added.children("arm")).extracting(PrefabTree.Node::name).containsExactly("lamp", "hook");
        assertThat(added.freeName("arm", "hook")).isEqualTo("hook-2");
        assertThat(added.freeName("", "a/b.c")).isEqualTo("a-b-c");
        PrefabTree renamed = added.changed(added.renamed("arm", "beam"));
        assertThat(renamed.node("beam/hook")).isNotNull();
        JsonValue none = tree.changed(tree.without("arm")).without("sign");
        assertThat(none.has("children")).as("no empty list stays").isFalse();
        assertThat(tree.nodes()).hasSize(5);
    }

    @Test
    void theFileAndItsUndoStepsHoldTheChildren() {
        String text = PrefabFiles.text(json(POST));
        assertThat(PrefabDocument.same(json(text), json(POST))).isTrue();
        assertThat(text.lines()).allMatch(line -> line.length() <= 120);
        assertThat(PrefabFiles.text(json(text))).isEqualTo(text);

        PrefabDocument document = new PrefabDocument("post", json(POST), new Schema(new ComponentRegistry()));
        EditHistory history = new EditHistory(20);
        JsonValue before = document.json();
        history.run(document.edit(before, tree.without("arm"), "Delete arm"));
        assertThat(document.json().get("children").size).isEqualTo(1);
        history.undo();
        assertThat(PrefabDocument.same(document.json(), before)).isTrue();
        history.redo();
        assertThat(document.json().get("children").size).isEqualTo(1);
    }
}
