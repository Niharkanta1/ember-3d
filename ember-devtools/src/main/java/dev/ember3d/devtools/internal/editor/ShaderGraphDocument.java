package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * An open shader graph (F3-119). The graph's own file is only for the editor; the shader and the GLSL that are made of
 * it are saved with it, and are all that games and builds know.
 */
final class ShaderGraphDocument extends Document<ShaderGraph> {

    static final String FOLDER = "shaders/";
    static final String ENDING = ".graph.json";
    private static final String SHADER = ".shader.json";
    private static final String PREFIX = "shader.";

    private final GraphTypes types;
    private ShaderGraph graph;
    private ShaderGraph compiled;
    private GraphCompiler.Generated generated;

    ShaderGraphDocument(String id, GraphTypes types, ShaderGraph graph) {
        super(id);
        this.types = types;
        this.graph = graph;
    }

    /** Where the graph of a shader is, or would be. */
    static String path(String shaderPath) {
        return shaderPath.endsWith(SHADER) ? shaderPath.substring(0, shaderPath.length() - SHADER.length()) + ENDING
                : null;
    }

    /** Whether a shader of the game was made from a graph, so that it can be opened. */
    static boolean isGraph(Assets assets, String id, Path assetsDir) {
        if (assetsDir == null || !"shader".equals(assets.type(id)) || !assets.isLoaded(id) || !id.startsWith(PREFIX)) {
            return false;
        }
        String path = path(assets.path(id));
        return path != null && Files.isRegularFile(assetsDir.resolve(path));
    }

    /** @throws IllegalArgumentException when its file cannot be used */
    static ShaderGraphDocument open(Assets assets, String id, Path assetsDir, GraphTypes types) {
        String path = path(assets.path(id));
        try {
            ShaderGraphDocument out = new ShaderGraphDocument(id, types, ShaderGraph.of(
                    new JsonReader().parse(PrefabFiles.read(assetsDir, path))));
            out.path = path;
            List<Part> there = new ArrayList<>();
            for (Part each : out.parts()) {
                byte[] now = PrefabFiles.readBytes(assetsDir, each.path());
                if (assets.contains(each.id()) && now != null) {
                    there.add(new Part(each.id(), each.path(), each.type(), now));
                }
            }
            out.opened(there);
            return out;
        } catch (IOException e) {
            throw new IllegalArgumentException("Cannot read " + path + ": " + e.getMessage(), e);
        }
    }

    /** The shader's name without {@code shader.}. */
    String name() {
        return id.startsWith(PREFIX) ? id.substring(PREFIX.length()) : id;
    }

    /** What the graph makes now. */
    GraphCompiler.Generated generated() {
        if (compiled != graph) {
            generated = new GraphCompiler(types).compile(graph, name());
            compiled = graph;
        }
        return generated;
    }

    @Override
    ShaderGraph content() {
        return graph;
    }

    @Override
    void put(ShaderGraph content) {
        graph = content;
    }

    @Override
    ShaderGraph read(JsonValue json) {
        return ShaderGraph.of(json);
    }

    @Override
    Edit edit(ShaderGraph before, ShaderGraph after, String label) {
        return new Change(this, before, after, label);
    }

    @Override
    Supplier<String> text() {
        return graph::text;
    }

    @Override
    boolean isListed() {
        return false;
    }

    @Override
    List<Part> parts() {
        GraphCompiler.Generated now = generated();
        String stem = path.substring(0, path.length() - ENDING.length());
        List<Part> out = new ArrayList<>();
        out.add(part(GraphCompiler.fragmentId(name()), stem + ".frag", "glsl", now.fragment().text()));
        if (now.vertex() != null) {
            out.add(part(GraphCompiler.vertexId(name()), stem + ".vert", "glsl", now.vertex().text()));
        }
        out.add(part(id, stem + SHADER, "shader", now.file()));
        return out;
    }

    private static Part part(String id, String path, String type, String text) {
        return new Part(id, path, type, text.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    String type() {
        return "shader";
    }

    private record Change(ShaderGraphDocument document, ShaderGraph before, ShaderGraph after, String label)
            implements Edit {

        @Override
        public void apply() {
            document.show(after);
        }

        @Override
        public void revert() {
            document.show(before);
        }

        /** Nodes that did not change are the same ones in both. */
        @Override
        public long bytes() {
            return 200 + 8L * (before.nodes().size() + after.nodes().size() + before.links().size()
                    + after.links().size()) + 400;
        }

        @Override
        public boolean changesNothing() {
            return before.equals(after);
        }
    }
}
