package dev.ember3d.tools.assets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What the import says about a model (F3-106, ED-062). */
class ImportReportTest {

    @TempDir
    Path dir;

    @Test
    void sizeTrianglesMaterialsAndTextureAreMeasured() throws IOException {
        TestModels.sheet(dir.resolve("a.gltf"), "p.png", 0);
        TestModels.picture(dir.resolve("p.png"), 64, 32);
        ModelReport report = ModelReport.of(dir.resolve("a.gltf"), List.of());
        assertThat(report.size()).containsExactly(2f, 3f, 0f);
        assertThat(report.base()).isZero();
        assertThat(report.triangles()).isEqualTo(2);
        assertThat(report.materials()).containsExactly("paint");
        assertThat(report.texture()).isEqualTo(64);
        assertThat(report.warnings()).isEmpty();
        assertThat(report.line()).isEqualTo("2.00 x 3.00 x 0.00 m, 2 triangles, 1 material");
    }

    @Test
    void missingTexturesTooManyBonesAndLargePicturesAreWarnedOf() throws IOException {
        TestModels.sheet(dir.resolve("a.gltf"), "gone.png", 49);
        assertThat(ModelReport.of(dir.resolve("a.gltf"), List.of("other.psd")).warnings()).containsExactly(
                "49 bones; the engine draws at most 48", "the texture other.psd is missing",
                "the texture gone.png is missing");
        TestModels.sheet(dir.resolve("b.gltf"), "big.png", 48);
        TestModels.picture(dir.resolve("big.png"), 4096, 8);
        assertThat(ModelReport.of(dir.resolve("b.gltf"), List.of()).warnings())
                .containsExactly("a texture of 4096 pixels is large for a phone (over 2048)");
    }

    @Test
    void theLimitIsTheEnginesOwn() throws IOException {
        // Not visible from here: the renderer keeps it to itself.
        String source = Files.readString(Path.of("../../ember-core/src/main/java/dev/ember3d/render/internal/"
                + "WorldPass.java"));
        assertThat(source).contains("MAX_BONES = " + ModelReport.MOST_BONES + ";");
    }

    @Test
    void aBrokenFileSaysWhy() throws IOException {
        Files.writeString(dir.resolve("x.gltf"), "{ \"meshes\": [] }");
        assertThatThrownBy(() -> ModelReport.of(dir.resolve("x.gltf"), List.of())).isInstanceOf(IOException.class)
                .hasMessage("x.gltf cannot be read as glTF: it has no \"asset\"");
    }
}
