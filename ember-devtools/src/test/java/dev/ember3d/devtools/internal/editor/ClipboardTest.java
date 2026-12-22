package dev.ember3d.devtools.internal.editor;

import static dev.ember3d.devtools.internal.editor.ReparentEditTest.CAMP;
import static dev.ember3d.devtools.internal.editor.ReparentEditTest.item;
import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Objects copied as text, within a map and to another one (F3-104). */
class ClipboardTest {

    private final MapDocument camp = new MapDocument("map.camp", MapDocumentTest.json(CAMP));

    private static Vector3 at(MapDocument.State state, String name) {
        return new MapTree(state).matrix(item(state, name)).getTranslation(new Vector3());
    }

    @Test
    void aGroupGoesToAnotherMapWithItsOverrides() {
        String text = MapDocument.clip(camp.state(), List.of(item(camp.state(), "tent").number()));
        assertThat(MapDocumentTest.json(text).get("objects").size).as("the tent and its pot").isEqualTo(2);

        MapDocument other = new MapDocument("map.other", MapDocumentTest.json(
                "{ \"version\": 1, \"objects\": [ { \"name\": \"tent\" } ] }"));
        List<MapDocument.Item> pasted = other.adopted(MapDocument.clipped(text), Set.of("pot"));
        other.show(other.state().withAll(pasted));
        assertThat(other.state().items()).extracting(MapDocument.Item::name)
                .containsExactly("tent", "tent-1", "pot-1");
        assertThat(item(other.state(), "pot-1").parent()).isEqualTo("tent-1");
        assertThat(item(other.state(), "tent-1").parent()).as("camp was not copied").isEmpty();
        assertThat(PrefabFiles.inline(item(other.state(), "pot-1").json()))
                .contains("\"set\": { \"Pot.on\": true }");
        for (String name : new String[] {"tent", "pot"}) {
            assertThat(at(other.state(), name + "-1").dst(at(camp.state(), name))).as(name).isLessThan(0.0011f);
        }
    }

    @Test
    void copiesInPlaceKeepAParentThatIsNotCopied() {
        MapTree tree = new MapTree(camp.state());
        List<MapDocument.Item> copies = camp.copies(tree.withBelow(List.of(item(camp.state(), "tent").number())),
                Set.of());
        assertThat(copies).extracting(MapDocument.Item::name).containsExactly("tent-1", "pot-1");
        assertThat(copies).extracting(MapDocument.Item::parent).containsExactly("camp", "tent-1");
    }

    @Test
    void otherTextIsNothingToPaste() {
        for (String text : new String[] {null, "", "hello", "{ \"objects\": 5 }", "\"objects\" {{{", "{ \"version\": 9, "
                + "\"objects\": [] }", "{ \"version\": 1, \"objects\": [ { \"spawn\": \"x\" } ] }"}) {
            assertThat(MapDocument.clipped(text)).as(text).isEmpty();
        }
    }
}
