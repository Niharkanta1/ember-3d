package dev.ember3d.devtools.internal.editor;

import dev.ember3d.devtools.internal.editor.GraphTypes.In;
import dev.ember3d.devtools.internal.editor.GraphTypes.Kind;
import dev.ember3d.devtools.internal.editor.GraphTypes.Out;
import dev.ember3d.devtools.internal.editor.GraphTypes.Type;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Link;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Node;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Makes a shader of a graph (F3-119): its nodes in order, equal parts once, those that nothing uses left out, joined to
 * the engine's chunks, which bring light, shadow, fog, skinning and instances. The same graph always gives the same
 * text.
 */
final class GraphCompiler {

    /** The parameters of {@code ember.toon}, which its light needs. */
    private static final List<String> TOON = List.of(
            "\"bands\": { \"type\": \"float\", \"default\": 3 }",
            "\"bandSoftness\": { \"type\": \"float\", \"default\": 0.05 }",
            "\"highlightThreshold\": { \"type\": \"float\", \"default\": 0.6 }",
            "\"highlightStrength\": { \"type\": \"float\", \"default\": 1 }",
            "\"shadowBrightness\": { \"type\": \"float\", \"default\": 0.35 }",
            "\"rimColor\": { \"type\": \"color\", \"default\": \"#ffffff\" }",
            "\"rimWidth\": { \"type\": \"float\", \"default\": 0.3 }",
            "\"rimStrength\": { \"type\": \"float\", \"default\": 0.25 }");
    private static final Pattern NAME = Pattern.compile("\\$([a-zA-Z]+)");
    private static final Pattern PLACE = Pattern.compile("^([\\w.\\-]+):(\\d+): (.*)$");

    /** A mistake. @param node that has it, or 0 for the whole graph */
    record Problem(int node, String text) {
    }

    /** GLSL whose lines know their node, 0 for those that belong to none. */
    record Text(String text, int[] nodes) {

        int nodeAt(int line) {
            return line < 1 || line > nodes.length ? 0 : nodes[line - 1];
        }
    }

    /**
     * @param file the text of the {@code .shader.json}
     * @param vertex null when the engine's standard one does
     * @param cost about how many simple steps a GPU needs for the nodes, for one point
     * @param reads how often it looks into a picture
     */
    record Generated(String file, Text fragment, Text vertex, List<Problem> problems, int cost, int reads) {
    }

    /** The picture that the nodes show. @param shown the number that {@code u_show} is for a node's output */
    record Pictures(String fragment, Map<Integer, Integer> shown, Map<String, Node> params) {
    }

    private final GraphTypes types;

    GraphCompiler(GraphTypes types) {
        this.types = types;
    }

    /** The IDs of the two GLSL files of a shader {@code shader.<name>}. */
    static String fragmentId(String name) {
        return "glsl." + name + ".frag";
    }

    static String vertexId(String name) {
        return "glsl." + name + ".vert";
    }

    /** @param name without {@code shader.}; IDs and the note about where it comes from are made of it */
    Generated compile(ShaderGraph graph, String name) {
        List<Problem> problems = new ArrayList<>();
        check(graph, problems);
        String made = "// Made from " + name
                + ".graph.json by the shader graph (F3-119). Do not edit: saving the graph "
                + "writes over it.";
        Run fragment = new Run(graph, graph.post() ? GraphStage.POST : GraphStage.SURFACE, problems);
        Text frag = graph.post() ? post(graph, fragment, made) : surface(graph, fragment, made);
        Run vertex = new Run(graph, GraphStage.VERTEX, problems);
        Text vert = graph.post() ? null : vertex(graph, vertex, fragment.used, made);
        return new Generated(file(graph, name, vert != null, fragment.used.contains("thickness")
                || fragment.used.contains("behind")), frag, vert, List.copyOf(new LinkedHashSet<>(problems)),
                fragment.cost + vertex.cost, fragment.reads + vertex.reads);
    }

