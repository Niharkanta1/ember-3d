package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The open prefab as JSON (F3-056): the one truth that the panel shows, the preview is spawned from and Save writes.
 * JSON values given out are never changed; every change makes a new tree. Knows nothing of ImGui, GL or files.
 */
final class PrefabDocument extends Document<JsonValue> {

    private Schema schema;   // knows the game's classes; null while no game runs
    private JsonValue json;

    /** @param schema the game's components; null when {@link #meet} gives them later, before any change */
    PrefabDocument(String id, JsonValue json, Schema schema) {
        super(id);
        this.json = Objects.requireNonNull(json, "json");
        this.schema = schema;
    }

    /** An empty prefab's data. */
    static JsonValue empty(int version) {
        return new JsonReader().parse("{\"version\": " + version + ", \"components\": {}}");
    }

    /** Goes on with the components of the game that runs now. */
    void meet(Schema schema) {
        this.schema = Objects.requireNonNull(schema, "schema");
    }

    @Override
    void forgetGame() {
        schema = null;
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
        JsonValue components = json.isObject() ? json.get("components") : null;
        if (components == null || !components.isObject() || json.get("version") == null) {
            throw new IllegalArgumentException("it is not a prefab");
        }
        return json;
    }

    @Override
    Supplier<String> text() {
        JsonValue now = json;
        return () -> PrefabFiles.text(now);
    }

    @Override
    String type() {
        return "prefab";
    }

    /** The data as it is now; not to be changed. */
    JsonValue json() {
        return json;
    }

    JsonValue components() {
        return json.get("components");
    }

    /** The field's value in the file, or null when the file does not set it. */
    JsonValue value(String component, String field) {
        JsonValue c = components().get(component);
        return c == null || !c.isObject() ? null : find(c, field);
    }

    /** The field's value in the file, else its default; null for a component or field there is none of. */
    JsonValue shown(String component, String field) {
        return shown(json, component, field);
    }

    /** The same in other data of the same kind. */
    JsonValue shown(JsonValue root, String component, String field) {
        JsonValue c = find(root.get("components"), component);
        JsonValue v = c == null || !c.isObject() ? null : find(c, field);
        if (v != null || c == null) {
            return v;
        }
        Schema.Component type = schema.component(component);
        Schema.Field f = type == null ? null : type.field(field);
        return f == null ? null : f.standard();
    }

    boolean has(String component) {
        return find(components(), component) != null;
    }

    // ---- Changes to some data; each returns a new tree ----

    /** Sets a field, adding its component if needed. The default value, or null, removes the key. */
    JsonValue withValue(JsonValue root, String component, String field, JsonValue value) {
        return changed(root, components -> {
            JsonValue c = components.get(component);
            if (c == null) {
                c = new JsonValue(JsonValue.ValueType.object);
                components.addChild(component, c);
            }
            JsonValue old = find(c, field);
            if (value == null || isDefault(component, field, value)) {
                if (old != null) {
                    old.remove();
                }
                return components;
            }
            JsonValue copy = copy(value);
            if (old != null) {
                copy.name = field;
                old.replace(copy);
            } else {
                c.addChild(field, copy);
            }
            return components;
        });
    }

    /** Sets several fields of one component; null values remove the key. */
    JsonValue withValues(JsonValue root, String component, Map<String, JsonValue> values) {
        JsonValue out = root;
        for (Map.Entry<String, JsonValue> v : values.entrySet()) {
            out = withValue(out, component, v.getKey(), v.getValue());
        }
        return out;
    }

    JsonValue withComponent(JsonValue root, String component) {
        return changed(root, components -> {
            if (components.get(component) == null) {
                components.addChild(component, new JsonValue(JsonValue.ValueType.object));
            }
            return components;
        });
    }

    JsonValue withoutComponent(JsonValue root, String component) {
        return changed(root, components -> {
            JsonValue old = components.get(component);
            if (old != null) {
                old.remove();
            }
            return components;
        });
    }

    private static JsonValue changed(JsonValue root, UnaryOperator<JsonValue> change) {
        JsonValue copy = copy(root);
        change.apply(copy.get("components"));
        return copy;
    }

