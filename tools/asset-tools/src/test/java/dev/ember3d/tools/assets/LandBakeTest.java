package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.land.LandFar;
import dev.ember3d.terrain.TerrainData;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Gradle task that makes far views: colours from the pictures of the layers, and nothing without a change. */
class LandBakeTest {

    @TempDir
    Path dir;

    @BeforeEach
    void land() throws IOException {
        StringBuilder manifest = new StringBuilder("{ \"version\": 1, \"assets\": [");
        manifest.append(entry("texture.grass", "grass.png", "texture")).append(", ")
                .append(entry("terrain.t", "t.terrain.json", "json")).append(", ")
                .append(entry("land.t", "t.land.json", "json")).append(", ")
                .append(entry("far.t", "t.far", "binary"));
        for (int x = 0; x < 2; x++) {
            manifest.append(", ").append(entry("map.t-" + x, x + ".map.json", "json")).append(", ")
                    .append(entry("terrain.t-" + x, x + ".terrain.json", "json")).append(", ")
                    .append(entry("heights.t-" + x, x + ".terrain", "binary"));
            Files.writeString(dir.resolve(x + ".map.json"), "{ \"version\": 5, \"terrain\": { \"map\": \"terrain.t-"
                    + x + "\" }, \"objects\": [] }");
            Files.writeString(dir.resolve(x + ".terrain.json"), "{ \"version\": 1, \"like\": \"terrain.t\", \"data\":"
                    + " \"heights.t-" + x + "\" }");
            Files.write(dir.resolve(x + ".terrain"), new TerrainData(64, 64, 1f, -10f, 50f).write());
        }
        Files.writeString(dir.resolve("manifest.json"), manifest + "] }");
        Files.writeString(dir.resolve("t.terrain.json"), "{ \"version\": 1, \"layers\": [ { \"name\": \"grass\", "
                + "\"texture\": \"texture.grass\", \"color\": \"#ffffff\" } ] }");
        Files.writeString(dir.resolve("t.land.json"), "{ \"version\": 1, \"piece\": 64, \"far\": \"far.t\", \"maps\": "
                + "[[\"map.t-0\", \"map.t-1\"]] }");
        BufferedImage red = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 64; i++) {
            red.setRGB(i % 8, i / 8, 0xc02010);
        }
        ImageIO.write(red, "png", dir.resolve("grass.png").toFile());
    }

    private static String entry(String id, String path, String type) {
        return "{ \"id\": \"" + id + "\", \"path\": \"" + path + "\", \"type\": \"" + type + "\", \"group\": \"g\" }";
    }

    @Test
    void itHasTheColoursOfThePicturesAndIsWrittenOnlyWhenSomethingChanged() throws IOException {
        assertThat(LandBake.bake(dir)).singleElement().asString().startsWith("t.far: 2 x 1 pieces");
        Color seen = LandFar.read(Files.readAllBytes(dir.resolve("t.far"))).colorAt(1, 0, 0.5f, 0.5f, new Color());
        assertThat(seen.r).isCloseTo(0xc0 / 255f, org.assertj.core.api.Assertions.within(0.02f));
        assertThat(seen.g).isCloseTo(0x20 / 255f, org.assertj.core.api.Assertions.within(0.03f));
        assertThat(LandBake.bake(dir)).isEmpty();

        TerrainData data = TerrainData.read(Files.readAllBytes(dir.resolve("1.terrain")));
        data.setHeight(32, 32, 20f);
        Files.write(dir.resolve("1.terrain"), data.write());
        byte[] before = Files.readAllBytes(dir.resolve("t.far"));
        assertThat(LandBake.bake(dir)).hasSize(1);
        assertThat(Arrays.equals(before, Files.readAllBytes(dir.resolve("t.far")))).isFalse();
    }

    @Test
    void aPieceOfAnotherSizeIsNamed() throws IOException {
        Files.write(dir.resolve("1.terrain"), new TerrainData(128, 128, 1f, -10f, 50f).write());
        assertThatThrownBy(() -> LandBake.bake(dir)).isInstanceOf(IOException.class)
                .hasMessageContaining("terrain.t-1");
    }
}
