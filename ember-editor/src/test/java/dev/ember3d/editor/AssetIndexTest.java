package dev.ember3d.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Finding assets and their uses (F3-106, ED-060, ED-063). */
class AssetIndexTest {

    @TempDir
    Path project;
    private Path assets;

    @BeforeEach
    void game() throws IOException {
        assets = project.resolve("core/assets");
        write("core/assets/manifest.json", """
                { "version": 1, "assets": [
                  {"id": "prefab.crate", "path": "prefabs/crate.json", "type": "json", "group": "global"},
                  {"id": "lamp", "path": "prefabs/lamp.json", "type": "prefab", "group": "global"},
                  {"id": "map.yard", "path": "maps/yard.map.json", "type": "json", "group": "global"},
                  {"id": "model.box", "path": "models/box.gltf", "type": "model", "group": "global"},
                  {"id": "model.gone", "path": "models/gone.glb", "type": "model", "group": "global"}
                ] }
                """);
        write("core/assets/prefabs/crate.json",
                "{ \"version\": 1,\n \"components\": { \"Model\": { \"asset\": \"model.box\" } } }");
        write("core/assets/prefabs/lamp.json", "{ \"version\": 1, \"components\": {} }");
        write("core/assets/maps/yard.map.json", """
                { "version": 1, "objects": [
                  { "name": "lamp", "prefab": "prefab.crate" },
                  { "name": "b", "prefab": "lamp", "set": { "Joint.to": "lamp" } }
                ] }
                """);
        write("core/assets/models/box.gltf", "{\"nodes\": [{\"extras\": {\"prefab\": \"prefab.crate\"}}]}");
        write("core/src/main/java/Game.java", "class Game {\n    String a = \"prefab.crate\";\n}\n");
    }

    @Test
    void assetsAreFoundByNameFolderAndType() throws IOException {
        AssetIndex index = AssetIndex.read(assets, project, List.of());
        assertThat(index.find("", null)).hasSize(5);
        assertThat(ids(index.find("BOX", null))).containsExactly("model.box");
        assertThat(ids(index.find("prefabs cr", ""))).containsExactly("prefab.crate");
        assertThat(ids(index.find("", "prefab"))).containsExactly("lamp", "prefab.crate");   // also as plain JSON
        assertThat(index.types()).containsExactly("map", "model", "prefab");
        assertThat(index.folders()).containsExactly("maps", "models", "prefabs");
        assertThat(index.get("model.gone").isMissing()).isTrue();
    }

    @Test
    void codeOfOtherModulesOfTheProjectCounts() throws IOException {
        Path shared = project.resolveSibling(project.getFileName() + "-shared");
        try {
            Files.createDirectories(shared.resolve("java"));
            Files.writeString(shared.resolve("java/Play.java"), "class Play {\n\n String a = \"prefab.crate\";\n}\n");
            assertThat(AssetIndex.read(assets, project, List.of(shared, project.resolve("core/src/main")))
                    .usesOf("prefab.crate")).extracting(AssetIndex.Use::toString)
                    .contains("../" + shared.getFileName() + "/java/Play.java:3")
                    .filteredOn(u -> u.contains("Game.java")).as("not twice").hasSize(1);
        } finally {
            Files.deleteIfExists(shared.resolve("java/Play.java"));
            Files.deleteIfExists(shared.resolve("java"));
            Files.deleteIfExists(shared);
        }
    }

    @Test
    void usesAreInFilesModelsAndCode() throws IOException {
        AssetIndex index = AssetIndex.read(assets, project, List.of());
        assertThat(index.usesOf("prefab.crate")).extracting(AssetIndex.Use::toString).containsExactlyInAnyOrder(
                "maps/yard.map.json:2", "models/box.gltf", "core/src/main/java/Game.java:2");
        assertThat(index.usesOf("model.box")).containsExactly(
                new AssetIndex.Use(AssetIndex.Kind.DATA, "prefabs/crate.json", 2));
    }

    @Test
    void theNameOfAnObjectIsNoUse() throws IOException {
        // "lamp" is a prefab, an object's name, and what a joint goes to
        assertThat(AssetIndex.read(assets, project, List.of()).usesOf("lamp")).containsExactly(
                new AssetIndex.Use(AssetIndex.Kind.DATA, "maps/yard.map.json", 3));
    }

    @Test
    void privateAssetsInUseAreNamed() throws Exception {
        assertThat(new ProcessBuilder("git", "init", "-q").directory(project.toFile()).start().waitFor()).isZero();
        write(".gitignore", "core/assets/models/\n");
        AssetIndex index = AssetIndex.read(assets, project, List.of());
        assertThat(index.get("model.box").isPrivate()).isTrue();
        assertThat(index.get("prefab.crate").isPrivate()).isFalse();
        assertThat(index.leaks()).containsExactly("prefabs/crate.json uses model.box");
    }

    @Test
    @Tag("timing")
    void aThousandAssetsAreSearchedWithinFiftyMilliseconds() throws IOException {
        List<String> entries = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            entries.add("{\"id\": \"texture.t" + i + "\", \"path\": \"textures/t" + i
                    + ".png\", \"type\": \"texture\"}");
        }
        write("core/assets/manifest.json", "{ \"version\": 1, \"assets\": [" + String.join(",\n", entries) + "] }");
        AssetIndex index = AssetIndex.read(assets, project, List.of());
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 20; i++) {
            long start = System.nanoTime();
            assertThat(index.find("t99", "texture")).hasSize(11);
            best = Math.min(best, System.nanoTime() - start);
        }
        System.out.println("1000 assets searched in " + best / 1000 + " microseconds");
        assertThat(best).isLessThan(50_000_000L);
    }

    private static List<String> ids(List<AssetInfo> assets) {
        return assets.stream().map(AssetInfo::id).toList();
    }

    private void write(String path, String text) throws IOException {
        Files.createDirectories(project.resolve(path).getParent());
        Files.writeString(project.resolve(path), text);
    }
}
