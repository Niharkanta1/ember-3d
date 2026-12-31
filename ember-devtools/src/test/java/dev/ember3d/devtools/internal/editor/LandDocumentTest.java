package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandBaker;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import dev.ember3d.terrain.TerrainPlantData;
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

/** The joined ground of a land's pieces: edges, one undo, saving, waters, paths and after a crash (F3-184). */
class LandDocumentTest {

    @TempDir
    Path dir;

    /** 4 x 4 pieces of 64 m, with hills of 4 m. */
    @BeforeEach
    void land() throws IOException {
        Files.writeString(dir.resolve("manifest.json"), """
                { "version": 1, "assets": [
                    { "id": "map.x", "path": "x.map.json", "type": "json", "group": "global" }
                ] }
                """);
        Files.writeString(dir.resolve("x.map.json"), "{ \"version\": 5, \"objects\": [] }");
        LandFiles.create(dir, "manifest.json", new LandFiles.New("wilds", 4, 4, 64, 1f, -20f, 60f, 2f, 4f, null, null));
    }

    private LandDocument open(int x, int z) {
        Assets assets = DiskAssets.of(dir);
        LandDocument out = LandDocument.of(assets, "land.wilds", x, z);
        out.path = assets.path("land.wilds");
        out.manifest = "manifest.json";
        try {
            out.onDisk = PrefabFiles.read(dir, out.path);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        return out;
    }

    private Land read() {
        List<String> wrong = new ArrayList<>();
        Assets assets = DiskAssets.of(dir);
        Land out = Land.read(assets, "land.wilds", assets.get("land.wilds", JsonValue.class), wrong);
        assertThat(wrong).isEmpty();
        return out;
    }

    private static void step(LandDocument doc, String name, java.util.function.UnaryOperator<TerrainState> change) {
        doc.beginStep(name);
        TerrainState start = doc.stepStart();
        doc.change(TerrainPath.over(change.apply(start.under())).sharing(start));
        doc.endStep();
    }

    private static TerrainState raised(TerrainState s, float x, float z, float radius, float by) {
        HeightField field = new HeightField(s);
        new HeightBrush(radius, 0f, false).raise(field, x, z, by);
        return field.done();
    }

    /** All files under the land's folder and the manifest. */
    private Map<String, byte[]> files() throws IOException {
        Map<String, byte[]> out = new TreeMap<>();
        try (Stream<Path> all = Files.walk(dir)) {
            for (Path file : all.filter(Files::isRegularFile).toList()) {
                out.put(dir.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        return out;
    }

    private static void same(Map<String, byte[]> a, Map<String, byte[]> b) {
        assertThat(a.keySet()).isEqualTo(b.keySet());
        a.forEach((name, bytes) -> assertThat(bytes).as(name).isEqualTo(b.get(name)));
    }

    @Test
    void aNewLandHasNoSeamsAndOpeningItChangesNothing() throws IOException {
        assertThat(LandFiles.problems(DiskAssets.of(dir), read())).isEmpty();
        LandDocument doc = open(1, 1);
        assertThat(doc.content().cellsX).isEqualTo(192);
        assertThat(doc.pieces()).hasSize(9);
        assertThat(doc.changed()).isEmpty();
        assertThat(doc.text().get()).isEqualTo(doc.onDisk);
        assertThat(doc.middle().map()).isEqualTo("map.wilds-1-1");
        assertThat(open(0, 3).middle().map()).as("a corner's window lies inside").isEqualTo("map.wilds-1-2");
    }

    /** Criterion 1 and 2: a hill over the point where four pieces meet. */
    @Test
    void aHillOverFourPiecesHasNoSeamAndOneUndoTakesItAway() throws IOException {
        Map<String, byte[]> before = files();
        LandDocument doc = open(1, 1);
        step(doc, "Raise", s -> raised(s, 64f, 64f, 20f, 12f));
        assertThat(doc.changed()).containsExactly("lands/wilds/0-0.terrain", "lands/wilds/0-0.terrain.json",
                "lands/wilds/0-1.terrain", "lands/wilds/0-1.terrain.json", "lands/wilds/1-0.terrain",
                "lands/wilds/1-0.terrain.json", "lands/wilds/1-1.terrain", "lands/wilds/1-1.terrain.json");
        doc.save(dir);
        assertThat(LandFiles.problems(DiskAssets.of(dir), read())).isEmpty();
        TerrainData piece = LandBaker.terrain(DiskAssets.of(dir), "map.wilds-1-1").data();
        assertThat(piece.height(0, 0)).isGreaterThan(12f);

        doc.history.undo();
        assertThat(doc.unsaved()).isTrue();
        doc.save(dir);
        same(files(), before);
    }

    @Test
    void whenOneFileCannotBeWrittenTheOldLandStaysWhole() throws IOException {
        LandDocument doc = open(1, 1);
        step(doc, "Raise", s -> raised(s, 64f, 64f, 20f, 12f));
        Path blocked = dir.resolve("lands/wilds/1-1.terrain.json");
        Files.delete(blocked);
        Files.createDirectories(blocked.resolve("inside"));
        Map<String, byte[]> before = files();
        assertThatThrownBy(() -> doc.save(dir)).isInstanceOf(IOException.class);
        same(files(), before);
        assertThat(doc.unsaved()).isTrue();
    }

    @Test
    void aLakeOverAnEdgeStandsInBothPiecesAndGoesFromBoth() throws IOException {
        LandDocument doc = open(1, 1);
        step(doc, "Dig", s -> raised(s, 64f, 96f, 14f, -9f));
        JsonValue lake = new JsonReader().parse("{ \"height\": -3, \"from\": [-32, 0] }");
        step(doc, "Water", s -> s.withSettings(EnvironmentDocument.withList(s.settings, "waters", all -> {
            all.add(lake);
            return all;
        })));
        doc.save(dir);
        Assets assets = DiskAssets.of(dir);
        Terrain west = LandBaker.terrain(assets, "map.wilds-0-1");
        Terrain east = LandBaker.terrain(assets, "map.wilds-1-1");
        assertThat(west.waterAt(31f, 0f)).isEqualTo(-3f);
        assertThat(east.waterAt(-31f, 0f)).isEqualTo(-3f);
        assertThat(LandBaker.terrain(assets, "map.wilds-2-1").waters()).isZero();
        assertThat(assets.get("land.wilds", JsonValue.class).get("editor").get("waters").size).isOne();

        LandDocument again = open(1, 1);
        assertThat(again.changed()).isEmpty();
        assertThat(EnvironmentDocument.list(again.content().settings, "waters")).hasSize(1);
        LandDocument beside = open(3, 1);   // columns 1 to 3: the lake begins in one of them or not
        assertThat(EnvironmentDocument.list(beside.shown(beside.content()), "waters")).as("seen from there").hasSize(1);
        step(beside, "Raise", s -> raised(s, 100f, 30f, 10f, 3f));
        beside.save(dir);
        assertThat(LandBaker.terrain(DiskAssets.of(dir), "map.wilds-1-1").waterAt(-31f, 0f)).as("it stays")
                .isEqualTo(-3f);

        LandDocument last = open(1, 1);
        step(last, "No water", s -> s.withSettings(PrefabPanel.with(s.settings, "waters", null)));
        last.save(dir);
        assertThat(LandBaker.terrain(DiskAssets.of(dir), "map.wilds-0-1").waters()).isZero();
        assertThat(LandBaker.terrain(DiskAssets.of(dir), "map.wilds-1-1").waters()).isZero();
    }

    @Test
    void aPathOverPiecesCanBeTakenAwayLaterAlsoAfterWorkBesideIt() throws IOException {
        Map<String, byte[]> before = files();
        LandDocument doc = open(1, 1);
        step(doc, "Path", s -> s.withSettings(TerrainPath.with(s.settings, List.of(new TerrainPath("earth", 4f, 2f,
                List.of(new float[] {-60f, 5f}, new float[] {0f, -8f}, new float[] {20f, 3f}))))));
        doc.save(dir);
        assertThat(files().get("lands/wilds/0-1.terrain")).isNotEqualTo(before.get("lands/wilds/0-1.terrain"));
        assertThat(LandFiles.problems(DiskAssets.of(dir), read())).isEmpty();

        LandDocument beside = open(3, 1);   // it has only a part of the path, which must stay as it is
        assertThat(beside.changed()).isEmpty();
        step(beside, "Raise", s -> raised(s, 40f, 150f, 6f, 1f));
        assertThat(beside.changed()).doesNotContain("lands/wilds/1-1.terrain");
        beside.history.undo();

        LandDocument again = open(1, 1);
        assertThat(TerrainPath.of(again.content().settings)).hasSize(1);
        step(again, "No path", s -> s.withSettings(TerrainPath.with(s.settings, List.of())));
        again.save(dir);
        same(files(), before);
    }

    @Test
    void plantsOverAnEdgeGoToTheirPieces() throws IOException {
        LandDocument doc = open(1, 1);
        step(doc, "Plant", s -> {
            float[] grass = s.plants.grass("tall");
            for (int i = 0; i < grass.length; i++) {
                int x = i % s.plants.width;
                grass[i] = x >= 60 && x < 68 && i / s.plants.width < 10 ? 200f : 0f;
            }
            return s.withPlants(s.plants.withGrass("tall", grass, 0, 0, s.plants.width - 1, s.plants.depth - 1)
                    .withTrees(List.of(new PlantState.Tree("oak", -34f, -90f, 10f, 1f),
                            new PlantState.Tree("oak", -30f, -90f, 20f, 1f)), t -> false));
        });
        doc.save(dir);
        Assets assets = DiskAssets.of(dir);
        assertThat(assets.groups("plants.wilds-1-0")).as("loaded with its piece").isEqualTo(
                assets.groups("map.wilds-1-0"));
        TerrainPlantData west = TerrainPlantData.read(assets.get("plants.wilds-0-0", byte[].class));
        TerrainPlantData east = TerrainPlantData.read(assets.get("plants.wilds-1-0", byte[].class));
        assertThat(west.trees()).isOne();
        assertThat(west.treeX(0)).isEqualTo(30f, org.assertj.core.api.Assertions.within(0.01f));
        assertThat(east.trees()).isOne();
        assertThat(east.treeX(0)).isEqualTo(-30f, org.assertj.core.api.Assertions.within(0.01f));
        assertThat(east.grass("tall")[3] & 0xff).isEqualTo(200);
        assertThat(east.grass("tall")[4] & 0xff).isZero();
        assertThat(open(1, 1).changed()).isEmpty();
    }

    @Test
    void theLookIsOfAllPieces() throws IOException {
        LandDocument doc = open(1, 1);
        step(doc, "Colour", s -> s.withSettings(EnvironmentDocument.withEntry(s.settings, "layers", 0, "color",
                new JsonValue("#112233"))));
        assertThat(doc.changed()).containsExactly("lands/wilds/wilds.terrain.json");
        assertThat(doc.whole("terrain.wilds-2-2").get("layers").get(0).getString("color")).isEqualTo("#112233");
        doc.save(dir);
        Terrain far = LandBaker.terrain(DiskAssets.of(dir), "map.wilds-3-3");
        assertThat(far.layerColor(0, new com.badlogic.gdx.graphics.Color()).toString()).isEqualTo("112233ff");
    }

    @Test
    void afterACrashTheChangesAreThereAndAreSaved() throws IOException {
        LandDocument doc = open(1, 1);
        step(doc, "Raise", s -> raised(s, 64f, 64f, 20f, 12f));
        LandDocument back = LandDocument.restored("land.wilds", new JsonReader().parse(doc.whole().get()));
        back.path = doc.path;
        back.manifest = doc.manifest;
        back.onDisk = doc.onDisk;
        back.history.forgetSaved();
        assertThat(back.content().height(64, 64)).isEqualTo(doc.content().height(64, 64));
        back.save(dir);
        assertThat(LandFiles.problems(DiskAssets.of(dir), read())).isEmpty();
        assertThat(LandBaker.terrain(DiskAssets.of(dir), "map.wilds-1-1").data().height(0, 0))
                .isEqualTo(doc.content().height(64, 64), org.assertj.core.api.Assertions.within(0.002f));
    }
}
