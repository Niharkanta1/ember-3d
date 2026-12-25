package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** An open {@code .material.json} (F3-107): its shader, the values it sets, and how it is drawn. */
final class MaterialDocument extends Document<JsonValue> {

    static final List<String> BLENDS = List.of("opaque", "alpha", "additive", "multiply");
    static final List<String> CULLS = List.of("back", "front", "none");

    private JsonValue json;

    MaterialDocument(String id, JsonValue json) {
        super(id);
        this.json = read(Objects.requireNonNull(json, "json"));
    }

    static JsonValue empty() {
        return new JsonReader().parse("{ \"version\": 1, \"shader\": \"ember.pbr\" }");
    }

    static boolean isMaterial(JsonValue json) {
        return json.isObject() && json.get("shader") != null && json.get("shader").isString();
    }

    @Override
    JsonValue content() {
        return json;
    }

    @Override
    void put(JsonValue json) {
        this.json = json;
    }

    @Override
    JsonValue read(JsonValue json) {
        if (!isMaterial(json)) {
            throw new IllegalArgumentException("it is not a material");
        }
        return json;
    }

    @Override
    Supplier<String> text() {
        JsonValue now = json;
        return () -> text(now);
    }

    @Override
    String type() {
        return "material";
    }

    String shader() {
        return json.getString("shader");
    }

    /** What the file sets a parameter to, or null for the shader's own value. */
    JsonValue param(String name) {
        JsonValue params = MapDocument.value(json, "params");
        return params == null ? null : MapDocument.value(params, name);
    }

    // ---- Changes to some content; each returns a new one ----

    /** Sets a key of the file itself; the value that it has without the key removes it, as null does. */
    static JsonValue with(JsonValue root, String key, JsonValue value) {
        return PrefabPanel.with(root, key, value == null || PrefabDocument.same(value, standard(key)) ? null : value);
    }

    static JsonValue withParam(JsonValue root, String name, JsonValue value) {
        JsonValue params = MapDocument.value(root, "params");
        JsonValue out = PrefabPanel.with(params == null ? new JsonValue(JsonValue.ValueType.object) : params, name,
                value);
        return PrefabPanel.with(root, "params", out.child == null ? null : out);
    }

    /** Another shader, with those values that the new one has a parameter for. */
    static JsonValue withShader(JsonValue root, String shader, Predicate<String> has) {
        JsonValue out = PrefabPanel.with(root, "shader", new JsonValue(shader));
        JsonValue params = MapDocument.value(root, "params");
        for (JsonValue v = params == null ? null : params.child; v != null; v = v.next) {
            if (!has.test(v.name)) {
                out = withParam(out, v.name, null);
            }
        }
        return out;
    }

    /** What a key means when the file does not have it. */
    static JsonValue standard(String key) {
        return switch (key) {
            case "blend" -> new JsonValue("opaque");
            case "cull" -> new JsonValue("back");
            case "depthTest", "depthWrite", "occlusion" -> new JsonValue(true);
            case "queue" -> new JsonValue(0L);
            default -> null;
        };
    }

    // ---- The file ----

    static String text(JsonValue json) {
        StringBuilder out = new StringBuilder("{");
        boolean first = true;
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!v.name.equals("params")) {
                out.append(first ? " " : ", ").append('"').append(v.name).append("\": ").append(PrefabFiles.inline(v));
                first = false;
            }
        }
        JsonValue params = MapDocument.value(json, "params");
        if (params != null) {
            out.append(first ? "" : ",").append("\n  \"params\": ").append(PrefabFiles.wrapped(params, 2, 12));
        }
        return out.append(" }\n").toString();
    }

    @Override
    Edit edit(JsonValue before, JsonValue after, String label) {
        return new Change(this, PrefabDocument.copy(before), PrefabDocument.copy(after), label);
    }

    private record Change(MaterialDocument document, JsonValue before, JsonValue after, String label)
            implements Edit {

        @Override
        public void apply() {
            document.show(after);
        }

        @Override
        public void revert() {
            document.show(before);
        }

        @Override
        public long bytes() {
            return 200 + PrefabFiles.bytes(before) + PrefabFiles.bytes(after);
        }

        @Override
        public boolean changesNothing() {
            return PrefabDocument.same(before, after);
        }
    }
}
