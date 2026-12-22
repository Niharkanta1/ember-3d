package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The kinds of nodes that shader graphs are made of (F3-119), read from {@code ember/editor/graph/nodes.json}. A new
 * node is a line in that table:
 *
 * <ul>
 * <li>{@code in}: {@code "<name> <type> <standard>"}; the standard is numbers, a built-in such as {@code @uv}, or
 *     {@code -} for "as the model has it";
 * <li>{@code out}: {@code "<name> <type> = <GLSL>"};
 * <li>in GLSL, {@code $name} is an input, {@code $T} the type that {@code any} stands for, {@code $v} a variable of the
 *     node's own and {@code @name} a built-in, which each stage has its own text for ({@link GraphStage});
 * <li>{@code code}: a line before the outputs, {@code choices}: one such line for each choice, {@code fn}: functions,
 *     {@code include}: an engine chunk, {@code fragment}: not for the vertex offset, {@code cost}: about how many
 *     simple steps a GPU needs for it.
 * </ul>
 */
final class GraphTypes {

    /** What a value is. */
    enum Kind {
        NUMBER("number", "float", 1), TWO("2 numbers", "vec2", 2), THREE("3 numbers", "vec3", 3),
        FOUR("4 numbers", "vec4", 4), COLOR("colour", "vec3", 3), TEXTURE("picture", "sampler2D", 0),
        ANY("any numbers", "", -1);

        final String title;
        final String glsl;
        /** So many numbers. */
        final int size;

        Kind(String title, String glsl, int size) {
            this.title = title;
            this.glsl = glsl;
            this.size = size;
        }

        /** By the word in the table and in files: {@code float, vec2, vec3, vec4, color, texture, any}. */
        static Kind of(String word) {
            return switch (word) {
                case "color" -> COLOR;
                case "texture" -> TEXTURE;
                case "any" -> ANY;
                case "float" -> NUMBER;
                case "vec2" -> TWO;
                case "vec3" -> THREE;
                case "vec4" -> FOUR;
                default -> throw new IllegalArgumentException("no such type: " + word);
            };
        }

        String word() {
            return this == COLOR ? "color" : this == TEXTURE ? "texture" : this == ANY ? "any" : glsl;
        }

        /** The GLSL of numbers; one number stands for all. */
        String text(List<Float> numbers) {
            if (numbers.size() < 2 || size < 2) {
                String one = number(numbers.isEmpty() ? 0f : numbers.get(0));
                return size < 2 ? one : glsl + "(" + one + ")";
            }
            StringBuilder out = new StringBuilder(glsl).append('(');
            for (int i = 0; i < size; i++) {
                out.append(i == 0 ? "" : ", ").append(number(i < numbers.size() ? numbers.get(i) : i == 3 ? 1f : 0f));
            }
            return out.append(')').toString();
        }
    }

    /** As GLSL wants it: always with a point. */
    static String number(float value) {
        String text = Float.toString(value);
        return text.replace("E", "e");
    }

    /** @param standard numbers, or empty; {@code builtIn} then says what it is without a line and a value */
    record In(String name, Kind kind, List<Float> standard, String builtIn) {

        /** Whether the model has a value of its own. */
        boolean isModels() {
            return "-".equals(builtIn);
        }
    }

    record Out(String name, Kind kind, String glsl) {
    }

    record Type(String id, String title, String group, String help, List<In> in, List<Out> out, String code,
            Map<String, String> choices, String functions, String include, boolean inline, boolean fragmentOnly,
            String param, int cost, int reads) {

        In input(String name) {
            for (In each : in) {
                if (each.name().equals(name)) {
                    return each;
                }
            }
            return null;
        }

        Out output(String name) {
            for (Out each : out) {
                if (each.name().equals(name)) {
                    return each;
                }
            }
            return null;
        }

        boolean isOutput() {
            return id.startsWith("output.");
        }

        boolean isCode() {
            return id.equals("code");
        }

        /** A setting that materials have. */
        boolean isParam() {
            return param != null;
        }

        /** Whether graphs of this kind can have it: a built-in without a text for the stage says no. */
        boolean fits(boolean post) {
            if (isOutput()) {
                return id.equals(post ? "output.post" : "output.surface");
            }
            GraphStage stage = post ? GraphStage.POST : GraphStage.SURFACE;
            for (In each : in) {
                if (each.builtIn() != null && stage.missing(each.builtIn()) != null) {
                    return false;
                }
            }
            for (Out each : out) {
                if (stage.missing(each.glsl()) == null) {
                    return code == null || stage.missing(code) == null;
                }
            }
            return false;
        }
    }

    private final Map<String, Type> types = new LinkedHashMap<>();

    private GraphTypes(JsonValue table) {
        for (JsonValue n = table.child; n != null; n = n.next) {
            Type type = type(n);
            types.put(type.id(), type);
        }
    }

    static GraphTypes read() {
        try (InputStream in = GraphTypes.class.getResourceAsStream("/ember/editor/graph/nodes.json")) {
            return new GraphTypes(new JsonReader().parse(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read the table of nodes", e);
        }
    }

    /** Null for a kind that does not exist (any more). */
    Type find(String id) {
        return types.get(id);
    }

    Type get(String id) {
        Type type = types.get(id);
        if (type == null) {
            throw new IllegalArgumentException("there is no node \"" + id + "\"");
        }
        return type;
    }

    /** In the order of the table. */
    List<Type> all() {
        return List.copyOf(types.values());
    }

    private static Type type(JsonValue n) {
        List<In> in = new ArrayList<>();
        for (JsonValue p = n.has("in") ? n.get("in").child : null; p != null; p = p.next) {
            in.add(input(p.asString()));
        }
        List<Out> out = new ArrayList<>();
        for (JsonValue p = n.get("out").child; p != null; p = p.next) {
            String[] sides = p.asString().split(" = ", 2);
            String[] words = sides[0].split(" ");
            out.add(new Out(words[0], Kind.of(words[1]), sides[1]));
        }
        Map<String, String> choices = new LinkedHashMap<>();
        for (JsonValue c = n.has("choices") ? n.get("choices").child : null; c != null; c = c.next) {
            choices.put(c.name, c.asString());
        }
        return new Type(n.getString("id"), n.getString("title"), n.getString("group"), n.getString("help"), in, out,
                n.getString("code", null), choices, n.getString("fn", null), n.getString("include", null),
                n.getBoolean("inline", false), n.getBoolean("fragment", false), n.getString("param", null),
                n.getInt("cost", n.getBoolean("inline", false) ? 0 : 1),
                n.getInt("reads", n.getString("fn", "").equals("@sample") ? 1 : 0));
    }

    /** {@code "<name> <type> <standard>"}; Code nodes write theirs without a standard. */
    static In input(String text) {
        String[] words = text.trim().split("\\s+");
        List<Float> numbers = new ArrayList<>();
        String builtIn = null;
        for (int i = 2; i < words.length; i++) {
            if (words[i].equals("-") || words[i].startsWith("@")) {
                builtIn = words[i];
            } else {
                numbers.add(Float.parseFloat(words[i]));
            }
        }
        return new In(words[0], Kind.of(words[1]), List.copyOf(numbers), builtIn);
    }
}