    /** By exact name: {@code JsonValue.get} ignores upper and lower case, which parameter names must not. */
    private static JsonValue find(JsonValue object, String name) {
        for (JsonValue v = object.child; v != null; v = v.next) {
            if (v.name.equals(name)) {
                return v;
            }
        }
        return null;
    }

    private boolean isDefault(String component, String field, JsonValue value) {
        Schema.Component c = schema.component(component);
        Schema.Field f = c == null ? null : c.field(field);
        return f != null && same(value, f.standard());
    }

    // ---- The same as edits ----

    Edit set(String component, String field, JsonValue value) {
        return edit(withValue(json, component, field, value), "Change " + component + "." + field);
    }

    Edit reset(String component, String field) {
        return edit(withValue(json, component, field, null), "Reset " + component + "." + field);
    }

    Edit add(String component) {
        return edit(withComponent(json, component), "Add " + component);
    }

    Edit remove(String component) {
        return edit(withoutComponent(json, component), "Remove " + component);
    }

    Edit edit(JsonValue after, String label) {
        return edit(json, after, label);
    }

    @Override
    Edit edit(JsonValue before, JsonValue after, String label) {
        ListChange<Part> parts = ListChange.between(parts(before), parts(after), Part::name,
                (a, b) -> PrefabFiles.inline(a.json).equals(PrefabFiles.inline(b.json)));
        // Copies, since a value of a tree holds the whole tree.
        return new Change(this, before.getInt("version"), after.getInt("version"),
                parts.map(p -> new Part(p.name, copy(p.json))), label);
    }

    /** The name of the last part, and its key in the file; no component is called that. */
    private static final String CHILDREN = "children";

    /** A component and its values, or all children (F3-105). */
    private record Part(String name, JsonValue json) {
    }

    private static List<Part> parts(JsonValue root) {
        List<Part> out = new ArrayList<>();
        for (JsonValue c = root.get("components").child; c != null; c = c.next) {
            out.add(new Part(c.name, c));
        }
        JsonValue children = MapDocument.value(root, "children");
        if (children != null) {
            out.add(new Part(CHILDREN, children));
        }
        return out;
    }

    private record Change(PrefabDocument document, int before, int after, ListChange<Part> parts, String label)
            implements Edit {

        @Override
        public void apply() {
            show(after, parts.apply(PrefabDocument.parts(document.json)));
        }

        @Override
        public void revert() {
            show(before, parts.revert(PrefabDocument.parts(document.json)));
        }

        private void show(int version, List<Part> all) {
            JsonValue root = empty(version);
            all.forEach(p -> (p.name.equals(CHILDREN) ? root : root.get("components")).addChild(p.name, copy(p.json)));
            document.show(root);
        }

        @Override
        public long bytes() {
            long out = 200;
            for (ListChange.At<Part> each : parts.before()) {
                out += PrefabFiles.bytes(each.value().json);
            }
            for (ListChange.At<Part> each : parts.after()) {
                out += PrefabFiles.bytes(each.value().json);
            }
            return out;
        }

        @Override
        public boolean changesNothing() {
            return before == after && parts.isEmpty();
        }
    }

    // ---- JSON helpers ----

    static JsonValue copy(JsonValue value) {
        // Wrapped, because a bare value is not always a JSON document the reader takes.
        return new JsonReader().parse("[" + value.toJson(JsonWriter.OutputType.json) + "]").child;
    }

    /** Equal as data: numbers as floats, colours without regard to case, objects and arrays part by part. */
    static boolean same(JsonValue a, JsonValue b) {
        if (a == null || b == null) {
            return a == b;
        }
        if (a.isNumber() && b.isNumber()) {
            return a.isLong() && b.isLong() ? a.asLong() == b.asLong() : a.asFloat() == b.asFloat();
        }
        if (a.isString() && b.isString()) {
            String x = a.asString();
            return x.startsWith("#") ? x.equalsIgnoreCase(b.asString()) : x.equals(b.asString());
        }
        if (a.type() != b.type()) {
            return false;
        }
        if (a.isBoolean()) {
            return a.asBoolean() == b.asBoolean();
        }
        if (a.size != b.size) {
            return false;
        }
        JsonValue y = b.child;
        for (JsonValue x = a.child; x != null; x = x.next, y = y.next) {
            if (a.isObject() ? !same(x, find(b, x.name)) : !same(x, y)) {
                return false;
            }
        }
        return true;
    }
}