    private void check(ShaderGraph graph, List<Problem> problems) {
        Map<String, String> params = new HashMap<>();
        for (Node n : graph.nodes()) {
            Type type = types.find(n.type());
            if (type == null) {
                problems.add(new Problem(n.id(), "there is no node \"" + n.type() + "\" in this editor"));
                continue;
            }
            if (type.isParam()) {
                String name = n.word("name");
                if (!name.matches("[a-z][A-Za-z0-9]*")) {
                    problems.add(new Problem(n.id(), "its name must begin with a small letter and have only letters "
                            + "and digits"));
                } else if (!params.computeIfAbsent(name, any -> type.param()).equals(type.param())) {
                    problems.add(new Problem(n.id(), "another setting is called " + name + " and is of another kind"));
                }
            }
            if (type.isCode() && balance(n.word("code")) != 0) {
                problems.add(new Problem(n.id(), "its brackets { } do not match"));
            }
        }
        for (Link each : graph.links()) {
            String wrong = graph.refusesAlone(types, each);
            if (wrong != null && graph.node(each.to()) != null) {
                problems.add(new Problem(each.to(), wrong));
            }
        }
        Map.Entry<Integer, String> wide = graph.widths(types);
        if (wide != null) {
            problems.add(new Problem(wide.getKey(), wide.getValue()));
        }
    }

    private static int balance(String code) {
        int open = 0;
        for (int i = 0; i < code.length(); i++) {
            open += code.charAt(i) == '{' ? 1 : code.charAt(i) == '}' ? -1 : 0;
            if (open < 0) {
                return open;
            }
        }
        return open;
    }

    // ---- The two stages ----

    private Text surface(ShaderGraph graph, Run run, String made) {
        Node output = graph.output();
        String color = run.output(output, "color");
        String alpha = run.output(output, "alpha");
        int before = output.id();
        run.line(before, "vec4 baseColor = " + (color != null && alpha != null ? "vec4(" + color + ", " + alpha + ")"
                : "getBaseColor()") + ";");
        if (color != null && alpha == null) {
            run.line(before, "baseColor.rgb = " + color + ";");
        } else if (color == null && alpha != null) {
            run.line(before, "baseColor.a = " + alpha + ";");
        }
        String cutoff = run.output(output, "cutoff");
        if (cutoff != null) {
            run.line(before, "if (baseColor.a < " + cutoff + ") {");
            run.line(before, "\tdiscard;");
            run.line(before, "}");
        }
        boolean lit = !graph.light().equals("none");
        List<String> hooks = new ArrayList<>();
        for (String[] each : new String[][] {{"roughness", "float", "ROUGHNESS"}, {"metal", "float", "METAL"},
                {"normal", "vec3", "NORMAL"}}) {
            String value = lit ? run.output(output, each[0]) : null;
            if (value != null) {
                hooks.add(each[1] + " graph_" + each[0] + "Value;");
                hooks.add("#define EMBER_" + each[2] + "(x) graph_" + each[0] + "Value");
                run.line(before, "graph_" + each[0] + "Value = " + (each[1].equals("vec3") ? "normalize(" + value + ")"
                        : value) + ";");
            }
        }
        run.line(0, "baseColor.a *= window;");
        run.line(0, "vec3 color = " + (lit ? "ember_pbrColor(baseColor)" : "baseColor.rgb") + ";");
        if (graph.light().equals("toon")) {
            run.line(0, "#ifndef unlitFlag");
            run.line(0, "color += ember_rim(EMBER_NORMAL(getNormal()), normalize(u_cameraPosition.xyz - v_position), "
                    + "u_rimColor.rgb, u_rimWidth, u_rimStrength);");
            run.line(0, "#endif");
        }
        String glow = run.output(output, "glow");
        if (glow != null) {
            run.line(before, "color += " + glow + ";");
        }
        run.line(0, "ember_writeColor(color, baseColor);");

        Sheet out = new Sheet();
        out.add(0, made);
        if (run.used.contains("uv")) {
            withUv(out);
        }
        hooks.forEach(each -> out.add(before, each));
        out.add(0, "#include \"ember/" + (lit ? graph.light() : "output") + ".glsl\"");
        out.add(0, "#include \"ember/see_through.glsl\"");
        if (run.used.contains("thickness") || run.used.contains("behind")) {
            out.add(0, "#include \"ember/scene_depth.glsl\"");
        }
        if (run.used.contains("uv")) {
            out.add(0, "#include \"ember/uv.glsl\"");
        }
        run.includes.forEach(each -> out.add(0, "#include \"" + each + "\""));
        if (run.used.contains("local") || run.used.contains("place")) {
            out.add(0, "varying vec3 v_localPosition;");
        }
        if (run.used.contains("localNormal")) {
            out.add(0, "varying vec3 v_localNormal;");
        }
        run.functions(out);
        out.add(0, "");
        out.add(0, "void main()");
        out.add(0, "{");
        out.add(0, "\tfloat window = seeThroughAlpha();");
        out.add(run.body);
        out.add(0, "}");
        return out.text();
    }

