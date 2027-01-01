package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.land.Land;
import dev.ember3d.land.LandBaker;
import dev.ember3d.land.LandFar;
import dev.ember3d.terrain.TerrainData;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Baking a land's far view, finding and mending what is wrong with it, and new pieces (F3-184). */
class LandFilesTest {

    @TempDir
    Path dir;

    @BeforeEach
    void land() throws IOException {
        Files.writeString(dir.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [\n  { \"id\": \"map.x\", "
                + "\"path\": \"x.map.json\", \"type\": \"json\", \"group\": \"global\" }\n] }\n");
        Files.writeString(dir.resolve("x.map.json"), "{ \"version\": 5, \"objects\": [] }");
        LandFiles.create(dir, "manifest.json", new LandFiles.New("isle", 3, 2, 64, 1f, -20f, 60f, 2f, 4f, null,
                "environment.day"));
    }

    private Land read(Assets assets) {
        JsonValue json = assets.get("land.isle", JsonValue.class);
        json.remove("far");
        List<String> wrong = new ArrayList<>();
        Land out = Land.read(assets, "land.isle", json, wrong);
        assertThat(wrong).isEmpty();
        return out;
    }

    private TerrainData heights(String piece) throws IOException {
        return TerrainData.read(Files.readAllBytes(dir.resolve("lands/isle/" + piece + ".terrain")));
    }

    /** Criterion 3. */
    @Test
    void bakingTwiceWritesNothingTheSecondTimeAndAChangeOnlyTheFarView() throws IOException {
        Assets assets = DiskAssets.of(dir);
        assertThat(LandFiles.bake(dir, "manifest.json", assets, read(assets))).containsExactly("lands/isle/isle.far",
                "manifest.json", "lands/isle/isle.land.json");
        assets = DiskAssets.of(dir);
        assertThat(LandFiles.bake(dir, "manifest.json", assets, read(assets))).isEmpty();
        Land whole = Land.read(assets, "land.isle");
        assertThat(whole.heightAt(8f, 8f)).as("from the far view").isBetween(-3f, 7f);

        TerrainData piece = heights("1-0");
        piece.setHeight(16, 16, 33f);
        Files.write(dir.resolve("lands/isle/1-0.terrain"), piece.write());
        assertThat(LandFiles.bake(dir, "manifest.json", assets, read(assets))).containsExactly("lands/isle/isle.far");
        LandFar far = LandFar.read(Files.readAllBytes(dir.resolve("lands/isle/isle.far")));
        assertThat(far.metres()).isEqualTo(16f);
    }

    @Test
    void edgesThatDoNotMeetAreFoundAndMended() throws IOException {
        TerrainData piece = heights("1-0");
        for (int i = 0; i <= 64; i++) {
            piece.setHeight(0, i, piece.height(0, i) + 2f);
        }
        piece.setHeight(64, 64, piece.height(64, 64) + 1f);   // a corner of four
        Files.write(dir.resolve("lands/isle/1-0.terrain"), piece.write());
        Assets assets = DiskAssets.of(dir);
        assertThat(LandFiles.problems(assets, read(assets))).hasSize(3)
                .anyMatch(p -> p.startsWith("map.isle-0-0 and map.isle-1-0 do not meet: 2.0 m apart"))
                .anyMatch(p -> p.startsWith("map.isle-1-0 and map.isle-2-0 do not meet: 1.0 m apart at 32.0 m"));
        assertThat(LandFiles.mend(dir, assets, read(assets))).contains("lands/isle/0-0.terrain",
                "lands/isle/1-0.terrain", "lands/isle/2-1.terrain");
        assertThat(LandFiles.problems(assets, read(assets))).isEmpty();
        assertThat(LandFiles.mend(dir, assets, read(assets))).isEmpty();
    }

    @Test
    void thingsOutsideOfTheirPieceAreFoundAndGiven() throws IOException {
        MapDocument from = new MapDocument("map.isle-0-0", new JsonReader().parse("""
                { "version": 5, "objects": [ { "name": "crate-1", "prefab": "prefab.crate", "position": [40, 2, 1] },
                  { "name": "lid", "parent": "crate-1", "position": [0, 1, 0] },
                  { "name": "barrel", "prefab": "prefab.barrel", "position": [31, 2, 1] } ] }"""));
        MapDocument to = new MapDocument("map.isle-1-0", new JsonReader().parse("""
                { "version": 5, "objects": [ { "name": "crate-1", "prefab": "prefab.crate" } ] }"""));
        Files.writeString(dir.resolve("lands/isle/0-0.map.json"), MapFiles.text(new JsonReader().parse(
                from.text().get().replaceFirst("\\{", "{ \"terrain\": { \"map\": \"terrain.isle-0-0\" },"))));
        Assets assets = DiskAssets.of(dir);
        assertThat(LandFiles.problems(assets, read(assets))).containsExactly(
                "map.isle-0-0: outside of the piece: crate-1");
        List<MapDocument.Item> out = LandFiles.outside(from.state(), 32f);
        assertThat(out).extracting(MapDocument.Item::name).containsExactly("crate-1");
        MapDocument.State given = LandFiles.given(to, from.state(), out, -64f, 0f);
        assertThat(given.items()).extracting(MapDocument.Item::name).containsExactly("crate-1", "crate-2", "lid");
        assertThat(given.items().get(1).numbers("position")).containsExactly(-24f, 2f, 1f);
        assertThat(given.items().get(2).parent()).isEqualTo("crate-2");
    }

    @Test
    void anEmptyPlaceGetsAPieceThatFitsItsNeighbours() throws IOException {
        Path file = dir.resolve("lands/isle/isle.land.json");
        Files.writeString(file, Files.readString(file).replace("\"map.isle-1-1\"", "\"\""));
        String manifest = Files.readString(dir.resolve("manifest.json"));
        Files.writeString(dir.resolve("manifest.json"), manifest.lines().filter(l -> !l.contains("isle-1-1"))
                .reduce("", (a, b) -> a + b + "\n"));
        Assets assets = DiskAssets.of(dir);
        LandDocument hole = LandDocument.of(assets, "land.isle", 1, 1);
        assertThat(hole.pieces()).hasSize(5);
        assertThat(hole.content().hole(96, 96)).as("where there is no piece").isTrue();
        LandFiles.piece(dir, "manifest.json", assets, read(assets), 1, 1);
        assets = DiskAssets.of(dir);
        Land land = read(assets);
        assertThat(land.map(1, 1)).isEqualTo("map.isle-1-1");
        assertThat(LandFiles.problems(assets, land)).isEmpty();
        assertThat(LandBaker.terrain(assets, "map.isle-1-1").data().height(32, 40)).isEqualTo(2f,
                org.assertj.core.api.Assertions.within(0.5f));
        assertThat(assets.get("map.isle-1-1", JsonValue.class).getString("environment")).isEqualTo("environment.day");
    }

    @Test
    void aPictureIsCutIntoPiecesWithoutSeams() throws IOException {
        float[] grey = new float[33 * 33];
        for (int i = 0; i < grey.length; i++) {
            grey[i] = i % 33 / 32f;
        }
        LandFiles.create(dir, "manifest.json", new LandFiles.New("slope", 2, 2, 64, 1f, 0f, 64f, 2f, 0f,
                new HeightPicture(33, 33, grey), null));
        assertThat(TerrainData.read(Files.readAllBytes(dir.resolve("lands/slope/1-0.terrain"))).height(0, 5))
                .isEqualTo(32f, org.assertj.core.api.Assertions.within(0.01f));
    }
}
