package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.terrain.TerrainData;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A terrain's two files: saved, played, kept for after a crash, and changed by something else (F3-114). */
class TerrainDocumentTest {

    @TempDir
    Path dir;

    @BeforeEach
    void manifest() throws IOException {
        Files.writeString(dir.resolve("manifest.json"), """
                { "version": 1, "assets": [
                    { "id": "map.x", "path": "x.map.json", "type": "json", "group": "all" }
                ] }
                """);
    }

    private static TerrainDocument valley() {
        TerrainDocument doc = new TerrainDocument("terrain.valley", TerrainDocument.empty("valley", 2f),
                TerrainDocument.ground(64, 1f, -10f, 30f, 2f, 0f), "terrain/valley.terrain");
        doc.path = "terrain/valley.terrain.json";
        doc.manifest = "manifest.json";
        doc.isNew = true;
        return doc;
    }

    private static void raise(TerrainDocument doc) {
        doc.beginStep("Raise");
        HeightField field = new HeightField(doc.content());
        new HeightBrush(10f, 0f, false).raise(field, 32f, 32f, 5f);
        doc.change(field.done());
        doc.endStep();
    }

    private TerrainData onDisk() throws IOException {
        return TerrainData.read(Files.readAllBytes(dir.resolve("terrain/valley.terrain")));
    }

    @Test
    void bothFilesAreWrittenAndNamedInTheManifest() throws IOException {
        TerrainDocument doc = valley();
        raise(doc);
        doc.save(dir);
        assertThat(doc.unsaved()).isFalse();
        assertThat(onDisk().height(32, 32)).isEqualTo(doc.content().height(32, 32));
        String text = Files.readString(dir.resolve("terrain/valley.terrain.json"));
        assertThat(text).contains("\"first\": 2").doesNotContain("\"heights\"");
        assertThat(Files.readString(dir.resolve("manifest.json"))).contains("\"terrain.valley\"")
                .contains("\"heights.valley\"").contains("\"binary\"");
        doc.history.undo();
        assertThat(doc.unsaved()).isTrue();
        doc.save(dir);
        assertThat(onDisk().height(32, 32)).isEqualTo(doc.content().height(5, 5));
    }

    @Test
    void heightsThatSomethingElseChangedAreNotLostUnasked() throws IOException {
        TerrainDocument doc = valley();
        doc.save(dir);
        TerrainData other = onDisk();
        other.setHeight(3, 3, 20f);
        Files.write(dir.resolve("terrain/valley.terrain"), other.write());
        raise(doc);
        assertThatThrownBy(() -> doc.save(dir)).isInstanceOf(IOException.class)
                .hasMessageContaining("terrain/valley.terrain was changed on disk");
        assertThat(doc.unsaved()).isTrue();
        assertThat(onDisk().height(3, 3)).isEqualTo(other.height(3, 3));
        doc.save(dir);
        assertThat(onDisk().height(32, 32)).isEqualTo(doc.content().height(32, 32));
    }

    @Test
    void theWholeTextHasTheHeightsForPlayingAndForACrash() throws IOException {
        TerrainDocument doc = valley();
        doc.save(dir);
        raise(doc);
        Map<String, byte[]> played = PlayedFiles.of(dir, "manifest.json", List.of(doc));
        assertThat(TerrainData.read(played.get("terrain/valley.terrain")).height(32, 32))
                .isEqualTo(doc.content().height(32, 32));
        assertThat(new String(played.get("terrain/valley.terrain.json"), StandardCharsets.UTF_8))
                .doesNotContain("\"heights\"");

        try (Recovery recovery = new Recovery(dir.resolve("recovery"))) {
            recovery.write(List.of(doc));
            recovery.await();
        }
        try (Recovery recovery = new Recovery(dir.resolve("recovery"))) {
            KeptFile kept = recovery.restore(recovery.found().get(0));
            assertThat(kept.unsaved()).isTrue();
            assertThat(((TerrainDocument) kept.document).content().sameAs(doc.content())).isTrue();
            assertThat(TerrainDocument.heights(kept.changed())).isNotNull();
            kept.save(dir);
            assertThat(onDisk().height(32, 32)).isEqualTo(doc.content().height(32, 32));
        }
    }

    @Test
    void aFileThatIsNoTerrainIsNotOpened() {
        assertThatThrownBy(() -> new TerrainDocument("terrain.x", new JsonReader().parse("{ \"version\": 1 }"),
                null, "x.terrain")).hasMessageContaining("not a terrain of version 1");
        assertThatThrownBy(() -> new TerrainDocument("terrain.x", TerrainDocument.empty("x", 0f), null, "x.terrain"))
                .hasMessageContaining("heights are missing");
    }
}