    private Text post(ShaderGraph graph, Run run, String made) {
        Node output = graph.output();
        String color = run.output(output, "color");
        run.line(output.id(), "out_FragColor = vec4(" + color + ", 1.0);");
        Sheet out = new Sheet();
        out.add(0, made);
        out.add(0, "#include \"ember/post.glsl\"");
        run.includes.forEach(each -> out.add(0, "#include \"" + each + "\""));
        out.add(0, "varying vec2 v_uv;");
        run.functions(out);
        out.add(0, "");
        out.add(0, "void main()");
        out.add(0, "{");
        out.add(run.body);
        out.add(0, "}");
        return out.text();
    }

    /** Null when nothing needs one. @param used the built-ins of the fragment stage */
    /** A model's own picture places also reach the shader when its material has no picture of glTF's. */
    private static void withUv(Sheet out) {
        out.add(0, "#if defined(texCoord0Flag) && !defined(textureFlag)");
        out.add(0, "#define textureFlag");
        out.add(0, "#endif");
    }

    private Text vertex(ShaderGraph graph, Run run, Set<String> used, String made) {
        Node output = graph.output();
        boolean moves = graph.into(output.id(), "offset") != null || output.values().containsKey("offset")
                && output.values().get("offset").stream().anyMatch(v -> v != 0f);
        boolean local = used.contains("local") || used.contains("place");
        boolean localNormal = used.contains("localNormal");
        if (moves) {
            run.line(output.id(), "return " + run.output(output, "offset") + ";");
        }
        boolean uv = used.contains("uv") || run.used.contains("uv");
        if (!moves && !local && !localNormal && !uv) {
            return null;
        }
        Sheet out = new Sheet();
        out.add(0, made);
        if (uv) {
            withUv(out);
        }
        if (local) {
            out.add(0, "#define EMBER_LOCAL_POSITION");
        }
        if (localNormal) {
            out.add(0, "#define EMBER_LOCAL_NORMAL");
        }
        if (moves) {
            String takes = "vec3 ember_vertexOffset(vec3 position, vec3 normal, vec3 local, vec3 localNormal, vec2 uv, "
                    + "vec4 color)";
            out.add(0, "#define EMBER_VERTEX_OFFSET");
            out.add(0, takes + ";");
            out.add(0, "#include \"ember/standard.vert\"");
            run.includes.forEach(each -> out.add(0, "#include \"" + each + "\""));
            run.functions(out);
            out.add(0, "");
            out.add(0, takes);
            out.add(0, "{");
            out.add(run.body);
            out.add(0, "}");
        } else {
            out.add(0, "#include \"ember/standard.vert\"");
        }
        return out.text();
    }

    private String file(ShaderGraph graph, String name, boolean ownVertex, boolean depth) {
        List<String> features = new ArrayList<>();
        if (graph.post()) {
            features.add("post");
        } else {
            boolean lit = !graph.light().equals("none");
            features.addAll(lit ? List.of("lit", "instanced", "skinned", "shadowed", "fog", "seeThrough")
                    : List.of("instanced", "skinned", "fog", "seeThrough"));
            if (depth) {
                features.add("sceneDepth");
            }
        }
        List<String> params = new ArrayList<>();
        if (!graph.post() && graph.light().equals("toon")) {
            params.addAll(TOON);
        }
        graph.params(types).forEach((param, node) -> {
            Type type = types.get(node.type());
            params.add("\"" + param + "\": { \"type\": \"" + type.param() + "\"" + switch (type.param()) {
                case "texture" -> node.word("texture").isEmpty() ? ""
                        : ", \"default\": " + PrefabFiles.quoted(node.word("texture"));
                case "color" -> ", \"default\": \"#" + hex(value(node, type, "value"), value(node, type, "alpha"))
                        + "\"";
                default -> ", \"default\": " + plain(value(node, type, "value"));
            } + " }");
        });
        StringBuilder out = new StringBuilder("{\n  \"version\": 1,\n  \"vertex\": \"");
        out.append(graph.post() ? "ember/post.vert" : ownVertex ? vertexId(name) : "ember/standard.vert")
                .append("\",\n  \"fragment\": \"").append(fragmentId(name)).append("\",\n  \"features\": [\"")
                .append(String.join("\", \"", features)).append("\"],\n  \"params\": {");
        for (int i = 0; i < params.size(); i++) {
            out.append(i == 0 ? "\n    " : ",\n    ").append(params.get(i));
        }
        out.append(params.isEmpty() ? "}" : "\n  }").append(",\n  \"tiers\": [\"LOW_POLY\", \"SEMIREALISTIC\"]");
        if (!graph.post()) {
            out.append(",\n  \"fallback\": \"ember.unlit\"");
        }
        return out.append("\n}\n").toString();
    }

