package dev.ember3d.devtools.internal.editor;

import dev.ember3d.devtools.internal.editor.GraphTypes.Kind;
import dev.ember3d.devtools.internal.editor.GraphTypes.Type;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Link;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Node;
import java.util.Map;
import java.util.TreeMap;

/** A graph with one node, to see that every kind of node compiles (F3-119): all that it gives is in the result. */
final class GraphSample {

    private GraphSample() {
    }

    /** Null when graphs of this kind cannot have the node. */
    static ShaderGraph of(GraphTypes types, Type type, boolean post, String choice) {
        if (type.isOutput() || !type.fits(post)) {
            return null;
        }
        ShaderGraph graph = ShaderGraph.empty(post);
        int result = graph.output().id();
        graph = graph.add(new Node(2, type.id(), 0f, 0f, Map.of(), new TreeMap<>(Map.of("name", "mine", "choice",
                choice, "inputs", "a float, b vec3", "output", "color", "code", "return a * b + u_time;"))));
        for (GraphTypes.In in : type.in()) {
            if (in.kind() == Kind.TEXTURE) {
                int picture = graph.freeId();
                graph = graph.add(node(picture, "param.texture", "picture"))
                        .with(new Link(picture, "out", 2, in.name()));
            }
        }
        int sum = 0;
        for (GraphTypes.Out out : type.out()) {
            Link value = new Link(2, out.name(), 0, "");
            Kind kind = graph.outputKind(types, 2, out.name());
            if (kind == Kind.TEXTURE || kind == Kind.TWO) {   // what the result cannot take goes through another node
                int between = graph.freeId();
                graph = graph.add(node(between, kind == Kind.TWO ? "split2" : "texture", ""))
                        .with(new Link(2, out.name(), between, kind == Kind.TWO ? "x" : "texture"));
                value = new Link(between, kind == Kind.TWO ? "x" : "color", 0, "");
            }
            int add = graph.freeId();
            graph = graph.add(node(add, "add", "")).with(new Link(value.from(), value.output(), add, "a"));
            graph = sum == 0 ? graph : graph.with(new Link(sum, "out", add, "b"));
            sum = add;
        }
        return graph.with(new Link(sum, "out", result, "color"));
    }

    private static Node node(int id, String type, String name) {
        return new Node(id, type, 0f, 0f, Map.of(), name.isEmpty() ? Map.of() : Map.of("name", name));
    }
}
