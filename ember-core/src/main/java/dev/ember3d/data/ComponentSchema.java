package dev.ember3d.data;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Generates the component schema (F3-003): every registered component and every field data can set, as JSON, with its
 * kind, its value on a new instance and, for enums, the allowed values. The Blender add-on (Phase 3) and the dev tools
 * read it. Run at build time with a game's {@link ComponentSetup} class and an output file:
 * {@code java dev.ember3d.data.ComponentSchema com.example.MyComponents build/generated/ember-components.json}.
 *
 * <pre>{@code { "version": 1, "components": {
 *     "Transform": {
 *       "position": { "kind": "vector3", "default": [0, 0, 0] },
 *       "rotation": { "kind": "rotation", "default": [0, 0, 0] },
 *       "scale": { "kind": "vector3", "default": [1, 1, 1] } } } }}</pre>
 *
 * Kinds: {@code int}, {@code long}, {@code float}, {@code double}, {@code boolean}, {@code string}, {@code enum},
 * {@code color} ({@code "#RRGGBBAA"}), {@code vector2}, {@code vector3}, {@code rotation} (Euler degrees
 * {@code [yaw, pitch, roll]}), {@code rectangle}, {@code floats}, {@code stringMap}, and {@code params} for a component
 * that is a table of shader parameters ({@code MaterialParams}, F3-011), listed as one {@code "*"} entry. Components and fields keep
 * registration and declaration order. {@code EntityRef} fields are left out: only code sets them. A field
 * may have {@code min}, {@code max}, {@code unit} and {@code help} (F3-107, {@code FieldHelp}). Level words
 * (F3-062), when there are any, follow the components: {@code "levelWords": { "body": ["box", "mesh"] }}.
 */
@PublicApi
public final class ComponentSchema {

    /** The schema format version; it changes when the layout of this file changes. */
    public static final int VERSION = 1;

