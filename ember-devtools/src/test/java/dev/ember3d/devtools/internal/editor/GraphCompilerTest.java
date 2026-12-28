package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.devtools.internal.editor.GraphCompiler.Generated;
import dev.ember3d.devtools.internal.editor.GraphCompiler.Problem;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The shader that a graph makes (F3-119). */
class GraphCompilerTest {

    /** Fresnel, twice asked for, times a colour setting. */
    private static GraphRig rim() {
        GraphRig rig = new GraphRig(false);
        int color = rig.node("param.color", "name", "edge");
        int one = rig.node("fresnel");
        int same = rig.node("fresnel");
        int times = rig.node("multiply");
        int alone = rig.node("sine");
        rig.value(color, "value", 1f, 0.5f, 0f).link(one, "out", times, "a").link(color, "color", times, "b")
                .link(times, "out", rig.result(), "glow").link(same, "out", rig.result(), "roughness")
                .link(one, "out", alone, "x");
        return rig;
    }

    @Test
    void theTextIsTheGraphInOrderWithEqualPartsOnce() {
        Generated made = rim().compile();
        assertThat(made.problems()).isEmpty();
        assertThat(made.vertex()).as("the engine's own is enough").isNull();
        assertThat(made.fragment().text()).isEqualTo("""
                // Made from test.graph.json by the shader graph (F3-119). Do not edit: saving the graph writes over it.
                float graph_roughnessValue;
                #define EMBER_ROUGHNESS(x) graph_roughnessValue
                #include "ember/pbr.glsl"
                #include "ember/see_through.glsl"

                vec3 graph_normal()
                {
                #ifdef normalFlag
                #ifdef tangentFlag
                	return normalize(v_TBN[2]);
                #else
                	return normalize(v_normal);
                #endif
                #else
                	return vec3(0.0, 1.0, 0.0);
                #endif
                }

                void main()
                {
                	float window = seeThroughAlpha();
                	vec4 baseColor = getBaseColor();
                	float v1 = pow(1.0 - clamp(abs(dot(graph_normal(), normalize(u_cameraPosition.xyz - v_position))), \
                0.0, 1.0), 3.0);
                	graph_roughnessValue = v1;
                	baseColor.a *= window;
                	vec3 color = ember_pbrColor(baseColor);
                	vec3 v2 = vec3(v1) * u_edge.rgb;
                	color += v2;
                	ember_writeColor(color, baseColor);
                }
                """);
        assertThat(new JsonReader().parse(made.file()).get("params").get("edge").getString("default"))
                .isEqualTo("#ff8000ff");
        assertThat(rim().compile().fragment().text()).as("always the same").isEqualTo(made.fragment().text());
    }

    @Test
    void aVertexStageIsMadeForAnOffsetAndForTheModelsOwnSpace() {
        GraphRig flag = new GraphRig(false);
        int wave = flag.node("wind.wave");
        int join = flag.node("join3");
        flag.link(wave, "out", join, "z").link(join, "out", flag.result(), "offset");
        assertThat(flag.compile().problems()).isEmpty();
        assertThat(flag.compile().vertex().text()).contains("#define EMBER_VERTEX_OFFSET")
                .contains("return v2;").contains("dot(position, ");
        assertThat(flag.compile().file()).contains("\"vertex\": \"glsl.test.vert\"");

        GraphRig noise = new GraphRig(false);
        noise.link(noise.node("noise.value"), "out", noise.result(), "color");
        assertThat(noise.compile().vertex().text()).contains("EMBER_LOCAL_POSITION").doesNotContain("VERTEX_OFFSET");

        GraphRig wrong = new GraphRig(false);
        int side = wrong.node("side");
        wrong.link(side, "out", wrong.result(), "offset");
        assertThat(wrong.compile().problems()).singleElement().satisfies(p -> {
            assertThat(p.node()).isEqualTo(side);
            assertThat(p.text()).contains("vertex offset");
        });
    }

