package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.kit.procgen.DungeonEdit;
import dev.ember3d.kit.procgen.DungeonFile;
import dev.ember3d.kit.procgen.DungeonGenerator;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.kit.procgen.DungeonRules;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The file of a dungeon: rules, the drawn layout, and what the editor keeps (F3-112). */
class DungeonDocumentTest {

    private final DungeonDocument document = new DungeonDocument("dungeon.x", DungeonDocument.empty("tileset.x"));

    private void step(String label, JsonValue next) {
        document.beginStep(label);
        document.change(next);
        document.endStep();
    }

    @Test
    void newRulesMakeADungeon() {
        DungeonRules rules = DungeonRules.parse(document.content(), "x");
        assertThat(new DungeonGenerator(rules, List.of()).generate(1L).rooms().size()).isBetween(6, 9);
        assertThatThrownBy(() -> new DungeonDocument("dungeon.x", new JsonReader().parse("{ \"objects\": [] }")))
                .hasMessageContaining("not a dungeon");
    }

    @Test
    void valuesAreSetWhereverTheyAre() {
        JsonValue root = document.content();
        JsonValue out = DungeonDocument.with(root, new JsonValue("key.a"), "roles", 1, "lock");
        out = DungeonDocument.with(out, new JsonReader().parse("{ \"prefab\": \"prefab.rat\" }"), "contents",
                "normal", 0);
        out = DungeonDocument.with(out, new JsonValue(3L), "contents", "normal", 0, "count");
        out = DungeonDocument.with(out, null, "loops");
        assertThat(out.get("roles").get(1).getString("lock")).isEqualTo("key.a");
        assertThat(out.get("contents").get("normal").get(0).getInt("count")).isEqualTo(3);
        assertThat(out.has("loops")).isFalse();
        assertThat(root.has("loops")).isTrue();
        assertThat(root.get("roles").get(1).has("lock")).isFalse();
        assertThat(DungeonDocument.with(out, null, "roles", 1).get("roles").size).isEqualTo(1);
        DungeonRules rules = DungeonRules.parse(out, "x");
        assertThat(rules.role("boss").lock()).isEqualTo("key.a");
        assertThat(rules.contents("normal")).hasSize(1);
    }

    @Test
    void theFileHasTheDrawnLayoutAndStepsAreUndone() {
        DungeonRules rules = DungeonRules.parse(document.content(), "x");
        String before = document.text().get();
        DungeonEdit edit = new DungeonEdit(rules);
        edit.addRoom(0, 2, 2, 5, 5, "start");
        edit.addRoom(0, 14, 4, 6, 5, "boss");
        edit.join(0, 1);
        DungeonLayout drawn = edit.done();
        step("Draw", DungeonDocument.with(DungeonDocument.with(document.content(),
                new JsonReader().parse(DungeonFile.text(drawn, "")), DungeonDocument.LAYOUT),
                new JsonReader().parse("[1]"), DungeonDocument.EDITOR, "keep"));

        String text = document.text().get();
        assertThat(text.lines().map(String::length).max(Integer::compare).orElseThrow()).isLessThan(200);
        DungeonDocument again = new DungeonDocument("dungeon.x", new JsonReader().parse(text));
        assertThat(again.text().get()).isEqualTo(text);
        assertThat(DungeonDocument.kept(again.content())).containsExactly(1);
        DungeonGenerator generator = new DungeonGenerator(DungeonRules.parse(again.content(), "x"), List.of());
        assertThat(DungeonFile.read(generator, again.content().get(DungeonDocument.LAYOUT)).hash())
                .isEqualTo(drawn.hash());

        document.history.undo();
        assertThat(document.text().get()).isEqualTo(before);
        document.history.redo();
        assertThat(document.text().get()).isEqualTo(text);
        assertThat(List.of(document.unsaved())).containsExactly(true);
    }
}
