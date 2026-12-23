package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.GraphTypes.Kind;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * A shader made of nodes (F3-119), as its {@code .graph.json} has it. Never changed: every change gives another graph.
 *
 * @param post whether it is a post effect; else a surface
 * @param light {@code pbr}, {@code toon} or {@code none}, for surfaces
 */
record ShaderGraph(boolean post, String light, List<Node> nodes, List<Link> links, List<Note> notes) {

    static final int VERSION = 1;
    static final List<String> LIGHTS = List.of("pbr", "toon", "none");

    /**
     * @param values the numbers of inputs that no line goes to, by the input's name
     * @param words names, choices and code, by what they are
     */
    record Node(int id, String type, float x, float y, Map<String, List<Float>> values, Map<String, String> words) {

        Node at(float x, float y) {
            return new Node(id, type, x, y, values, words);
        }

        Node with(String input, List<Float> value) {
            Map<String, List<Float>> next = new TreeMap<>(values);
            if (value == null) {
                next.remove(input);
            } else {
                next.put(input, List.copyOf(value));
            }
            return new Node(id, type, x, y, next, words);
        }

        Node with(String key, String word) {
            Map<String, String> next = new TreeMap<>(words);
            if (word == null) {
                next.remove(key);
            } else {
                next.put(key, word);
            }
            return new Node(id, type, x, y, values, next);
        }

        String word(String key) {
            return words.getOrDefault(key, "");
        }
    }

    record Link(int from, String output, int to, String input) {
    }

    /** A box with a comment. */
    record Note(String text, float x, float y, float width, float height) {
    }

    ShaderGraph {
        nodes = List.copyOf(nodes);
        links = List.copyOf(links);
        notes = List.copyOf(notes);
    }

    static ShaderGraph empty(boolean post) {
        return new ShaderGraph(post, "pbr", List.of(new Node(1, post ? "output.post" : "output.surface", 0f, 0f,
                Map.of(), Map.of())), List.of(), List.of());
    }

    // ---- The file ----

    /** @throws IllegalArgumentException when it is no graph */
    static ShaderGraph of(JsonValue json) {
        if (!json.isObject() || json.get("nodes") == null || !json.get("nodes").isArray()) {
            throw new IllegalArgumentException("it is not a shader graph: it has no list of nodes");
        }
        if (json.getInt("version", 0) != VERSION) {
            throw new IllegalArgumentException("version " + json.getInt("version", 0) + " is not known here; "
                    + VERSION + " is");
        }
        String kind = json.getString("kind", "surface");
        String light = json.getString("light", "pbr");
        if (!kind.equals("surface") && !kind.equals("post") || !LIGHTS.contains(light)) {
            throw new IllegalArgumentException("kind must be surface or post, and light one of "
                    + String.join(", ", LIGHTS));
        }
        List<Node> nodes = new ArrayList<>();
        Set<Integer> ids = new HashSet<>();
        for (JsonValue n = json.get("nodes").child; n != null; n = n.next) {
            Map<String, List<Float>> values = new TreeMap<>();
            for (JsonValue v = n.has("values") ? n.get("values").child : null; v != null; v = v.next) {
                values.put(v.name, numbers(v));
            }
            Map<String, String> words = new TreeMap<>();
            for (JsonValue v = n.has("words") ? n.get("words").child : null; v != null; v = v.next) {
                words.put(v.name, v.asString());
            }
            List<Float> at = numbers(n.get("at"));
            Node node = new Node(n.getInt("id"), n.getString("type"), at.get(0), at.get(1), values, words);
            if (!ids.add(node.id())) {
                throw new IllegalArgumentException("two nodes have the number " + node.id());
            }
            nodes.add(node);
        }
        List<Link> links = new ArrayList<>();
        for (JsonValue l = json.has("links") ? json.get("links").child : null; l != null; l = l.next) {
            links.add(new Link(l.getInt(0), l.getString(1), l.getInt(2), l.getString(3)));
        }
        List<Note> notes = new ArrayList<>();
        for (JsonValue n = json.has("notes") ? json.get("notes").child : null; n != null; n = n.next) {
            List<Float> at = numbers(n.get("at"));
            notes.add(new Note(n.getString("text"), at.get(0), at.get(1), at.get(2), at.get(3)));
        }
        return new ShaderGraph(kind.equals("post"), light, nodes, links, notes);
    }

    private static List<Float> numbers(JsonValue v) {
        if (v == null) {
            return List.of(0f, 0f);
        }
        if (!v.isArray()) {
            return List.of(v.asFloat());
        }
        List<Float> out = new ArrayList<>();
        for (JsonValue each = v.child; each != null; each = each.next) {
            out.add(each.asFloat());
        }
        return List.copyOf(out);
    }