    @Test
    void lightAndDepthDecideWhatTheEngineAdds() {
        assertThat(rim().light("toon").compile().file()).contains("\"bands\"").contains("\"shadowed\"");
        assertThat(rim().light("none").compile().file()).doesNotContain("\"lit\"").contains("\"fog\"");
        GraphRig water = new GraphRig(false);
        water.link(water.node("depth.behind"), "thickness", water.result(), "alpha");
        assertThat(water.compile().file()).contains("\"sceneDepth\"");
        assertThat(water.compile().fragment().text()).contains("ember/scene_depth.glsl");
    }

    @Test
    void mistakesAreAtTheirNode() {
        GraphRig rig = new GraphRig(false);
        int sample = rig.node("texture");
        int named = rig.node("param.number", "name", "My name");
        int code = rig.node("code", "output", "float", "code", "if (true) {\nreturn 1.0;");
        rig.link(sample, "color", rig.result(), "color");
        assertThat(rig.compile().problems()).extracting(Problem::node).contains(sample, named, code);
    }

    /** What a driver says about the lines of a Code node is told at that node. */
    @Test
    void aCompilersLineLeadsToItsNode() {
        GraphRig rig = new GraphRig(false);
        int code = rig.node("code", "inputs", "a float", "output", "color", "code",
                "float b = a;\nreturn vec3(c);");
        rig.link(code, "out", rig.result(), "color");
        Generated made = rig.compile();
        List<String> lines = made.fragment().text().lines().toList();
        int line = lines.indexOf("return vec3(c);") + 1;
        List<Problem> found = GraphCompiler.problems(List.of("glsl.test.frag:" + line
                + ": 0(" + (line + 60) + ") : error C1503: undefined variable \"c\"",
                "shader.test: params.mirrorNormal: an engine uniform"), made, rig.graph(), "test", GraphRig.TYPES);
        assertThat(found).hasSize(2);
        assertThat(found.get(0).node()).isEqualTo(code);
        assertThat(found.get(0).text()).isEqualTo("error C1503: undefined variable \"c\"");
        assertThat(found.get(1).node()).isZero();
        int main = lines.indexOf("vec4 baseColor = getBaseColor();");
        assertThat(made.fragment().nodeAt(main)).isZero();
    }

    @Test
    void everyNodeMakesTextInEachKindOfGraph() {
        int made = 0;
        for (GraphTypes.Type type : GraphRig.TYPES.all()) {
            for (boolean post : new boolean[] {false, true}) {
                ShaderGraph graph = GraphSample.of(GraphRig.TYPES, type, post, "");
                if (graph != null) {
                    Generated each = new GraphCompiler(GraphRig.TYPES).compile(graph, "test");
                    assertThat(each.problems()).as(type.id()).isEmpty();
                    assertThat(each.fragment().text()).as(type.id()).doesNotContain("$").doesNotContain("@");
                    made++;
                }
            }
            assertThat(type.help()).as(type.id()).isNotBlank();
        }
        assertThat(made).isGreaterThan(100);
    }

    @Test
    @Tag("timing")
    void sixtyNodesTakeLessThanTenMilliseconds() {
        GraphRig rig = new GraphRig(false);
        int before = rig.node("noise.value");
        for (int i = 0; i < 59; i++) {
            int next = rig.node(i % 2 == 0 ? "add" : "mix");
            rig.link(before, "out", next, "a").value(next, "b", (float) i);
            before = next;
        }
        rig.link(before, "out", rig.result(), "color");
        rig.compile();
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 30; i++) {
            long begin = System.nanoTime();
            assertThat(rig.compile().problems()).isEmpty();
            new GraphCompiler(GraphRig.TYPES).pictures(rig.graph());
            best = Math.min(best, System.nanoTime() - begin);
        }
        System.out.println("60 nodes: " + best / 1e6 + " ms");
        assertThat(best / 1e6).isLessThan(10.0);
    }
}
