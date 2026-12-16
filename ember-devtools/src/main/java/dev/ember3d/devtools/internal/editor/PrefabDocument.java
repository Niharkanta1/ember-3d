package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;

/**
 * The open prefab as JSON (F3-056): the one truth that the panel shows, the preview is spawned from and Save writes.
 * JSON values given out are never changed; every change makes a new tree. Knows nothing of ImGui, GL or files.
 */
final class PrefabDocument {

    private final String id;
    private final Schema schema;
    private JsonValue json;
    private int revision;

    PrefabDocument(String id, JsonValue json, Schema schema) {
        this.id = Objects.requireNonNull(id, "id");
        this.json = Objects.requireNonNull(json, "json");
        this.schema = Objects.requireNonNull(schema, "schema");
    }

    /** An empty prefab's data. */
    static JsonValue empty(int version) {
        return new JsonReader().parse("{\"version\": " + version + ", \"components\": {}}");
    }

    String id() {
        return id;
    }

    /** The data as it is now; not to be changed. */
    JsonValue json() {
        return json;
    }

    /** Counts changes, so the preview knows when to follow. */
    int revision() {
        return revision;
    }

    /** Shows other data, without recording an edit. */
    void show(JsonValue json) {
        this.json = Objects.requireNonNull(json, "json");
        revision++;
    }

    JsonValue components() {
        return json.get("components");
    }

    /** The field's value in the file, or null when the file does not set it. */
    JsonValue value(String component, String field) {
        JsonValue c = components().get(component);
        return c == null || !c.isObject() ? null : find(c, field);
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

    Edit edit(JsonValue before, JsonValue after, String label) {
        return new Change(this, before, after, label);
    }

    private record Change(PrefabDocument document, JsonValue before, JsonValue after, String label) implements Edit {

        @Override
        public void apply() {
            document.show(after);
        }

        @Override
        public void revert() {
            document.show(before);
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
