package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Importing what needs no Blender, and that the manifest is as the asset tool writes it (F3-106, ED-061). */
class ImporterTest {

    @TempDir
    Path dir;
    private Path assets;
    private Path from;

    @BeforeEach
    void folders() throws IOException {
        assets = Files.createDirectories(dir.resolve("game/core/assets"));
        from = Files.createDirectories(dir.resolve("from"));
        Files.writeString(assets.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [\n] }\n");
    }

    @Test
    void filesGoToTheFolderOfTheirTypeAndGetIds() throws IOException {
        TestModels.sheet(from.resolve("Big Wall.gltf"), "tex/p.png", 0);
        TestModels.picture(from.resolve("tex/p.png"), 8, 8);
        TestModels.picture(from.resolve("Icon.png"), 8, 8);
        write("step.ogg", "OggS....");
        write("hit.wav", "RIFF1234WAVEfmt ");
        Importer.Result result = run(Importer.Settings.standard(assets), "Big Wall.gltf", "Icon.png", "step.ogg",
                "hit.wav");
        assertThat(result.items()).extracting(Importer.Item::id).containsExactly("model.big_wall", "tex.icon",
                "sfx.step", "sfx.hit");
        assertThat(result.items().get(0).report().triangles()).isEqualTo(2);
        assertThat(ManifestTool.files(assets)).containsExactlyInAnyOrder("manifest.json", "models/Big Wall.bin",
                "models/Big_Wall.gltf", "models/tex/p.png", "textures/Icon.png", "sfx/step.ogg", "sfx/hit.wav");
    }

    @Test
    void theAssetToolFindsNothingMoreToDo() throws IOException {
        TestModels.sheet(from.resolve("a.gltf"), null, 0);
        TestModels.sheet(from.resolve("Collision/a.gltf"), null, 0);
        run(new Importer.Settings(assets, "pack", 1f, false, false, false, true, null), "");
        String manifest = Files.readString(assets.resolve("manifest.json"));
        ManifestTool.Result again = ManifestTool.update(assets, false);
        assertThat(again.added()).isEmpty();
        assertThat(again.missing()).isEmpty();
        assertThat(Files.readString(assets.resolve("manifest.json"))).isEqualTo(manifest);
        for (String path : List.of("pack/models/a.gltf", "pack/models/a_collision.gltf", "prefabs/pack_a.json")) {
            assertThat(manifest).contains("{\"id\": \"" + ManifestTool.idFor(assets, path) + "\", \"path\": \"" + path);
        }
    }

    @Test
    void collisionMeshesBecomeCollidersOfPrefabs() throws IOException {
        Files.writeString(assets.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [\n  {\"id\": "
                + "\"prefab.x\", \"path\": \"prefabs/x.json\", \"type\": \"prefab\", \"group\": \"global\"}\n] }\n");
        TestModels.sheet(from.resolve("SM_Wall.gltf"), null, 0);
        TestModels.sheet(from.resolve("SM_Lamp.gltf"), null, 0);
        TestModels.sheet(from.resolve("Collision/SM_Wall.gltf"), null, 0);
        Importer.Result result = run(new Importer.Settings(assets, "", 1f, false, false, false, true, null), "");
        assertThat(result.prefabs()).containsExactly("prefab.wall");   // named as the game's other prefabs
        assertThat(Files.readString(assets.resolve("prefabs/wall.json"))).contains("\"asset\": \"model.sm_wall\"",
                "\"shape\": \"MESH\", \"model\": \"model.sm_wall_collision\"");
    }

    @Test
    void oneFileThatFailsDoesNotStopTheOthers() throws IOException {
        write("broken.gltf", "{}");
        write("fake.ogg", "not a sound");
        write("fake.png", "not a picture");
        write("scene.blend", "BLENDER");
        TestModels.picture(from.resolve("good.png"), 4, 4);
        Importer.Result result = run(Importer.Settings.standard(assets), "broken.gltf", "fake.ogg", "fake.png",
                "scene.blend", "good.png");
        assertThat(result.failed()).isEqualTo(4);
        assertThat(result.items()).extracting(Importer.Item::problem).containsExactly(
                "broken.gltf cannot be read as glTF: it has no \"asset\"", "it is no .ogg file inside",
                "it is no picture that can be read",
                "files of the type .blend cannot be imported; export glTF from Blender", null);
        assertThat(ManifestTool.files(assets)).containsExactly("manifest.json", "textures/good.png");
    }

    @Test
    void filesThatAreThereAreOnlyReplacedWhenAllowed() throws IOException {
        TestModels.picture(from.resolve("a.png"), 4, 4);
        run(Importer.Settings.standard(assets), "a.png");
        TestModels.picture(from.resolve("a.png"), 9, 9);
        assertThat(run(Importer.Settings.standard(assets), "a.png").items().get(0).problem())
                .isEqualTo("textures/a.png is there already; allow replacing to import it again");
        assertThat(run(new Importer.Settings(assets, "", 1f, false, true, false, false, null), "a.png").failed())
                .isZero();
        assertThat(Files.mismatch(from.resolve("a.png"), assets.resolve("textures/a.png"))).isEqualTo(-1L);
    }

    @Test
    void picturesInAFolderOfModelsAreTheirTextures() throws IOException {
        TestModels.sheet(from.resolve("a.gltf"), null, 0);
        TestModels.picture(from.resolve("Textures/p.png"), 4, 4);
        assertThat(Importer.collect(List.of(from))).containsExactly(from.resolve("a.gltf"));
    }

    @Test
    void theFolderMayNotLeaveTheAssets() {
        assertThatThrownBy(() -> new Importer.Settings(assets, "../x", 1f, false, false, false, false, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("../x");
    }

    @Test
    void aListOfThePackNamesTheTextures() throws IOException {
        Path list = from.resolve("MaterialList_Pack.txt");
        Files.writeString(list, "Prefab Name: SM_Door\r\n    Mesh Name: SM_Door_Mesh\r\n        "
                + "Slot: Wood_Mat (Wood_01)\r\n        Slot: Grid (Uses custom shader)\r\n");
        assertThat(MaterialLists.read(List.of(list)).get("door")).containsExactly(
                java.util.Map.entry("wood_mat", "Wood_01"));
        assertThat(MaterialLists.read(List.of(list))).containsKey("door_mesh");
    }

    private Importer.Result run(Importer.Settings settings, String... names) throws IOException {
        return new Importer(settings, line -> { }, () -> false).run(
                java.util.Arrays.stream(names).map(n -> n.isEmpty() ? from : from.resolve(n)).toList());
    }

    private void write(String name, String text) throws IOException {
        Files.write(from.resolve(name), text.getBytes(StandardCharsets.ISO_8859_1));
    }
}
