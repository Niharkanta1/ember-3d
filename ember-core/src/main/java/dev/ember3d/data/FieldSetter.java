package dev.ember3d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.reflect.Annotation;
import com.badlogic.gdx.utils.reflect.Field;
import com.badlogic.gdx.utils.reflect.ReflectionException;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.ecs.EntityRef;
import java.util.Set;

/**
 * Sets one public component field from data (F3-003, ported from Ember2D's F-010): a {@link JsonValue} from a prefab
 * file, or a Java value from code ({@code Integer}, {@code Float}, {@code Boolean}, {@code String}, enums by name,
 * {@code Color}, {@code Vector2}, {@code Vector3}, {@code Quaternion}, {@code Rectangle}, {@code float[]},
 * {@link EntityRef}). Final {@code Color}, {@code Vector2}, {@code Vector3}, {@code Quaternion} and {@code Rectangle}
 * fields are set in place, and so are final {@code ObjectMap<String, String>} fields (Ember2D F-039), from a JSON
 * object of strings. Rotations are Euler degrees in JSON ({@code [yaw, pitch, roll]} or {@code {yaw, pitch, roll}}, as
 * {@code Transform.setRotation}). Conversion problems throw {@link IllegalArgumentException} with a short reason;
 * callers add file, component and field.
 */
final class FieldSetter {

    enum Kind { INT, LONG, FLOAT, DOUBLE, BOOLEAN, STRING, ENUM, COLOR, VECTOR2, VECTOR3, QUATERNION, RECTANGLE,
        FLOATS, STRINGS, ENTITY_REF, STRING_MAP }

    /** Keys allowed in the object forms of colours, vectors, rotations and rectangles. */
    private static final Set<String> MEMBER_KEYS = Set.of("x", "y", "z", "width", "height", "r",
            "g", "b", "a", "yaw", "pitch", "roll");

    final String name;
    final Class<?> type;
    final Kind kind;
    /** What tools show beside the field (F3-107), or null. */
    final FieldHelp help;
    private final Field field;
    private final boolean inPlace;

    private FieldSetter(Field field, Kind kind) {
        this.field = field;
        this.name = field.getName();
        this.type = field.getType();
        this.kind = kind;
        this.inPlace = field.isFinal();
        Annotation found = field.getDeclaredAnnotation(FieldHelp.class);
        this.help = found == null ? null : found.getAnnotation(FieldHelp.class);
    }

    /** A setter for the field, or null if data cannot set it (unsupported type, or final and not set in place). */
    static FieldSetter of(Field field) {
        if (field.isStatic() || !field.isPublic() || field.isSynthetic()) {
            return null;
        }
        Kind kind = kind(field.getType());
        if (kind == null) {
            return null;
        }
        if (kind == Kind.STRING_MAP && (!stringOrUnknown(field.getElementType(0))
                || !stringOrUnknown(field.getElementType(1)))) {
            return null;   // only maps of strings to strings
        }
        boolean mutableValue = kind == Kind.COLOR || kind == Kind.VECTOR2 || kind == Kind.VECTOR3
                || kind == Kind.QUATERNION || kind == Kind.RECTANGLE || kind == Kind.STRING_MAP;
        if (kind == Kind.STRING_MAP && !field.isFinal()) {
            return null;   // set in place only
        }
        if (field.isFinal() && !mutableValue) {
            return null;
        }
        return new FieldSetter(field, kind);
    }

    /**
     * A map's key or value type is String, or unknown: R8 strips generic signatures in release builds (found in
     * I-1150), so there the values are checked as they are set instead.
     */
    private static boolean stringOrUnknown(Class<?> type) {
        return type == null || type == String.class;
    }

    /** True if data could set a field of this type (used to explain unsupported fields). */
    static boolean supported(Class<?> type) {
        return kind(type) != null;
    }

