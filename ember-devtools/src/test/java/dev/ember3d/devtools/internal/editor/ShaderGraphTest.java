package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.devtools.internal.editor.GraphTypes.Kind;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Link;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Note;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Graphs: their types, lines, changes and files (F3-119). */
class ShaderGraphTest {

    @Test
    void numbersWidenAndOtherJoinsAreRefused() {
        GraphRig rig = new GraphRig(false);
        int number = rig.node("number");
        int color = rig.node("color");
        int uv = rig.node("uv");
        int picture = rig.node("param.texture", "name", "a");
        int add = rig.node("add");
        int fresnel = rig.node("fresnel");
        assertThat(rig.graph().refuses(GraphRig.TYPES, new Link(number, "out", rig.result(), "color"))).isNull();
        assertThat(rig.graph().refuses(GraphRig.TYPES, new Link(color, "out", fresnel, "power"))).contains("Split");
        assertThat(rig.graph().refuses(GraphRig.TYPES, new Link(picture, "out", add, "a"))).contains("Sample");
        rig.link(color, "out", add, "a");
        assertThat(rig.graph().kinds(GraphRig.TYPES).get(add)).isEqualTo(Kind.COLOR);
        assertThat(rig.graph().refuses(GraphRig.TYPES, new Link(uv, "out", add, "b"))).contains("Add");
        assertThat(rig.graph().refuses(GraphRig.TYPES, new Link(number, "out", add, "b"))).isNull();
        int second = rig.node("sine");
        rig.link(add, "out", second, "x");
        assertThat(rig.graph().refuses(GraphRig.TYPES, new Link(second, "out", add, "b"))).contains("circle");
        assertThat(rig.graph().outputKind(GraphRig.TYPES, second, "out")).as("it goes on").isEqualTo(Kind.COLOR);
    }

    @Test
    void theFileGivesTheSameGraphAndTheSameText() {
        GraphRig rig = new GraphRig(true);
        int code = rig.node("code", "inputs", "a float", "output", "color", "code", "// \"quoted\"\nreturn vec3(a);");
        rig.value(code, "a", 0.25f).link(code, "out", rig.result(), "color");
        ShaderGraph graph = rig.graph().noted(List.of(new Note("what it does", 1f, 2f, 300f, 200f)));
        ShaderGraph read = ShaderGraph.of(new JsonReader().parse(graph.text()));
        assertThat(read).isEqualTo(graph);
        assertThat(read.text()).isEqualTo(graph.text());
        assertThatThrownBy(() -> ShaderGraph.of(new JsonReader().parse("{ \"version\": 9, \"nodes\": [] }")))
                .hasMessageContaining("version 9");
    }

    @Test
    void copiesKeepTheLinesBetweenThem() {
        GraphRig rig = new GraphRig(false);
        int a = rig.node("noise.value");
        int b = rig.node("sine");
        rig.link(a, "out", b, "x").link(b, "out", rig.result(), "color");
        ShaderGraph copied = rig.graph().only(List.of(a, b, rig.result()));
        assertThat(copied.nodes()).hasSize(2);
        assertThat(copied.links()).hasSize(1);
        List<Integer> made = new ArrayList<>();
        ShaderGraph now = rig.graph().paste(copied, 10f, 20f, made);
        assertThat(made).hasSize(2);
        assertThat(now.into(made.get(1), "x").from()).isEqualTo(made.get(0));
        assertThat(now.without(List.of(a, b, rig.result())).nodes()).hasSize(3);
    }

    @Test
    void savingWritesTheShaderAndListsOnlyThat(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("manifest.json"), "{ \"version\": 1, \"assets\": [\n] }\n");
        GraphRig rig = new GraphRig(false);
        rig.link(rig.node("fresnel"), "out", rig.result(), "glow");
        ShaderGraphDocument doc = new ShaderGraphDocument("shader.rim", GraphRig.TYPES, rig.graph());
        doc.path = "shaders/rim.graph.json";
        doc.manifest = "manifest.json";
        doc.isNew = true;
        doc.save(dir);
        String manifest = Files.readString(dir.resolve("manifest.json"));
        assertThat(manifest).contains("\"shader.rim\"").contains("shaders/rim.shader.json").contains("glsl.rim.frag")
                .doesNotContain("graph.json").doesNotContain("rim.vert");
        assertThat(dir.resolve("shaders/rim.graph.json")).exists();
        assertThat(doc.unsaved()).isFalse();

        doc.beginStep("a wave");
        int wave = doc.content().freeId();
        doc.change(doc.content().add(new ShaderGraph.Node(wave, "wind.wave", 0f, 0f, java.util.Map.of(),
                java.util.Map.of())).with(new Link(wave, "out", 1, "offset")));
        doc.endStep();
        doc.save(dir);
        assertThat(Files.readString(dir.resolve("manifest.json"))).as("a file that came with a change")
                .contains("glsl.rim.vert");
        assertThat(dir.resolve("shaders/rim.vert")).exists();
    }
}
