package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.assets.internal.ShaderFiles.Param;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Include resolution, the engine header and error line mapping (F3-011). */
class GlslAssemblerTest {

    private static GlslAssembler.Sources sources(Map<String, String> files) {
        return files::get;
    }

    @Test
    void includesEachFileOnceInPlaceAndKnowsWhereEveryLineCameFrom() {
        Map<String, String> files = Map.of(
                "root", "#include \"glsl.x\"\n#include \"glsl.y\"\n#include \"glsl.x\"\nvoid main() {}\n",
                "glsl.x", "float x;\n",
                "glsl.y", "#include \"glsl.x\"\nfloat y;\n");

        GlslAssembler.Result r = GlslAssembler.assemble("// h1\n// h2\n", "root", sources(files));

        assertThat(r.text).isEqualTo("// h1\n// h2\nfloat x;\n// included glsl.x\n// included glsl.x\nfloat y;\n"
                + "// included glsl.y\n// included glsl.x\nvoid main() {}\n");
        assertThat(r.lineCount()).isEqualTo(9);
        assertThat(r.where(1)).isEqualTo("(engine header):1");
        assertThat(r.where(3)).isEqualTo("glsl.x:1");
        assertThat(r.where(4)).isEqualTo("root:1");
        assertThat(r.where(5)).as("y's include of x, already included").isEqualTo("glsl.y:1");
        assertThat(r.where(6)).isEqualTo("glsl.y:2");
        assertThat(r.where(9)).isEqualTo("root:4");
        assertThat(r.where(10)).isNull();
    }

    @Test
    void missingFilesCyclesAngleIncludesAndVersionLinesAreErrors() {
        assertThatThrownBy(() -> GlslAssembler.assemble("", "root", sources(Map.of("root", "#include \"glsl.nope\"\n"))))
                .hasMessage("root:1: includes 'glsl.nope', which does not exist (expected a glsl asset ID)");
        assertThatThrownBy(() -> GlslAssembler.assemble("", "root", sources(Map.of("root", "\n#include \"ember/nope.glsl\""))))
                .hasMessageStartingWith("root:2: includes 'ember/nope.glsl', which does not exist (engine chunks:");
        assertThatThrownBy(() -> GlslAssembler.assemble("", "a", sources(Map.of("a", "#include \"b\"\n",
                "b", "x\n#include \"a\"\n"))))
                .hasMessage("b:2: include cycle: a -> b -> a");
        assertThatThrownBy(() -> GlslAssembler.assemble("", "a", sources(Map.of("a", "#include <lights.glsl>\n"))))
                .hasMessageContaining("a:1: write includes as #include \"ember/chunk.glsl\"");
        assertThatThrownBy(() -> GlslAssembler.assemble("", "a", sources(Map.of("a", "#version 330\n"))))
                .hasMessage("a:1: GLSL files have no #version line; the engine adds it for each platform");
        assertThatThrownBy(() -> GlslAssembler.assemble("", "gone", sources(Map.of())))
                .hasMessage("GLSL file 'gone' does not exist");
    }

    @Test
    void theHeaderDeclaresTheStageTheCompatibilityLayerAndOneUniformPerParameter() {
        List<Param> params = List.of(new Param("tint", ParamType.COLOR, new float[4], null),
                new Param("mask", ParamType.TEXTURE, new float[4], null),
                new Param("count", ParamType.INT, new float[4], null));

        String vs = GlslAssembler.header(true, params);
        String fs = GlslAssembler.header(false, params);

        assertThat(vs).startsWith("#define EMBER_VERTEX\n").contains("#define attribute in\n#define varying out\n")
                .doesNotContain("out_FragColor");
        assertThat(fs).startsWith("#define EMBER_FRAGMENT\n").contains("#define varying in\nout vec4 out_FragColor;\n");
        for (String h : List.of(vs, fs)) {
            assertThat(h).contains("precision highp float;\nprecision highp int;")
                    .contains("uniform float u_time;\nuniform float u_deltaTime;\nuniform vec2 u_screenSize;\n"
                            + "uniform vec2 u_cameraNearFar;\n")
                    .endsWith("uniform vec4 u_tint;\nuniform sampler2D u_mask;\nuniform int u_count;\n");
        }
    }

    @Test
    void driverMessagesAreMappedToFilesAndLines() {
        GlslAssembler.Result vs = GlslAssembler.assemble("// h\n", "v", sources(Map.of("v", "a\nb\n")));
        GlslAssembler.Result fs = GlslAssembler.assemble("// h\n", "glsl.water.frag",
                sources(Map.of("glsl.water.frag", "one\ntwo\nthree\n")));
        String log = "Vertex shader\nERROR: 0:4: 'x' : undeclared identifier\n"
                + "Fragment shader:\n0(5) : error C1008: undefined variable \"wavez\"\n"
                + "0:6(12): error: syntax error\nERROR: 0:1: '' : prefix problem\n";

        String mapped = GlslAssembler.mapLog(log, 2, vs, fs);

        assertThat(mapped).isEqualTo("""
                v:1: ERROR: 0:4: 'x' : undeclared identifier
                glsl.water.frag:2: 0(5) : error C1008: undefined variable "wavez"
                glsl.water.frag:3: 0:6(12): error: syntax error
                (defines): ERROR: 0:1: '' : prefix problem""");
        assertThat(GlslAssembler.mapLog("link failed: varyings differ", 2, vs, fs))
                .as("link errors pass through").isEqualTo("link failed: varyings differ");
        assertThat(GlslAssembler.lineCount("#version 330\n#define GLSL3\n#define a\n")).isEqualTo(3);
    }
}
