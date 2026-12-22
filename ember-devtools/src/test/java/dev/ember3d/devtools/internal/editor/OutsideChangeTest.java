package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The file of an open document is changed by something else (F3-103). */
class OutsideChangeTest {

    private static final String THEIRS = MapDocumentTest.YARD.replace("[2, 0, 0]", "[9, 0, 0]")
            .replace("    { \"name\": \"start\", \"spawn\": \"player\" },\n", "");

    @TempDir
    Path assets;

    private final MapDocument map = new MapDocument("map.yard", MapDocumentTest.json(MapDocumentTest.YARD));

    private void onDisk() throws IOException {
        map.path = "yard.map.json";
        map.manifest = "manifest.json";
        map.onDisk = MapDocumentTest.YARD;
        Files.writeString(assets.resolve(map.path), THEIRS);
    }

    private void mine() {
        map.perform(map.edit(map.state(), map.state().withBase("room.mine"), "Base"));
    }

    @Test
    void theirsIsAStepThatCanBeUndone() throws IOException {
        onDisk();
        mine();
        int crate = map.state().items().get(1).number();
        String own = map.text().get();
        map.takeTheirs(THEIRS);
        assertThat(map.text().get()).isEqualTo(THEIRS);
        assertThat(map.state().item(crate).name()).as("the same object as before").isEqualTo("crate-2");
        assertThat(map.unsaved()).isFalse();
        map.history.undo();
        assertThat(map.text().get()).isEqualTo(own);
        assertThat(map.unsaved()).isTrue();
        map.save(assets);
        assertThat(Files.readString(assets.resolve(map.path))).isEqualTo(own);
    }

    @Test
    void mineGoesOverTheirs() throws IOException {
        onDisk();
        mine();
        assertThatThrownBy(() -> map.save(assets)).hasMessageContaining("changed on disk");
        map.keepMine(THEIRS);
        map.history.undo();
        assertThat(map.unsaved()).as("as it was opened, but the file is not").isTrue();
        map.save(assets);
        assertThat(Files.readString(assets.resolve(map.path))).isEqualTo(MapDocumentTest.YARD);
        assertThat(map.unsaved()).isFalse();
    }

    @Test
    void aFileThatCannotBeUsedChangesNothing() {
        assertThatThrownBy(() -> map.takeTheirs("{ \"version\": 1, \"objects\": 3 }"))
                .isInstanceOf(RuntimeException.class);
        assertThat(map.text().get()).isEqualTo(MapDocumentTest.YARD);
        assertThat(map.history.changesSinceOpen()).isZero();
    }
}