    private static Kind kind(Class<?> t) {
        if (t == int.class) {
            return Kind.INT;
        } else if (t == long.class) {
            return Kind.LONG;
        } else if (t == float.class) {
            return Kind.FLOAT;
        } else if (t == double.class) {
            return Kind.DOUBLE;
        } else if (t == boolean.class) {
            return Kind.BOOLEAN;
        } else if (t == String.class) {
            return Kind.STRING;
        } else if (t.isEnum()) {
            return Kind.ENUM;
        } else if (t == Color.class) {
            return Kind.COLOR;
        } else if (t == Vector2.class) {
            return Kind.VECTOR2;
        } else if (t == Vector3.class) {
            return Kind.VECTOR3;
        } else if (t == Quaternion.class) {
            return Kind.QUATERNION;
        } else if (t == Rectangle.class) {
            return Kind.RECTANGLE;
        } else if (t == float[].class) {
            return Kind.FLOATS;
        } else if (t == String[].class) {
            return Kind.STRINGS;   // F3-087: a prop's piece prefabs
        } else if (t == EntityRef.class) {
            return Kind.ENTITY_REF;
        } else if (t == ObjectMap.class) {
            return Kind.STRING_MAP;   // maps of strings (Ember2D F-039)
        }
        return null;
    }

    /** The field's current value. */
    Object get(Object component) {
        try {
            return field.get(component);
        } catch (ReflectionException e) {
            throw new IllegalStateException("Cannot read " + name, e);
        }
    }

    /** Sets the field from a JSON or Java value. */
    void set(Object component, Object value) {
        if (value instanceof JsonValue json && json.isNull()) {
            value = null;
        }
        if (value == null) {
            if (type.isPrimitive() || inPlace) {
                throw new IllegalArgumentException("cannot be null (" + typeName() + ")");
            }
            write(component, null);
            return;
        }
        if (type.isPrimitive() && (kind == Kind.FLOAT && value instanceof Float
                || kind == Kind.INT && value instanceof Integer || kind == Kind.LONG && value instanceof Long
                || kind == Kind.DOUBLE && value instanceof Double)) {
            write(component, value);   // as it is: a pool's reset must not make a new number object
            return;
        }
        switch (kind) {
            case INT -> write(component, (int) integral(value, Integer.MIN_VALUE, Integer.MAX_VALUE));
            case LONG -> write(component, integral(value, Long.MIN_VALUE, Long.MAX_VALUE));
            case FLOAT -> write(component, (float) number(value));
            case DOUBLE -> write(component, number(value));
            case BOOLEAN -> write(component, bool(value));
            case STRING -> write(component, string(value));
            case ENUM -> write(component, enumValue(value));
            case COLOR -> color(component, value);
            case VECTOR2 -> vector(component, value);
            case VECTOR3 -> vector3(component, value);
            case QUATERNION -> rotation(component, value);
            case RECTANGLE -> rectangle(component, value);
            case FLOATS -> write(component, floats(value));
            case STRINGS -> write(component, strings(value));
            case ENTITY_REF -> {
                if (!(value instanceof EntityRef ref)) {
                    throw mismatch(value, "an entity reference (set from code)");
                }
                write(component, ref);
            }
            case STRING_MAP -> stringMap(component, value);
        }
    }

