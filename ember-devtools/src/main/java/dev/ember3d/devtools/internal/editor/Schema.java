package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSchema;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** What data can set: components, fields, kinds and defaults (F3-056), read from {@link ComponentSchema}. */
final class Schema {

    /**
     * A field.
     *
     * @param kind a kind of {@link ComponentSchema}: {@code float}, {@code enum}, {@code rotation}, ...
     * @param values the names of an enum, otherwise empty
     * @param standard the value on a new component, as JSON
     * @param help what is said about it (F3-107)
     */
    record Field(String name, String kind, String[] values, JsonValue standard, Help help) {
    }

    /** From {@code FieldHelp}: the range limits dragging only. */
    record Help(String text, String unit, float min, float max) {

        static final Help NONE = new Help("", "", -Float.MAX_VALUE, Float.MAX_VALUE);

        private static Help of(JsonValue f) {
            return new Help(f.getString("help", ""), f.getString("unit", ""), f.getFloat("min", NONE.min),
                    f.getFloat("max", NONE.max));
        }

        /** How numbers are written, with their unit. */
        String format() {
            return unit.isEmpty() ? "%.3f" : "%.3f " + unit.replace("%", "%%");
        }
    }

    /**
     * A component; {@code params} means that any key is allowed ({@code MaterialParams}).
     *
     * @param className of its Java class, which may have another name than the component
     */
    record Component(String name, String className, boolean params, List<Field> fields) {

        /** The field, or null. */
        Field field(String name) {
            for (Field field : fields) {
                if (field.name().equals(name)) {
                    return field;
                }
            }
            return null;
        }
    }

    private final Map<String, Component> components = new LinkedHashMap<>();

    Schema(ComponentRegistry registry) {
        JsonValue root = new JsonReader().parse(ComponentSchema.json(registry));
        Map<String, String> classes = new HashMap<>();
        Iterator<Class<?>> types = registry.types().iterator();   // in the order of the names
        registry.names().forEach(name -> classes.put(name, types.next().getName()));
        for (JsonValue c = root.get("components").child; c != null; c = c.next) {
            List<Field> fields = new ArrayList<>();
            boolean params = false;
            for (JsonValue f = c.child; f != null; f = f.next) {
                if (f.name.equals("*")) {
                    params = true;
                    continue;
                }
                JsonValue values = f.get("values");
                fields.add(new Field(f.name, f.getString("kind"), values == null ? new String[0] : values.asStringArray(),
                        f.get("default"), Help.of(f)));
            }
            components.put(c.name, new Component(c.name, classes.get(c.name), params, List.copyOf(fields)));
        }
    }

    private Schema() {
    }

    /** The same, but with a prefab's values as the defaults: what an object of a map has when it sets nothing. */
    Schema over(JsonValue prefab) {
        Schema out = new Schema();
        JsonValue own = MapDocument.value(prefab, "components");
        for (Component c : components.values()) {
            JsonValue values = own == null ? null : MapDocument.value(own, c.name());
            if (values != null && values.isObject()) {
                List<Field> fields = new ArrayList<>();
                for (Field f : c.fields()) {
                    JsonValue v = MapDocument.value(values, f.name());
                    fields.add(v == null ? f : new Field(f.name(), f.kind(), f.values(), v, f.help()));
                }
                out.components.put(c.name(), new Component(c.name(), c.className(), c.params(),
                        List.copyOf(fields)));
            } else {
                out.components.put(c.name(), c);
            }
        }
        return out;
    }

    /** The component, or null when it is not registered. */
    Component component(String name) {
        return components.get(name);
    }

    Set<String> names() {
        return components.keySet();
    }
}