    /** The file: a line for each node and link, so that git shows what changed. */
    String text() {
        StringBuilder out = new StringBuilder("{ \"version\": " + VERSION + ", \"kind\": \""
                + (post ? "post" : "surface") + "\"" + (post ? "" : ", \"light\": \"" + light + "\"")
                + ",\n  \"nodes\": [");
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            out.append(i == 0 ? "" : ",").append("\n    { \"id\": ").append(n.id()).append(", \"type\": \"")
                    .append(n.type()).append("\", \"at\": ").append(text(List.of(n.x(), n.y())));
            if (!n.values().isEmpty()) {
                out.append(", \"values\": { ");
                String comma = "";
                for (Map.Entry<String, List<Float>> v : n.values().entrySet()) {
                    out.append(comma).append(PrefabFiles.quoted(v.getKey())).append(": ")
                            .append(v.getValue().size() == 1
                            ? text(v.getValue().get(0)) : text(v.getValue()));
                    comma = ", ";
                }
                out.append(" }");
            }
            if (!n.words().isEmpty()) {
                out.append(", \"words\": { ");
                String comma = "";
                for (Map.Entry<String, String> v : n.words().entrySet()) {
                    out.append(comma).append(PrefabFiles.quoted(v.getKey())).append(": ")
                            .append(PrefabFiles.quoted(v.getValue()));
                    comma = ", ";
                }
                out.append(" }");
            }
            out.append(" }");
        }
        out.append("\n  ],\n  \"links\": [");
        for (int i = 0; i < links.size(); i++) {
            Link l = links.get(i);
            out.append(i == 0 ? "" : ",").append("\n    [").append(l.from()).append(", \"").append(l.output())
                    .append("\", ").append(l.to()).append(", \"").append(l.input()).append("\"]");
        }
        out.append(links.isEmpty() ? "]" : "\n  ]");
        if (!notes.isEmpty()) {
            out.append(",\n  \"notes\": [");
            for (int i = 0; i < notes.size(); i++) {
                Note n = notes.get(i);
                out.append(i == 0 ? "" : ",").append("\n    { \"text\": ").append(PrefabFiles.quoted(n.text()))
                        .append(", \"at\": ").append(text(List.of(n.x(), n.y(), n.width(), n.height()))).append(" }");
            }
            out.append("\n  ]");
        }
        return out.append(" }\n").toString();
    }

    private static String text(List<Float> numbers) {
        StringBuilder out = new StringBuilder("[");
        for (float each : numbers) {
            out.append(out.length() == 1 ? "" : ", ").append(text(each));
        }
        return out.append("]").toString();
    }

    private static String text(float number) {
        float round = Math.round(number * 10_000f) / 10_000f;
        return round == Math.rint(round) && Math.abs(round) < 1e6f ? Integer.toString((int) round)
                : Float.toString(round);
    }

    // ---- Looking ----

    Node node(int id) {
        for (Node each : nodes) {
            if (each.id() == id) {
                return each;
            }
        }
        return null;
    }

    Node output() {
        for (Node each : nodes) {
            if (each.type().startsWith("output.")) {
                return each;
            }
        }
        throw new IllegalArgumentException("it has no node for the result");
    }

    /** The line that goes into an input, or null. */
    Link into(int node, String input) {
        for (Link each : links) {
            if (each.to() == node && each.input().equals(input)) {
                return each;
            }
        }
        return null;
    }

    /** A node's inputs: those of its kind, or those a Code node was given. */
    static List<GraphTypes.In> inputs(GraphTypes.Type type, Node node) {
        if (!type.isCode()) {
            return type.in();
        }
        List<GraphTypes.In> out = new ArrayList<>();
        for (String each : node.word("inputs").split(",")) {
            if (!each.isBlank()) {
                String[] words = each.trim().split("\\s+");
                out.add(new GraphTypes.In(words[0], words.length < 2 ? Kind.NUMBER : Kind.of(words[1]), List.of(0f),
                        null));
            }
        }
        return out;
    }

    /** What {@code any} is in each node: the widest that comes in. Nodes of unknown kinds are left out. */
    Map<Integer, Kind> kinds(GraphTypes types) {
        Map<Integer, Kind> out = new HashMap<>();
        for (Node each : nodes) {
            kind(types, each, out, new HashSet<>());
        }
        return out;
    }

    private Kind kind(GraphTypes types, Node node, Map<Integer, Kind> known, Set<Integer> way) {
        Kind has = known.get(node.id());
        if (has != null) {
            return has;
        }
        GraphTypes.Type type = types.find(node.type());
        if (type == null || !way.add(node.id())) {
            return Kind.NUMBER;
        }
        Kind widest = Kind.NUMBER;
        if (type.isCode()) {
            widest = node.word("output").isEmpty() ? Kind.NUMBER : Kind.of(node.word("output"));
        } else {
            for (GraphTypes.In in : type.in()) {
                if (in.kind() != Kind.ANY) {
                    continue;
                }
                Link link = into(node.id(), in.name());
                Kind comes = link == null ? alone(node.values().get(in.name()))
                        : outputKind(types, link, known, way);
                if (comes != null && (comes.size > widest.size || comes == Kind.COLOR && widest.size == 3)) {
                    widest = comes;
                }
            }
        }
        way.remove(node.id());
        known.put(node.id(), widest);
        return widest;
    }

    private static Kind alone(List<Float> value) {
        return value == null || value.size() < 2 ? Kind.NUMBER : value.size() == 2 ? Kind.TWO
                : value.size() == 3 ? Kind.THREE : Kind.FOUR;
    }

    /** What an output gives; null when there is no such output. */
    private Kind outputKind(GraphTypes types, Link link, Map<Integer, Kind> known, Set<Integer> way) {
        Node from = node(link.from());
        GraphTypes.Type type = from == null ? null : types.find(from.type());
        GraphTypes.Out out = type == null ? null : type.output(link.output());
        return out == null ? null : out.kind() == Kind.ANY ? kind(types, from, known, way) : out.kind();
    }

    /** What an output gives; null when there is no such output. */
    Kind outputKind(GraphTypes types, int node, String output) {
        return outputKind(types, new Link(node, output, 0, ""), new HashMap<>(), new HashSet<>());
    }

    /** Whether a value can go into an input: the same width, or one number, which stands for all. */
    static boolean fits(Kind gives, Kind takes) {
        if (gives == Kind.TEXTURE || takes == Kind.TEXTURE) {
            return gives == takes;
        }
        return takes == Kind.ANY || gives == Kind.NUMBER || gives.size == takes.size;
    }

    /** Why a line cannot be drawn, for the user; null when it can. */
    String refuses(GraphTypes types, Link line) {
        String wrong = refusesAlone(types, line);
        if (wrong != null || widths(types) != null) {
            return wrong;
        }
        Map.Entry<Integer, String> wide = with(line).widths(types);
        return wide == null ? null : wide.getValue();
    }

    /** As {@link #refuses}, without looking at what else goes into the node. */
    String refusesAlone(GraphTypes types, Link line) {
        Node to = node(line.to());
        Kind gives = outputKind(types, line.from(), line.output());
        GraphTypes.Type type = to == null ? null : types.find(to.type());
        GraphTypes.In in = null;
        for (GraphTypes.In each : type == null ? List.<GraphTypes.In>of() : inputs(type, to)) {
            in = each.name().equals(line.input()) ? each : in;
        }
        if (gives == null || in == null) {
            return "there is no such dot";
        }
        if (comesFrom(line.from(), line.to())) {
            return "it would go round in a circle";
        }
        if (!fits(gives, in.kind())) {
            return in.name() + " takes " + in.kind().title + ", not " + gives.title + hint(gives, in.kind());
        }
        return null;
    }

    private static String hint(Kind gives, Kind takes) {
        return gives == Kind.TEXTURE ? ": put a Sample picture between them"
                : takes == Kind.TEXTURE ? ": it takes a Picture setting"
                : takes == Kind.NUMBER ? ": put a Split between them, or a Length"
                : gives == Kind.TWO ? ": put a Split two and a Join three between them" : "";
    }

    /** The first node that gets values of different widths, and what is wrong with it; null when all fit. */
    Map.Entry<Integer, String> widths(GraphTypes types) {
        Map<Integer, Kind> kinds = kinds(types);
        for (Link each : links) {
            Node to = node(each.to());
            GraphTypes.Type type = to == null ? null : types.find(to.type());
            Kind gives = outputKind(types, each.from(), each.output());
            if (type == null || gives == null) {
                continue;
            }
            for (GraphTypes.In in : inputs(type, to)) {
                Kind takes = in.kind() == Kind.ANY ? kinds.get(to.id()) : in.kind();
                if (in.name().equals(each.input()) && !fits(gives, takes)) {
                    return Map.entry(to.id(), type.title() + " would get " + gives.title + " and " + takes.title);
                }
            }
        }
        return null;
    }

    /** Whether {@code node} needs {@code other}, or is it. */
    private boolean comesFrom(int node, int other) {
        if (node == other) {
            return true;
        }
        Set<Integer> seen = new HashSet<>();
        List<Integer> open = new ArrayList<>(List.of(node));
        while (!open.isEmpty()) {
            int now = open.remove(open.size() - 1);
            for (Link each : links) {
                if (each.to() == now && seen.add(each.from())) {
                    if (each.from() == other) {
                        return true;
                    }
                    open.add(each.from());
                }
            }
        }
        return false;
    }

    // ---- Changing ----

    ShaderGraph lit(String light) {
        return new ShaderGraph(post, light, nodes, links, notes);
    }

    ShaderGraph noted(List<Note> notes) {
        return new ShaderGraph(post, light, nodes, links, notes);
    }

    int freeId() {
        int most = 0;
        for (Node each : nodes) {
            most = Math.max(most, each.id());
        }
        return most + 1;
    }

    ShaderGraph add(Node node) {
        List<Node> next = new ArrayList<>(nodes);
        next.add(node);
        return new ShaderGraph(post, light, next, links, notes);
    }

    /** With another node of the same number in its place. */
    ShaderGraph with(Node node) {
        List<Node> next = new ArrayList<>(nodes);
        next.replaceAll(each -> each.id() == node.id() ? node : each);
        return new ShaderGraph(post, light, next, links, notes);
    }

    /** With a line, in place of the one that went into the same input. */
    ShaderGraph with(Link line) {
        List<Link> next = new ArrayList<>(links);
        next.removeIf(each -> each.to() == line.to() && each.input().equals(line.input()));
        next.add(line);
        return new ShaderGraph(post, light, nodes, next, notes);
    }

    ShaderGraph without(Link line) {
        List<Link> next = new ArrayList<>(links);
        next.remove(line);
        return new ShaderGraph(post, light, nodes, next, notes);
    }

    /** Without nodes and their lines; the result stays. */
    ShaderGraph without(Collection<Integer> ids) {
        Set<Integer> gone = new HashSet<>(ids);
        gone.remove(output().id());
        return new ShaderGraph(post, light, nodes.stream().filter(n -> !gone.contains(n.id())).toList(),
                links.stream().filter(l -> !gone.contains(l.from()) && !gone.contains(l.to())).toList(), notes);
    }

    /** Only some nodes, with the lines between them: what copying takes. */
    ShaderGraph only(Collection<Integer> ids) {
        Set<Integer> kept = new HashSet<>(ids);
        return new ShaderGraph(post, light, nodes.stream().filter(n -> kept.contains(n.id())
                && !n.type().startsWith("output.")).toList(), links.stream().filter(l -> kept.contains(l.from())
                && kept.contains(l.to()) && l.to() != output().id()).toList(), List.of());
    }

    /** With copies of the nodes of another graph, moved by so much; {@code made} gets their numbers. */
    ShaderGraph paste(ShaderGraph copied, float dx, float dy, Collection<Integer> made) {
        Map<Integer, Integer> now = new HashMap<>();
        List<Node> nextNodes = new ArrayList<>(nodes);
        int id = freeId();
        for (Node each : copied.nodes()) {
            now.put(each.id(), id);
            made.add(id);
            nextNodes.add(new Node(id++, each.type(), each.x() + dx, each.y() + dy, each.values(), each.words()));
        }
        List<Link> nextLinks = new ArrayList<>(links);
        for (Link each : copied.links()) {
            nextLinks.add(new Link(now.get(each.from()), each.output(), now.get(each.to()), each.input()));
        }
        return new ShaderGraph(post, light, nextNodes, nextLinks, notes);
    }

    /** Without lines to inputs that a Code node no longer has. */
    ShaderGraph tidy(GraphTypes types) {
        return new ShaderGraph(post, light, nodes, links.stream().filter(l -> {
            Node to = node(l.to());
            GraphTypes.Type type = to == null ? null : types.find(to.type());
            return type == null || inputs(type, to).stream().anyMatch(in -> in.name().equals(l.input()));
        }).toList(), notes);
    }

    /** The settings that materials get, by name; the first node with a name says what it is. */
    Map<String, Node> params(GraphTypes types) {
        Map<String, Node> out = new TreeMap<>();
        for (Node each : nodes) {
            GraphTypes.Type type = types.find(each.type());
            if (type != null && type.isParam()) {
                out.putIfAbsent(each.word("name"), each);
            }
        }
        return out;
    }
}