    static List<Float> value(Node node, Type type, String input) {
        List<Float> own = node.values().get(input);
        In in = type.input(input);
        return own != null ? own : in == null ? List.of(0f) : in.standard();
    }

    private static String plain(List<Float> numbers) {
        if (numbers.size() == 1) {
            return GraphTypes.number(numbers.get(0));
        }
        List<String> each = numbers.stream().map(GraphTypes::number).toList();
        return "[" + String.join(", ", each) + "]";
    }

    static String hex(List<Float> color, List<Float> alpha) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            float v = i == 3 ? alpha.get(0) : color.get(Math.min(i, color.size() - 1));
            out.append(String.format("%02x", Math.round(Math.max(0f, Math.min(1f, v)) * 255f)));
        }
        return out.toString();
    }

    // ---- The small pictures ----

    /** A shader that gives the value of any node, chosen by the uniform {@code u_show}; needs no engine chunk. */
    Pictures pictures(ShaderGraph graph) {
        List<Problem> ignored = new ArrayList<>();
        Run run = new Run(graph, GraphStage.PICTURE, ignored);
        Map<Integer, Integer> shown = new HashMap<>();
        List<String> choices = new ArrayList<>();
        for (Node n : graph.nodes()) {
            Type type = types.find(n.type());
            if (type == null || type.isOutput() || type.out().isEmpty()
                    || type.out().get(0).kind() == Kind.TEXTURE) {
                continue;
            }
            int wrong = ignored.size();
            Out out = type.out().get(0);
            String value = run.value(n, out);
            if (value == null || ignored.size() > wrong) {
                continue;
            }
            Kind kind = out.kind() == Kind.ANY ? run.kinds.get(n.id()) : out.kind();
            choices.add("if (u_show == " + n.id() + ") {\n\t\tshown = " + switch (kind.size) {
                case 1 -> "vec3(" + value + ")";
                case 2 -> "vec3(" + value + ", 0.0)";
                case 4 -> "(" + value + ").rgb";
                default -> value;
            } + ";\n\t}");
            shown.put(n.id(), n.id());
        }
        Sheet out = new Sheet();
        run.includes.forEach(each -> out.add(0, "#include \"" + each + "\""));
        run.functions(out);
        out.add(0, "void main()");
        out.add(0, "{");
        out.add(run.body);
        out.add(0, "\tvec3 shown = vec3(0.0);");
        choices.forEach(each -> out.add(0, "\t" + each));
        out.add(0, "\tout_FragColor = vec4(shown, 1.0);");
        out.add(0, "}");
        return new Pictures(out.text().text(), shown, graph.params(types));
    }

    // ---- A compiler's messages ----

    /** Messages of {@code Materials.previewShader} at the nodes whose lines they are about. */
    static List<Problem> problems(List<String> messages, Generated made, ShaderGraph graph, String name,
            GraphTypes types) {
        List<Problem> out = new ArrayList<>();
        for (String each : messages) {
            Matcher m = PLACE.matcher(each);
            if (m.matches()) {
                Text text = m.group(1).equals(fragmentId(name)) ? made.fragment()
                        : m.group(1).equals(vertexId(name)) ? made.vertex() : null;
                int node = text == null ? 0 : text.nodeAt(Integer.parseInt(m.group(2)));
                out.add(new Problem(node, m.group(3).replaceFirst("^\\d+[:(]\\d+\\)?\\s*:?\\s*", "")));
                continue;
            }
            int node = 0;
            for (Map.Entry<String, Node> param : graph.params(types).entrySet()) {
                if (each.contains("params." + param.getKey() + ":") || each.contains("params." + param.getKey()
                        + " ")) {
                    node = param.getValue().id();
                }
            }
            if (!each.isBlank()) {
                out.add(new Problem(node, each.trim()));
            }
        }
        return List.copyOf(new LinkedHashSet<>(out));
    }

    // ---- Text ----

    private static final class Sheet {
        private final StringBuilder text = new StringBuilder();
        private final List<Integer> nodes = new ArrayList<>();

        void add(int node, String lines) {
            for (String each : lines.split("\n", -1)) {
                text.append(each).append('\n');
                nodes.add(node);
            }
        }

        void add(Sheet other) {
            text.append(other.text);
            nodes.addAll(other.nodes);
        }

        Text text() {
            return new Text(text.toString(), nodes.stream().mapToInt(Integer::intValue).toArray());
        }
    }

    /** The nodes of one stage, each written when something asks for its value. */
    private final class Run {
        private final ShaderGraph graph;
        private final GraphStage stage;
        private final List<Problem> problems;
        private final Map<Integer, Kind> kinds;
        private final Sheet body = new Sheet();
        private final Set<String> used = new TreeSet<>();
        private final Set<String> includes = new TreeSet<>();
        /** Each function's text and its node; by text, as the same is written once. */
        private final Map<String, Integer> functions = new LinkedHashMap<>();
        /** The name of what a statement gives, by its right side: equal parts are worked out once. */
        private final Map<String, String> written = new HashMap<>();
        private final Map<String, String> values = new HashMap<>();
        private final Map<Integer, String> begun = new HashMap<>();
        private final Set<Integer> way = new HashSet<>();
        private int names;
        private int cost;
        private int reads;

        Run(ShaderGraph graph, GraphStage stage, List<Problem> problems) {
            this.graph = graph;
            this.stage = stage;
            this.problems = problems;
            this.kinds = graph.kinds(types);
        }

        void line(int node, String text) {
            body.add(node, text.startsWith("#") ? text : "\t" + text);
        }

        void functions(Sheet out) {
            functions.forEach((text, node) -> {
                out.add(0, "");
                out.add(node, text);
            });
        }

        private String builtIns(String glsl, int node) {
            String missing = stage.missing(glsl);
            if (missing != null) {
                problems.add(new Problem(node, "it cannot be used " + (stage == GraphStage.POST ? "in a post effect"
                        : stage == GraphStage.VERTEX ? "for the vertex offset" : "on a surface")));
                return null;
            }
            return stage.with(glsl, name -> {
                used.add(name);
                stage.helpers(name).forEach(each -> functions.putIfAbsent(each, 0));
            });
        }

        /** What goes into an input of the result; null when that is what the model has. */
        String output(Node node, String name) {
            In in = types.get(node.type()).input(name);
            List<Float> own = node.values().get(name);
            boolean nothing = own == null || own.equals(in.standard());
            if (graph.into(node.id(), name) == null && nothing && (in.isModels()
                    || in.standard().stream().allMatch(v -> v == 0f) && in.builtIn() == null)) {
                return null;
            }
            return input(node, in, in.kind());
        }

        /** The GLSL of an input, as wide as {@code wanted}. Never null; after a mistake it is some value. */
        private String input(Node node, In in, Kind wanted) {
            Link link = graph.into(node.id(), in.name());
            Node from = link == null ? null : graph.node(link.from());
            Type type = from == null ? null : types.find(from.type());
            Out out = type == null ? null : type.output(link.output());
            if (out != null) {
                String value = value(from, out);
                Kind gives = out.kind() == Kind.ANY ? kinds.get(from.id()) : out.kind();
                if (value != null && ShaderGraph.fits(gives, wanted)) {
                    return gives.size == 1 && wanted.size > 1 ? wanted.glsl + "(" + value + ")" : value;
                }
            }
            if (wanted == Kind.TEXTURE) {
                problems.add(new Problem(node.id(), in.name() + " needs a Picture setting"));
                return null;
            }
            List<Float> own = node.values().get(in.name());
            if (own == null && in.builtIn() != null && !in.isModels()) {
                String text = builtIns(in.builtIn(), node.id());
                return text == null ? wanted.text(List.of(0f)) : text;
            }
            return wanted.text(own != null ? own : in.standard().isEmpty() ? List.of(0f) : in.standard());
        }

        /** The name or the text of an output; null after a mistake. */
        String value(Node node, Out out) {
            String key = node.id() + "." + out.name();
            if (values.containsKey(key)) {
                return values.get(key);
            }
            if (!way.add(node.id())) {
                problems.add(new Problem(node.id(), "it goes round in a circle"));
                return null;
            }
            String made = write(node, types.get(node.type()), out);
            way.remove(node.id());
            values.put(key, made);
            return made;
        }

        private String write(Node node, Type type, Out out) {
            if (type.fragmentOnly() && stage == GraphStage.VERTEX) {
                problems.add(new Problem(node.id(), "it cannot be used for the vertex offset"));
                return null;
            }
            Kind any = kinds.get(node.id());
            Map<String, String> in = new HashMap<>();
            in.put("T", any.glsl);
            in.put("name", node.word("name").isEmpty() ? "none" : node.word("name"));
            StringBuilder arguments = new StringBuilder();
            StringBuilder takes = new StringBuilder();
            String needed = out.glsl() + " " + type.code() + " " + type.choices().values() + " " + type.functions();
            for (In each : ShaderGraph.inputs(type, node)) {
                if (!type.isCode() && !needed.contains("$" + each.name())) {
                    continue;
                }
                Kind kind = each.kind() == Kind.ANY ? any : each.kind();
                String text = input(node, each, kind);
                if (text == null) {
                    return null;
                }
                in.put(each.name(), text);
                arguments.append(arguments.isEmpty() ? "" : ", ").append(text);
                takes.append(takes.isEmpty() ? "" : ", ").append(kind.glsl).append(' ').append(each.name());
            }
            if (type.include() != null) {
                includes.add(type.include());
            }
            if (type.isCode()) {
                includes.add("ember/noise.glsl");
                String body = "(" + takes + ")\n{\n" + node.word("code").strip() + "\n}";
                String name = "graph_code" + node.id();
                functions.putIfAbsent(any.glsl + " " + name + body, node.id());
                in.put("code", name + "(" + arguments + ")");
            } else if (type.functions() != null) {
                String text = builtIns(type.functions(), node.id());
                if (text == null) {
                    return null;
                }
                int at = text.startsWith("vec4 graph_sample") ? text.indexOf("\n}") + 2 : 0;
                if (at > 0) {
                    functions.putIfAbsent(text.substring(0, at), 0);
                }
                if (at < text.length()) {
                    functions.putIfAbsent(fill(text.substring(at).strip(), in), 0);
                }
            }
            String code = type.choices().isEmpty() ? type.code()
                    : type.choices().getOrDefault(node.word("choice"), type.choices().values().iterator().next());
            if (code != null && !begun.containsKey(node.id())) {
                String text = builtIns(code, node.id());
                if (text == null) {
                    return null;
                }
                text = fill(text, in);
                String same = written.get(text);
                if (same == null) {
                    same = "v" + ++names;
                    line(node.id(), text.replace("$v", same));
                    written.put(text, same);
                    cost += type.cost();
                    reads += type.reads();
                }
                begun.put(node.id(), same);
            }
            in.put("v", begun.getOrDefault(node.id(), "v0"));
            String text = builtIns(out.glsl(), node.id());
            if (text == null) {
                return null;
            }
            text = fill(text, in);
            if (type.param() != null && type.param().equals("texture") || text.matches("[\\w.]+")
                    || type.inline() && !text.contains("sin(") && !text.contains("normalize(")
                    && !text.contains("thickness") && !text.contains("Behind") && !text.contains("ball")) {
                return text;
            }
            String kind = (out.kind() == Kind.ANY ? any : out.kind()).glsl;
            String same = written.get(kind + " " + text);
            if (same == null) {
                same = "v" + ++names;
                line(node.id(), kind + " " + same + " = " + text + ";");
                written.put(kind + " " + text, same);
                cost += code == null ? type.cost() : 1;
            }
            return same;
        }

        private String fill(String glsl, Map<String, String> in) {
            Matcher m = NAME.matcher(glsl);
            StringBuilder out = new StringBuilder();
            while (m.find()) {
                String text = in.get(m.group(1));
                m.appendReplacement(out, Matcher.quoteReplacement(text == null ? m.group() : text));
            }
            return m.appendTail(out).toString();
        }
    }
}
