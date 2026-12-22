package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReadyGraphsTest {

    /** With this in the environment the demo's files are written anew, after a change of a graph or a node. */
    private static final String WRITE = "EMBER_WRITE_GRAPHS";

    @Test
    void theReadyGraphsAreRightAndCheapEnough() {
        for (ReadyGraphs.Ready each : ReadyGraphs.ALL) {
            GraphCompiler.Generated made = new GraphCompiler(GraphRig.TYPES).compile(each.graph(), "ready");
            assertThat(made.problems()).as(each.title()).isEmpty();
            assertThat(made.reads()).as(each.title()).isLessThanOrEqualTo(GraphEditor.MOST_READS);
            assertThat(made.cost()).as(each.title()).isLessThanOrEqualTo(GraphEditor.PBR_COST);
            assertThat(each.graph().links()).as(each.title()).allSatisfy(link ->
                    assertThat(each.graph().refuses(GraphRig.TYPES, link)).isNull());
        }
    }

    /** demo-shaders shows them all; its files are what the editor writes for the graphs of today. */
    @Test
    void theDemoHasWhatTheGraphsMake() throws Exception {
        Path assets = Path.of("..", "demos", "demo-shaders", "core", "assets");
        String manifest = Files.readString(assets.resolve("manifest.json"));
        List<String> missing = new ArrayList<>();
        for (ReadyGraphs.Ready each : ReadyGraphs.ALL) {
            String name = "graph-" + each.file();
            ShaderGraphDocument document = new ShaderGraphDocument("shader." + name, GraphRig.TYPES, each.graph());
            document.path = ShaderGraphDocument.FOLDER + name + ShaderGraphDocument.ENDING;
            write(assets.resolve(document.path), document.text().get());
            for (Document.Part part : document.parts()) {
                write(assets.resolve(part.path()), new String(part.bytes(), StandardCharsets.UTF_8));
                if (!manifest.contains("\"" + part.id() + "\"")) {
                    missing.add(part.id() + " " + part.path());
                }
            }
        }
        assertThat(missing).isEmpty();
    }

    private static void write(Path file, String text) throws Exception {
        if (System.getenv(WRITE) != null) {
            Files.writeString(file, text);
        }
        assertThat(Files.readString(file).replace("\r\n", "\n")).as(file + " (run with " + WRITE + "=1 to write it)")
                .isEqualTo(text);
    }
}
