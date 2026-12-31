package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What a played game gets of files that are not saved (F3-108). */
class PlayedFilesTest {

    private static final String MANIFEST = """
            { "version": 1, "assets": [
              { "id": "map.old", "path": "maps/old.map.json", "type": "json", "group": "global" }
            ] }
            """;
    private static final String MAP = """
            { "version": 1, "base": "", "objects": [
              { "name": "house", "position": [5, 0, 0] },
              { "name": "start", "parent": "house", "spawn": "player", "position": [1, 2, 3], "rotation": [90, 0, 0] }
            ] }
            """;

    @TempDir
    Path dir;

    @BeforeEach
    void files() throws IOException {
        Files.createDirectories(dir.resolve("maps"));
        Files.writeString(dir.resolve("manifest.json"), MANIFEST);
        Files.writeString(dir.resolve("maps/old.map.json"), MAP);
    }

    private static MapDocument map(String id, boolean isNew) {
        MapDocument map = new MapDocument(id, MapDocumentTest.json(MAP));
        map.path = "maps/" + id.substring(4) + ".map.json";
        map.isNew = isNew;
        return map;
    }

    private static JsonValue read(Map<String, byte[]> files, String path) {
        return new JsonReader().parse(new String(files.get(path), StandardCharsets.UTF_8));
    }

    @Test
    void aChangedFileComesAsItIsAndTheManifestStays() throws IOException {
        MapDocument map = map("map.old", false);
        map.beginStep("Rename");
        MapDocument.Item house = map.state().items().get(0);
        map.change(map.state().with(house.with("name", new JsonValue("barn"))));
        map.endStep();
        Map<String, byte[]> files = PlayedFiles.of(dir, "manifest.json", List.of(map));
        assertThat(files).containsOnlyKeys("maps/old.map.json");
        assertThat(read(files, "maps/old.map.json").get("objects").get(0).getString("name")).isEqualTo("barn");
        assertThat(Files.readString(dir.resolve("maps/old.map.json"))).isEqualTo(MAP);
    }

    @Test
    void newFilesComeWithTheirLinesInTheManifest() throws IOException {
        Map<String, byte[]> files = PlayedFiles.of(dir, "manifest.json",
                List.of(map("map.one", true), map("map.two", true)));
        assertThat(files).containsOnlyKeys("maps/one.map.json", "maps/two.map.json", "manifest.json");
        JsonValue assets = read(files, "manifest.json").get("assets");
        assertThat(assets.size).isEqualTo(3);
        assertThat(assets.get(2).getString("path")).isEqualTo("maps/two.map.json");
        assertThat(Files.readString(dir.resolve("manifest.json"))).isEqualTo(MANIFEST);
    }

    @Test
    void thePlayerStartsElsewhereForThisRunOnly() throws IOException {
        Map<String, byte[]> files = PlayedFiles.of(dir, "manifest.json", List.of());
        PlayedFiles.startAt(dir, "maps/old.map.json", new Vector3(7f, 1f, -2f), false, files);
        JsonValue start = read(files, "maps/old.map.json").get("objects").get(1);
        assertThat(start.get("position").asFloatArray()).containsExactly(7f, 1f, -2f);
        assertThat(start.has("parent")).as("else the place would be counted from the house").isFalse();
        assertThat(start.get("rotation").asFloatArray()).containsExactly(90f, 0f, 0f);
        assertThat(Files.readString(dir.resolve("maps/old.map.json"))).isEqualTo(MAP);
    }

    @Test
    void aMapWithoutThePlayersPlaceSaysSo() throws IOException {
        Files.writeString(dir.resolve("maps/old.map.json"), "{ \"version\": 1, \"objects\": [] }");
        Map<String, byte[]> files = PlayedFiles.of(dir, "manifest.json", List.of());
        assertThatThrownBy(() -> PlayedFiles.startAt(dir, "maps/old.map.json", new Vector3(), false, files))
                .hasMessageContaining("maps/old.map.json").hasMessageContaining("player");
        PlayedFiles.startAt(dir, "maps/old.map.json", new Vector3(3f, 1f, 2f), true, files);
        JsonValue start = PlayedFiles.player(read(files, "maps/old.map.json"));
        assertThat(start.get("position").asFloatArray()).as("a piece of a land").containsExactly(3f, 1f, 2f);
    }
}
