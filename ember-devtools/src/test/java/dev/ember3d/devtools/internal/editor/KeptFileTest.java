package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.data.ComponentRegistry;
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
        MapDocument map = new MapDocument("map.test", MapDocument.empty(null));
        map.path = "maps/test.map.json";
        map.manifest = "manifest.json";
        map.isNew = isNew;
        kept.document = map;
        if (!isNew) {
            map.onDisk = PrefabFiles.save(assets, map.path, map.text().get());
        }
        Files.writeString(assets.resolve("manifest.json"), "{\n  \"version\": 1,\n  \"assets\": [\n  ]\n}\n");
        return kept;
    }

    private static void change(KeptFile kept) {
        MapDocument map = (MapDocument) kept.document;
        map.perform(map.edit(map.state(), map.state().withEnvironment("env.cave"), "Environment"));
    }

    @Test
    void savesAChangedMapWithoutAGame() throws IOException {
        KeptFile kept = map(false);
        assertThat(kept.unsaved()).isFalse();
        change(kept);
        assertThat(kept.unsaved()).isTrue();
        assertThat(kept.steps()).isEqualTo(1);
        kept.save(assets);
        assertThat(kept.unsaved()).isFalse();
        String text = Files.readString(assets.resolve(kept.document.path));
        assertThat(new JsonReader().parse(text).getString("environment"))
                .isEqualTo("env.cave");
        assertThat(kept.document.history.undo()).as("the steps stay").isTrue();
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
        change(kept);
        Files.writeString(assets.resolve(kept.document.path), "{ \"version\": 1 }");
        assertThatThrownBy(() -> kept.save(assets)).hasMessageContaining("changed on disk");
        assertThat(kept.unsaved()).isTrue();
    }

    @Test
    void aPrefabKeepsItsStepsWithoutItsGame() {
        PrefabDocument prefab = new PrefabDocument("prefab.x", PrefabDocument.empty(1),
                new Schema(new ComponentRegistry()));
        KeptFile kept = new KeptFile();
        kept.document = prefab;
        prefab.perform(prefab.add("Health"));
        kept.forgetGame();
        assertThat(kept.steps()).isEqualTo(1);
        assertThat(kept.unsaved()).isTrue();
        prefab.meet(new Schema(new ComponentRegistry()));
        assertThat(prefab.history.undo()).isTrue();
        assertThat(prefab.components().child).isNull();
        assertThat(kept.unsaved()).isFalse();
    }

    @Test
    void nothingOpenIsNothingToSave() {
        assertThat(new KeptFile().unsaved()).isFalse();
    }
}
