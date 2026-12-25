package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.tools.assets.ManifestTool;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renaming in all files as one step, and deleting (F3-106, ED-063). */
class RenameUsesTest {

    private static final String MAP = """
            { "version": 1, "objects": [
              { "name": "prefab.crate", "prefab": "prefab.crate", "position": [1.50, 0, 2] },
              { "name": "b", "prefab": "prefab.crate2" }
            ] }
            """;

    @TempDir
    Path assets;

    @BeforeEach
    void game() throws IOException {
        write("manifest.json", """
                { "version": 1, "assets": [
                    { "id": "prefab.crate", "path": "prefabs/crate.json", "type": "json", "group": "global" },
                    { "id": "prefab.crate2", "path": "prefabs/crate2.json", "type": "json", "group": "global" },
                    { "id": "map.a", "path": "maps/a.map.json", "type": "json", "group": "global" },
                    { "id": "map.b", "path": "maps/b.map.json", "type": "json", "group": "global" },
                    { "id": "model.sm_box", "path": "models/SM_Box.gltf", "type": "model", "group": "level" }
                ] }
                """);
        write("prefabs/crate.json", "{ \"version\": 1, \"components\": { \"Model\": {\"asset\": \"model.sm_box\"} } }");
        write("prefabs/crate2.json", "{ \"version\": 1, \"components\": {} }");
        write("maps/a.map.json", MAP);
        write("maps/b.map.json", MAP);
        write("models/SM_Box.gltf", "{\"asset\": {}, \"buffers\": [{\"uri\": \"SM_Box.bin\"}]}");
        write("models/SM_Box.bin", "x");
    }

    @Test
    void everyMapAndTheManifestChangeAndUndoBringsAllBack() throws IOException {
        Map<String, String> before = all();
        AssetFiles.Rename rename = AssetFiles.rename(index(), "prefab.crate", "box");
        rename.apply();
        assertThat(rename.newId()).isEqualTo("prefab.box");
        String changed = MAP.replace("\"prefab\": \"prefab.crate\"", "\"prefab\": \"prefab.box\"");
        assertThat(read("maps/a.map.json")).isEqualTo(changed);   // the object keeps its name, the numbers their form
        assertThat(read("maps/b.map.json")).isEqualTo(changed);
        assertThat(assets.resolve("prefabs/crate.json")).doesNotExist();
        assertThat(read("prefabs/box.json")).isEqualTo(before.get("prefabs/crate.json"));
        assertThat(read("manifest.json")).contains(
                "{ \"id\": \"prefab.box\", \"path\": \"prefabs/box.json\", "
                        + "\"type\": \"json\", \"group\": \"global\" }");
        rename.undo();
        assertThat(all()).isEqualTo(before);
    }

    @Test
    void aModelTakesItsBufferAlongAndKeepsTheIdOfTheAssetTool() throws IOException {
        Map<String, String> before = all();
        AssetFiles.Rename rename = AssetFiles.rename(index(), "model.sm_box", "SM_Chest");
        rename.apply();
        assertThat(rename.newId()).isEqualTo("model.sm_chest")
                .isEqualTo(ManifestTool.idFor(assets, "models/SM_Chest.gltf"));
        assertThat(read("models/SM_Chest.gltf")).contains("\"uri\": \"SM_Chest.bin\"");
        assertThat(assets.resolve("models/SM_Chest.bin")).exists();
        assertThat(read("prefabs/crate.json")).contains("model.sm_chest");
        rename.undo();
        assertThat(all()).isEqualTo(before);
    }

    @Test
    void aNameThatIsTakenOrNoNameIsRefused() {
        assertThatThrownBy(() -> AssetFiles.rename(index(), "prefab.crate", "crate2"))
                .hasMessage("There is a prefab.crate2 already");
        assertThatThrownBy(() -> AssetFiles.rename(index(), "prefab.crate", "../x")).hasMessageContaining("letters");
        assertThatThrownBy(() -> AssetFiles.rename(index(), "prefab.crate", "crate")).hasMessageContaining("already");
    }

    @Test
    void nothingChangesWhenAFileCannotBeRenamedOrHasChangedSince() throws IOException {
        AssetFiles.Rename rename = AssetFiles.rename(index(), "prefab.crate", "box");
        write("prefabs/box.json", "came in between");
        Map<String, String> before = all();
        assertThatThrownBy(rename::apply).isInstanceOf(IOException.class);
        assertThat(all()).isEqualTo(before);
        Files.delete(assets.resolve("prefabs/box.json"));
        rename.apply();
        write("maps/b.map.json", "{}");
        before = all();
        assertThatThrownBy(rename::undo).hasMessage("maps/b.map.json has changed since");
        assertThat(all()).isEqualTo(before);
    }

    @Test
    void deletingTakesTheFilesAndTheEntry() throws IOException {
        List<String> gone = new ArrayList<>();
        AssetFiles.delete(index(), "model.sm_box", file -> {
            gone.add(file.getFileName().toString());
            return file.toFile().delete();
        });
        assertThat(gone).containsExactly("SM_Box.gltf", "SM_Box.bin");
        assertThat(index().all()).extracting(AssetInfo::id).containsExactly("prefab.crate", "prefab.crate2", "map.a",
                "map.b");
        AssetFiles.delete(index(), "prefab.crate", file -> file.toFile().delete());
        assertThat(index().all()).hasSize(3);
        String before = read("manifest.json");
        assertThatThrownBy(() -> AssetFiles.delete(index(), "map.a", file -> false)).hasMessageContaining("recycle");
        assertThat(read("manifest.json")).isEqualTo(before);
    }

    private AssetIndex index() throws IOException {
        return AssetIndex.read(assets, null, List.of());
    }

    private Map<String, String> all() throws IOException {
        Map<String, String> out = new TreeMap<>();
        try (Stream<Path> files = Files.walk(assets)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String path = assets.relativize(file).toString().replace('\\', '/');
                out.put(path, read(path));
            }
        }
        return out;
    }

    private String read(String path) throws IOException {
        return Files.readString(assets.resolve(path));
    }

    private void write(String path, String text) throws IOException {
        Files.createDirectories(assets.resolve(path).getParent());
        Files.writeString(assets.resolve(path), text);
    }
}
