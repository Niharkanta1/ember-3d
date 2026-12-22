package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.core.LogConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Files that are read in place of those on disk (F3-108). */
class AssetOverlayTest {

    @TempDir
    Path dir;
    private final Map<String, byte[]> over = new HashMap<>();
    private GdxAssets assets;

    @BeforeEach
    void setUp() throws IOException {
        HeadlessGdx.install();
        Files.createDirectories(dir.resolve("maps"));
        Files.writeString(dir.resolve("maps/a.json"), "{ \"from\": \"disk\" }");
        Files.writeString(dir.resolve("b.json"), "{ \"from\": \"disk\" }");
        Files.writeString(dir.resolve("manifest.json"), manifest(""));
    }

    @AfterEach
    void tearDown() {
        assets.dispose();
        LogConfig.resetToDefaults();
        HeadlessGdx.clear();
    }

    private static String manifest(String more) {
        return "{ \"version\": 1, \"assets\": [ { \"id\": \"a\", \"path\": \"maps/a.json\", \"type\": \"json\", "
                + "\"group\": \"g\" }, { \"id\": \"b\", \"path\": \"b.json\", \"type\": \"json\", \"group\": \"g\" }"
                + more + " ] }";
    }

    private void over(String path, String text) {
        over.put(path, text.getBytes(StandardCharsets.UTF_8));
    }

    private String from(String id) {
        return assets.get(id, JsonValue.class).getString("from");
    }

    private void load() {
        assets = GdxAssets.load("manifest.json", dir.toString(), over::get);
        assets.loadGroup("g").finish();
    }

    @Test
    void aFileFromElsewhereGoesBeforeTheOneOnDisk() throws IOException {
        over("maps/a.json", "{ \"from\": \"the editor, \u00e4\" }");
        load();
        assertThat(from("a")).isEqualTo("the editor, \u00e4");
        assertThat(from("b")).isEqualTo("disk");
        assertThat(Files.readString(dir.resolve("maps/a.json"))).contains("disk");
    }

    @Test
    void aNewFileNeedsOnlyItsLineInTheManifest() {
        over("manifest.json", manifest(", { \"id\": \"new\", \"path\": \"maps/new.json\", \"type\": \"json\", "
                + "\"group\": \"g\" }"));
        over("maps/new.json", "{ \"from\": \"nowhere\" }");
        load();
        assertThat(from("new")).isEqualTo("nowhere");
        assertThat(dir.resolve("maps/new.json")).doesNotExist();
    }

    @Test
    void aFileSavedLaterDoesNotChangeWhatIsReadHere() throws IOException {
        over("maps/a.json", "{ \"from\": \"the editor\" }");
        load();
        Files.writeString(dir.resolve("maps/a.json"), "{ \"from\": \"disk again\" }");
        assertThat(assets.reload(assets.entriesForChange("maps/a.json"))).hasSize(1);
        assertThat(from("a")).isEqualTo("the editor");
    }
}