    private ComponentSchema() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) {
            throw new IllegalArgumentException("Usage: ComponentSchema <ComponentSetup class> <output file>");
        }
        ComponentRegistry registry = new ComponentRegistry();
        KeepRules.setup(args[0]).register(registry);
        KeepRules.write(new File(args[1]), json(registry));
    }

    /** The schema of a registry, as pretty-printed JSON ending with a newline. */
    public static String json(ComponentRegistry registry) {
        StringBuilder b = new StringBuilder();
        b.append("{\n  \"version\": ").append(VERSION).append(",\n  \"components\": {");
        boolean firstComponent = true;
        for (String name : registry.names()) {
            ComponentRegistry.Type type = registry.type(name);
            Object instance = type.create();
            b.append(firstComponent ? "\n" : ",\n").append("    ");
            string(b, name);
            b.append(": {");
            firstComponent = false;
            if (type.params) {
                b.append("\n      \"*\": { \"kind\": \"params\", \"default\": {} }\n    }");
                continue;   // any key is a shader parameter (F3-011)
            }
            boolean firstField = true;
            for (FieldSetter field : type.fields.values()) {
                if (field.kind == FieldSetter.Kind.ENTITY_REF) {
                    continue;
                }
                b.append(firstField ? "\n" : ",\n").append("      ");
                string(b, field.name);
                b.append(": { \"kind\": ");
                string(b, kind(field.kind));
                if (field.kind == FieldSetter.Kind.ENUM) {
                    b.append(", \"values\": [");
                    Object[] constants = field.type.getEnumConstants();
                    for (int i = 0; i < constants.length; i++) {
                        b.append(i == 0 ? "" : ", ");
                        string(b, ((Enum<?>) constants[i]).name());
                    }
                    b.append(']');
                }
                b.append(", \"default\": ");
                value(b, field.kind, field.get(instance));
                help(b, field.help);
                b.append(" }");
                firstField = false;
            }
            b.append(firstField ? "}" : "\n    }");
        }
        b.append(firstComponent ? "}" : "\n  }");
        if (!registry.levelWords().isEmpty()) {
            b.append(",\n  \"levelWords\": {");
            boolean firstWord = true;
            for (String key : registry.levelWords()) {
                b.append(firstWord ? "\n" : ",\n").append("    ");
                firstWord = false;
                string(b, key);
                b.append(": [");
                List<String> values = registry.levelWord(key).values();
                for (int i = 0; i < values.size(); i++) {
                    b.append(i == 0 ? "" : ", ");
                    string(b, values.get(i));
                }
                b.append(']');
            }
            b.append("\n  }");
        }
        b.append("\n}\n");
        return b.toString();
    }

    /** Only what is given. */
    private static void help(StringBuilder b, FieldHelp help) {
        if (help == null) {
            return;
        }
        if (help.min() != -Float.MAX_VALUE) {
            b.append(", \"min\": ");
            number(b, help.min());
        }
        if (help.max() != Float.MAX_VALUE) {
            b.append(", \"max\": ");
            number(b, help.max());
        }
        if (!help.unit().isEmpty()) {
            b.append(", \"unit\": ");
            string(b, help.unit());
        }
        if (!help.value().isEmpty()) {
            b.append(", \"help\": ");
            string(b, help.value());
        }
    }

    private static String kind(FieldSetter.Kind kind) {
        return switch (kind) {
            case INT -> "int";
            case LONG -> "long";
            case FLOAT -> "float";
            case DOUBLE -> "double";
            case BOOLEAN -> "boolean";
            case STRING -> "string";
            case ENUM -> "enum";
            case COLOR -> "color";
            case VECTOR2 -> "vector2";
            case VECTOR3 -> "vector3";
            case QUATERNION -> "rotation";
            case RECTANGLE -> "rectangle";
            case FLOATS -> "floats";
            case STRINGS -> "strings";
            case STRING_MAP -> "stringMap";
            case ENTITY_REF -> throw new IllegalArgumentException("EntityRef fields are not in the schema");
        };
    }

    @SuppressWarnings("unchecked")
    private static void value(StringBuilder b, FieldSetter.Kind kind, Object value) {
        if (value == null) {
            b.append("null");
            return;
        }
        switch (kind) {
            case INT, LONG -> b.append(((Number) value).longValue());
            case FLOAT -> number(b, (Float) value);
            case DOUBLE -> number(b, (Double) value);
            case BOOLEAN -> b.append(value);
            case STRING -> string(b, (String) value);
            case ENUM -> string(b, ((Enum<?>) value).name());
            case COLOR -> string(b, "#" + value);   // Color.toString() is rrggbbaa
            case VECTOR2 -> {
                Vector2 v = (Vector2) value;
                numbers(b, v.x, v.y);
            }
            case VECTOR3 -> {
                Vector3 v = (Vector3) value;
                numbers(b, v.x, v.y, v.z);
            }
            case QUATERNION -> {
                Quaternion q = (Quaternion) value;
                numbers(b, degrees(q.getYaw()), degrees(q.getPitch()), degrees(q.getRoll()));
            }
            case RECTANGLE -> {
                Rectangle r = (Rectangle) value;
                b.append("{ \"x\": ");
                number(b, r.x);
                b.append(", \"y\": ");
                number(b, r.y);
                b.append(", \"width\": ");
                number(b, r.width);
                b.append(", \"height\": ");
                number(b, r.height);
                b.append(" }");
            }
            case FLOATS -> numbers(b, (float[]) value);
            case STRINGS -> {
                b.append('[');
                String[] items = (String[]) value;
                for (int i = 0; i < items.length; i++) {
                    b.append(i == 0 ? "" : ", ");
                    string(b, items[i]);
                }
                b.append(']');
            }
            case STRING_MAP -> {
                ObjectMap<String, String> map = (ObjectMap<String, String>) value;
                List<String> keys = new ArrayList<>();
                for (ObjectMap.Entry<String, String> e : map.entries()) {
                    keys.add(e.key);
                }
                Collections.sort(keys);   // ObjectMap has no stable order
                b.append('{');
                for (int i = 0; i < keys.size(); i++) {
                    b.append(i == 0 ? " " : ", ");
                    string(b, keys.get(i));
                    b.append(": ");
                    string(b, map.get(keys.get(i)));
                }
                b.append(keys.isEmpty() ? "}" : " }");
            }
            case ENTITY_REF -> throw new IllegalArgumentException("EntityRef fields are not in the schema");
        }
    }

    /** Euler angles rounded to 1/10000 of a degree, so float noise does not change the file. */
    private static float degrees(float angle) {
        return Math.round(angle * 10000f) / 10000f;
    }

    private static void numbers(StringBuilder b, float... values) {
        b.append('[');
        for (int i = 0; i < values.length; i++) {
            b.append(i == 0 ? "" : ", ");
            number(b, values[i]);
        }
        b.append(']');
    }

    private static void number(StringBuilder b, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            b.append("null");   // not representable in JSON
        } else if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            b.append((long) value);   // also turns -0 into 0
        } else {
            b.append(value);
        }
    }

    private static void number(StringBuilder b, float value) {
        if (Float.isNaN(value) || Float.isInfinite(value)) {
            b.append("null");
        } else if (value == Math.rint(value) && Math.abs(value) < 1e15f) {
            b.append((long) value);
        } else {
            b.append(value);   // Float.toString: the shortest text that reads back as the same float
        }
    }

    private static void string(StringBuilder b, String text) {
        b.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        b.append('"');
    }
}
