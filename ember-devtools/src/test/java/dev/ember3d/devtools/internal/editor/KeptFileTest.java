package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What stays of the editor when its game ends (F3-102). */
class KeptFileTest {

    @TempDir
    Path assets;

    private KeptFile map(boolean isNew) throws IOException {
        KeptFile kept = new KeptFile();
        kept.id = "map.test";
        kept.path = "maps/test.map.json";
        kept.manifest = "manifest.json";
        kept.map = new MapDocument("map.test", MapDocument.empty(null));
        kept.history = new EditHistory(10);
        kept.isNew = isNew;
        Files.writeString(assets.resolve("manifest.json"), "{\n  \"version\": 1,\n  \"assets\": [\n  ]\n}\n");
        return kept;
    }

    private static void change(KeptFile kept) {
        MapDocument.State before = kept.map.state();
        kept.history.run(kept.map.edit(before, before.withEnvironment("env.cave"), "Environment"));
    }

    @Test
    void savesAChangedMapWithoutAGame() throws IOException {
        KeptFile kept = map(false);
        kept.onDisk = PrefabFiles.save(assets, kept.path, MapFiles.text(kept.map.json()));
        assertThat(kept.unsaved()).isFalse();
        change(kept);
        assertThat(kept.unsaved()).isTrue();
        assertThat(kept.steps()).isEqualTo(1);
        kept.save(assets);
        assertThat(kept.unsaved()).isFalse();
        assertThat(new JsonReader().parse(Files.readString(assets.resolve(kept.path))).getString("environment"))
                .isEqualTo("env.cave");
        assertThat(kept.history.undo()).as("the steps stay").isTrue();
    }

    @Test
    void aNewMapAlsoGetsItsManifestEntry() throws IOException {
        KeptFile kept = map(true);
        assertThat(kept.unsaved()).isTrue();
        kept.save(assets);
        assertThat(kept.unsaved()).isFalse();
        assertThat(Files.readString(assets.resolve("manifest.json"))).contains("map.test");
    }

    @Test
    void doesNotWriteOverSomeoneElsesChange() throws IOException {
        KeptFile kept = map(false);
        kept.onDisk = PrefabFiles.save(assets, kept.path, MapFiles.text(kept.map.json()));
        change(kept);
        Files.writeString(assets.resolve(kept.path), "{ \"version\": 1 }");
        assertThatThrownBy(() -> kept.save(assets)).hasMessageContaining("changed on disk");
        assertThat(kept.unsaved()).isTrue();
    }

    @Test
    void nothingOpenIsNothingToSave() {
        assertThat(new KeptFile().unsaved()).isFalse();
    }
}
