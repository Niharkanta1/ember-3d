package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.VertexAttributes;
import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.render.ModelInstances;
import dev.ember3d.render.QualityTier;
import org.junit.jupiter.api.Test;

/**
 * The grass shader and the record attributes it reads (F3-080), headless. BuiltInShadersTest checks its GLSL for
 * both platforms' headers; compiling needs a GPU: demo-ground does that on desktop and the phone.
 */
class GrassShaderTest {

    private final MaterialLibrary library = new MaterialLibrary(QualityTier.LOW_POLY, false);

    @Test
    void theGrassShaderIsBuiltInInstancedAndReadsTheRecordAndTheWind() {
        ShaderEntry entry = library.entry("ember.grass");

        assertThat(entry.problem).isNull();
        assertThat(entry.file.features()).contains("instanced", "lit", "fog", "shadowed");
        assertThat(entry.vertex.text).contains("attribute vec4 " + RecordBatch.PLACE + ";")
                .contains("attribute vec4 " + RecordBatch.LOOK + ";")
                .contains("attribute vec4 " + RecordBatch.ROOT + ";")
                .contains("uniform vec3 u_wind;");
        assertThat(entry.file.params()).extracting(Param::name).contains("fadeStart", "fadeEnd", "bend", "tint0",
                "tint7");
    }

    @Test
    void theRecordAttributesFillSixteenBytesInTheRecordsOrder() {
        VertexAttributes a = new VertexAttributes(RecordBatch.attributes());

        assertThat(a.vertexSize).isEqualTo(ModelInstances.RECORD_BYTES);
        assertThat(a.get(0).alias).isEqualTo(RecordBatch.PLACE);
        assertThat(a.get(0).offset).isZero();
        assertThat(a.get(1).offset).isEqualTo(8);
        assertThat(a.get(2).offset).isEqualTo(12);
        assertThat(a.get(2).normalized).as("the root colour arrives as 0 to 1").isTrue();
        assertThat(RecordBatch.FLOATS * 4).isEqualTo(ModelInstances.RECORD_BYTES);
        assertThat(java.util.Set.of(a.get(0).getKey(), a.get(1).getKey(), a.get(2).getKey()))
                .as("libGDX's shaders find locations by key: one each").hasSize(3);
    }
}
