package dev.ember3d.devtools.internal.editor;

import dev.ember3d.devtools.internal.editor.ShaderGraph.Link;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Node;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Makes shader graphs for tests (F3-119). */
final class GraphRig {

    static final GraphTypes TYPES = GraphTypes.read();

    private ShaderGraph graph;

    GraphRig(boolean post) {
        graph = ShaderGraph.empty(post);
    }

    /** @param words key and word by turns */
    int node(String type, String... words) {
        int id = graph.freeId();
        Map<String, String> with = new TreeMap<>();
        for (int i = 0; i < words.length; i += 2) {
            with.put(words[i], words[i + 1]);
        }
        graph = graph.add(new Node(id, type, id * 200f, 0f, Map.of(), with));
        return id;
    }

    GraphRig value(int node, String input, Float... numbers) {
        graph = graph.with(graph.node(node).with(input, List.of(numbers)));
        return this;
    }

    GraphRig link(int from, String output, int to, String input) {
        graph = graph.with(new Link(from, output, to, input));
        return this;
    }

    GraphRig light(String light) {
        graph = graph.lit(light);
        return this;
    }

    /** The number of the result's node. */
    int result() {
        return graph.output().id();
    }

    ShaderGraph graph() {
        return graph;
    }

    GraphCompiler.Generated compile() {
        return new GraphCompiler(TYPES).compile(graph, "test");
    }
}
