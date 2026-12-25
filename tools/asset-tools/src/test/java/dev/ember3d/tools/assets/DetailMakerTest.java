package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The simpler models that {@code makeDetail} makes (F3-159). */
class DetailMakerTest {

    @TempDir
    private Path assets;

    /** The urn of {@code demo-shaders}: 8 192 triangles. */
    private final Path urn = Path.of("../../demos/demo-shaders/desktop/src/dev/large/models/urn.gltf");

    @BeforeEach
    void copy() throws IOException {
        Files.createDirectories(assets.resolve("models"));
        Files.copy(urn, assets.resolve("models/urn.gltf"));
        Files.writeString(assets.resolve("manifest.json"), """
                { "version": 1, "assets": [
                  { "id": "model.urn", "path": "models/urn.gltf", "type": "model", "group": "hall" } ] }
                """);
    }

    @Test
    void bothLevelsAreMadeAndEnterTheManifestInTheGroupOfTheModel() throws IOException {
        assumeTrue(BlenderFinder.find(null) != null, "no Blender on this computer");

        List<DetailMaker.Level> made = DetailMaker.make(assets, "model.urn", 0.3f, 0.08f, false, null);

        assertThat(made).extracting(DetailMaker.Level::id).containsExactly("model.urn.middle", "model.urn.far");
        assertThat(made.get(0).before()).isEqualTo(8192);
        assertThat(made.get(0).triangles()).isBetween(2200, 2500);
        assertThat(made.get(1).triangles()).isBetween(550, 700);
        JsonValue entries = new JsonReader().parse(Files.readString(assets.resolve("manifest.json"))).get("assets");
        assertThat(entries.size).isEqualTo(3);
        assertThat(entries.get(2).getString("path")).isEqualTo("models/urn-far.gltf");
        assertThat(entries.get(2).getString("group")).isEqualTo("hall");
        ModelReport whole = ModelReport.of(assets.resolve("models/urn.gltf"), List.of());
        ModelReport far = ModelReport.of(assets.resolve("models/urn-far.gltf"), List.of());
        for (int i = 0; i < 3; i++) {
            assertThat(far.size()[i]).isBetween(whole.size()[i] * 0.95f, whole.size()[i] * 1.05f);
        }

        assertThatThrownBy(() -> DetailMaker.make(assets, "model.urn", 0.3f, 0.08f, false, null))
                .hasMessageContaining("models/urn-middle.gltf is there already");
        assertThatThrownBy(() -> DetailMaker.make(assets, "model.urn.far", 0.3f, 0.08f, true, null))
                .hasMessageContaining("a simpler model itself");
    }

    @Test
    void whatCannotBeMadeIsSaid() {
        assertThatThrownBy(() -> DetailMaker.make(assets, "model.vase", 0.3f, 0.08f, false, null))
                .hasMessageContaining("no model \"model.vase\"");
        assertThatThrownBy(() -> DetailMaker.make(assets, "model.urn", 0.1f, 0.3f, false, null))
                .hasMessageContaining("shares");
    }
}
