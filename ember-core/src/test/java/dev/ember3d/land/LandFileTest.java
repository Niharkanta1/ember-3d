package dev.ember3d.land;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.scene3d.LevelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The two files of a land (F3-183). */
class LandFileTest {

    @TempDir
    Path folder;

    @Test
    void aLandKnowsItsPiecesAndIsKnownFromAfar() throws Exception {
        try (LandFixture f = new LandFixture(folder, 3, 2).write(2, "1-1", true).open()) {
            Land land = f.land;
            assertThat(land.across()).isEqualTo(3);
            assertThat(land.down()).isEqualTo(2);
            assertThat(land.minX()).isEqualTo(-96f);
            assertThat(land.map(2, 1)).isEqualTo("map.2-1");
            assertThat(land.map(1, 1)).isNull();
            assertThat(land.map(3, 0)).isNull();
            assertThat(land.pieceX(-96.5f)).isEqualTo(-1);
            assertThat(land.pieceX(33f)).isEqualTo(2);
            assertThat(land.isExact(50f, -20f)).isFalse();
            assertThat(land.heightAt(-80f, -48f)).isCloseTo(LandFixture.hill(-80f, -48f), within(0.001f));
            assertThat(land.heightAt(50f, -20f)).isCloseTo(LandFixture.hill(50f, -20f), within(1f));
            assertThat(land.heightAt(0f, 40f)).as("the place without a map").isNaN();
            assertThat(land.heightAt(200f, 0f)).isNaN();
        }
    }

    @Test
    void theFarFileComesBackAsItWas() throws Exception {
        try (LandFixture f = new LandFixture(folder, 3, 2).write(0, "1-1", true)) {
            LandFar far = f.bake("1-1");
            byte[] file = far.write();
            LandFar again = LandFar.read(file);
            assertThat(again.write()).isEqualTo(file);
            assertThat(again.metres()).isEqualTo(16f);
            assertThat(again.colour(2, 2, 1)).isCloseTo(0.4f, within(0.01f));
            assertThat(again.beyond(1, 0, -1, 20)).as("one metre into the piece before")
                    .isCloseTo(LandFixture.hill(-33f, -44f), within(0.001f));
            assertThat(again.beyond(1, 0, 20, 65)).as("nothing below").isNaN();
            assertThat(again.beyond(0, 0, -1, 20)).as("the land's edge").isNaN();
            assertThatThrownBy(() -> LandFar.read(Arrays.copyOf(file, file.length / 2)))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("damaged");
            assertThatThrownBy(() -> LandFar.read(new byte[60])).hasMessageContaining("no far view");
        }
    }

    @Test
    void whatIsWrongInTheFileIsNamed() throws Exception {
        try (LandFixture f = new LandFixture(folder, 2, 1).write(0, null, false).open()) {
            assertThat(problems(f, "{version: 2}")).contains("needs \"version\": 1");
            assertThat(problems(f, "{version: 1, piece: 64, maps: [[\"map.0-0\", \"map.no\"]]}")).contains("'map.no'");
            assertThat(problems(f, "{version: 1, piece: 64, maps: [[\"map.0-0\", \"map.0-0\"]]}")).contains("twice");
            assertThat(problems(f, "{version: 1, piece: 64, maps: [[\"map.0-0\"], []]}")).contains("row 1");
            assertThat(problems(f, "{version: 1, piece: 3, maps: [[\"map.0-0\"]]}")).contains("\"piece\"");
            assertThat(problems(f, "{version: 1, piece: 64, far: \"far.x\", hills: 1, maps: [[\"map.0-0\"]]}"))
                    .contains("'far.x'").contains("\"hills\"");
            assertThatThrownBy(() -> Land.read(f.assets, "land.none")).isInstanceOf(LevelException.class)
                    .hasMessageContaining("land.none");
        }
    }

    private static String problems(LandFixture f, String json) {
        List<String> out = new ArrayList<>();
        Land.read(f.assets, "land.hills", new JsonReader().parse(json), out);
        return String.join("\n", out);
    }

    @Test
    void aFarViewOfAnotherLandIsRefused() throws Exception {
        try (LandFixture f = new LandFixture(folder, 2, 1).write(0, null, true)) {
            byte[] far = Files.readAllBytes(folder.resolve("hills.far"));
            try (LandFixture other = new LandFixture(folder, 2, 2).write(0, null, true)) {
                Files.write(folder.resolve("hills.far"), far);
                assertThatThrownBy(other::open).hasMessageContaining("made for another land of 2 x 1");
            }
        }
    }
}