    /** {"winter": "trees/bare", "autumn": "trees/red"} (or another map) into the field's map, replacing its entries. */
    @SuppressWarnings("unchecked")
    private void stringMap(Object component, Object value) {
        ObjectMap<String, String> map = (ObjectMap<String, String>) current(component);
        if (value instanceof ObjectMap<?, ?> other) {
            if (other == map) {
                return;
            }
            map.clear();
            for (ObjectMap.Entry<?, ?> e : other.entries()) {
                if (!(e.key instanceof String k) || !(e.value instanceof String v)) {
                    throw mismatch(value, "a map of strings to strings");
                }
                map.put(k, v);
            }
            return;
        }
        if (!(value instanceof JsonValue json) || !json.isObject()) {
            throw mismatch(value, "an object of strings ({\"winter\": \"trees/bare\"})");
        }
        map.clear();
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!v.isString()) {
                throw new IllegalArgumentException("\"" + v.name + "\" must be a string");
            }
            map.put(v.name, v.asString());
        }
    }

    String typeName() {
        return type.isArray() ? type.getComponentType().getSimpleName() + "[]" : type.getSimpleName();
    }

    private void write(Object component, Object value) {
        try {
            field.set(component, value);
        } catch (ReflectionException e) {
            throw new IllegalStateException("Cannot write " + name, e);
        }
    }

    private Object current(Object component) {
        Object existing = get(component);
        if (existing == null) {
            throw new IllegalArgumentException("is null on a new instance; give it an initial value");
        }
        return existing;
    }

    private double number(Object value) {
        if (value instanceof JsonValue j && j.isNumber()) {
            return j.asDouble();
        }
        if (value instanceof Number n) {
            return n.doubleValue();
        }
        throw mismatch(value, "a number");
    }

    private long integral(Object value, long min, long max) {
        if (value instanceof JsonValue j && j.isLong()) {
            long v = j.asLong();
            if (v < min || v > max) {
                throw new IllegalArgumentException("value " + v + " is out of range for " + typeName());
            }
            return v;
        }
        double d = number(value);
        if (d != Math.rint(d) || d < min || d > max) {
            throw new IllegalArgumentException("expected a whole number for " + typeName() + ", got " + d);
        }
        return (long) d;
    }

    private boolean bool(Object value) {
        if (value instanceof JsonValue j && j.isBoolean()) {
            return j.asBoolean();
        }
        if (value instanceof Boolean b) {
            return b;
        }
        throw mismatch(value, "true or false");
    }

    private String string(Object value) {
        if (value instanceof JsonValue j && j.isString()) {
            return j.asString();
        }
        if (value instanceof String s) {
            return s;
        }
        throw mismatch(value, "a string");
    }

    private Object enumValue(Object value) {
        if (type.isInstance(value)) {
            return value;   // a constant from code, or copied by PrefabLibrary.reset
        }
        String text = string(value);
        Object[] constants = type.getEnumConstants();
        StringBuilder names = new StringBuilder();
        for (Object constant : constants) {
            String n = ((Enum<?>) constant).name();
            if (n.equals(text)) {
                return constant;
            }
            names.append(names.length() == 0 ? "" : ", ").append(n);
        }
        throw new IllegalArgumentException("\"" + text + "\" is not a " + typeName() + " (one of " + names + ")");
    }

    private void color(Object component, Object value) {
        Color c;
        if (value instanceof Color color) {
            c = color;
        } else if (value instanceof String || (value instanceof JsonValue j && j.isString())) {
            c = hex(string(value));
        } else if (value instanceof JsonValue j && j.isObject()) {
            c = new Color(member(j, "r", 0f), member(j, "g", 0f), member(j, "b", 0f), member(j, "a", 1f));
        } else {
            throw mismatch(value, "a colour (\"#RRGGBB\", \"#RRGGBBAA\" or {r,g,b,a})");
        }
        if (inPlace) {
            ((Color) current(component)).set(c);
        } else {
            write(component, new Color(c));
        }
    }

    private static Color hex(String text) {
        String h = text.startsWith("#") ? text.substring(1) : text;
        if (!h.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
            throw new IllegalArgumentException("\"" + text + "\" is not a colour (expected \"#RRGGBB\" or \"#RRGGBBAA\")");
        }
        return Color.valueOf(h);
    }

    private void vector(Object component, Object value) {
        float x;
        float y;
        if (value instanceof Vector2 v) {
            x = v.x;
            y = v.y;
        } else if (value instanceof JsonValue j && j.isArray() && j.size == 2) {
            x = number(j.get(0), "x");
            y = number(j.get(1), "y");
        } else if (value instanceof JsonValue j && j.isObject()) {
            x = member(j, "x", 0f);
            y = member(j, "y", 0f);
        } else {
            throw mismatch(value, "a vector ([x, y] or {x, y})");
        }
        if (inPlace) {
            ((Vector2) current(component)).set(x, y);
        } else {
            write(component, new Vector2(x, y));
        }
    }

    private void vector3(Object component, Object value) {
        float x;
        float y;
        float z;
        if (value instanceof Vector3 v) {
            x = v.x;
            y = v.y;
            z = v.z;
        } else if (value instanceof JsonValue j && j.isArray() && j.size == 3) {
            x = number(j.get(0), "x");
            y = number(j.get(1), "y");
            z = number(j.get(2), "z");
        } else if (value instanceof JsonValue j && j.isObject()) {
            x = member(j, "x", 0f);
            y = member(j, "y", 0f);
            z = member(j, "z", 0f);
        } else {
            throw mismatch(value, "a vector ([x, y, z] or {x, y, z})");
        }
        if (inPlace) {
            ((Vector3) current(component)).set(x, y, z);
        } else {
            write(component, new Vector3(x, y, z));
        }
    }

    /** Euler degrees ([yaw, pitch, roll] or {yaw, pitch, roll}) or a Quaternion; stored normalised. */
    private void rotation(Object component, Object value) {
        Quaternion q = new Quaternion();
        if (value instanceof Quaternion given) {
            q.set(given);
            if (q.len2() == 0f) {
                throw new IllegalArgumentException("a rotation must not be the zero quaternion");
            }
            q.nor();
        } else if (value instanceof JsonValue j && j.isArray() && j.size == 3) {
            q.setEulerAngles(number(j.get(0), "yaw"), number(j.get(1), "pitch"), number(j.get(2), "roll"));
        } else if (value instanceof JsonValue j && j.isObject()) {
            q.setEulerAngles(member(j, "yaw", 0f), member(j, "pitch", 0f), member(j, "roll", 0f));
        } else {
            throw mismatch(value, "a rotation ([yaw, pitch, roll] in degrees or {yaw, pitch, roll})");
        }
        if (inPlace) {
            ((Quaternion) current(component)).set(q);
        } else {
            write(component, q);
        }
    }

    private void rectangle(Object component, Object value) {
        Rectangle r;
        if (value instanceof Rectangle rect) {
            r = rect;
        } else if (value instanceof JsonValue j && j.isObject()) {
            r = new Rectangle(member(j, "x", 0f), member(j, "y", 0f), member(j, "width", 0f), member(j, "height", 0f));
        } else {
            throw mismatch(value, "a rectangle ({x, y, width, height})");
        }
        if (inPlace) {
            ((Rectangle) current(component)).set(r);
        } else {
            write(component, new Rectangle(r));
        }
    }

    private float[] floats(Object value) {
        if (value instanceof float[] array) {
            return array.clone();
        }
        if (value instanceof JsonValue j && j.isArray()) {
            float[] out = new float[j.size];
            int i = 0;
            for (JsonValue item = j.child; item != null; item = item.next, i++) {
                out[i] = number(item, "[" + i + "]");
            }
            return out;
        }
        throw mismatch(value, "a list of numbers");
    }

    private String[] strings(Object value) {
        if (value instanceof String[] array) {
            return array.clone();
        }
        if (value instanceof JsonValue j && j.isArray()) {
            String[] out = new String[j.size];
            int i = 0;
            for (JsonValue item = j.child; item != null; item = item.next, i++) {
                if (!item.isString()) {
                    throw new IllegalArgumentException("[" + i + "] must be a string");
                }
                out[i] = item.asString();
            }
            return out;
        }
        throw mismatch(value, "a list of strings");
    }

    private float number(JsonValue item, String what) {
        if (item == null || !item.isNumber()) {
            throw new IllegalArgumentException(what + " must be a number");
        }
        return item.asFloat();
    }

    private float member(JsonValue object, String key, float fallback) {
        for (JsonValue child = object.child; child != null; child = child.next) {
            if (!MEMBER_KEYS.contains(child.name)) {
                throw new IllegalArgumentException("unknown key \"" + child.name + "\"");
            }
        }
        JsonValue v = object.get(key);
        return v == null ? fallback : number(v, key);
    }

    private IllegalArgumentException mismatch(Object value, String expected) {
        return new IllegalArgumentException("expected " + expected + " for " + typeName() + ", got " + describe(value));
    }

    static String describe(Object value) {
        if (value instanceof JsonValue j) {
            return switch (j.type()) {
                case stringValue -> "string \"" + j.asString() + "\"";
                case doubleValue, longValue -> "number " + j.asString();
                case booleanValue -> j.asString();
                case array -> "a list of " + j.size;
                case object -> "an object";
                case nullValue -> "null";
            };
        }
        return value instanceof String s ? "string \"" + s + "\"" : value.getClass().getSimpleName() + " " + value;
    }
}
