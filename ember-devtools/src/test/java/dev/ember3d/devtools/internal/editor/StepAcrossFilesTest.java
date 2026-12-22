package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** One change to two documents, such as a prefab made from map objects (F3-103). */
class StepAcrossFilesTest {

    private final MapDocument map = new MapDocument("map.yard", MapDocumentTest.json(MapDocumentTest.YARD));
    private final PrefabDocument prefab = new PrefabDocument("prefab.x", PrefabDocument.empty(1), null);
    private final String mapBefore = map.text().get();
    private final String prefabBefore = prefab.text().get();

    private void both() {
        Map<EditHistory, Edit> parts = new LinkedHashMap<>();
        parts.put(map.history, map.edit(map.state(), map.state().withBase(null), "Make prefab.x"));
        parts.put(prefab.history, prefab.add("Health"));
        EditHistory.runTogether(parts);
    }

    @Test
    void isUndoneAndRedoneInBoth() {
        both();
        String mapAfter = map.text().get();
        String prefabAfter = prefab.text().get();
        assertThat(mapAfter).isNotEqualTo(mapBefore);
        assertThat(prefab.history.undo()).isTrue();
        assertThat(map.text().get()).isEqualTo(mapBefore);
        assertThat(prefab.text().get()).isEqualTo(prefabBefore);
        assertThat(map.unsaved() || prefab.unsaved()).isFalse();
        assertThat(map.history.redo()).isTrue();
        assertThat(map.text().get()).isEqualTo(mapAfter);
        assertThat(prefab.text().get()).isEqualTo(prefabAfter);
        assertThat(prefab.unsaved()).isTrue();
    }

    @Test
    void waitsForLaterChangesInTheOther() {
        both();
        prefab.perform(prefab.add("Loot"));
        assertThat(map.history.undoBlockedBy()).isEqualTo("prefab.x");
        assertThat(map.history.undo()).isFalse();
        assertThat(map.text().get()).isNotEqualTo(mapBefore);
        prefab.history.undo();
        assertThat(map.history.undoBlockedBy()).isNull();
        assertThat(map.history.undo()).isTrue();
        assertThat(prefab.text().get()).isEqualTo(prefabBefore);
    }

    @Test
    void halfOfItIsNeverRedone() {
        both();
        map.history.undo();
        prefab.perform(prefab.add("Loot"));
        assertThat(map.history.redoLabel()).as("the prefab's half is gone").isNull();
    }

    @Test
    void aClosedDocumentNoLongerTakesPart() {
        both();
        prefab.perform(prefab.add("Loot"));
        prefab.history.close();
        assertThat(map.history.undo()).isTrue();
        assertThat(map.text().get()).isEqualTo(mapBefore);
    }
}
