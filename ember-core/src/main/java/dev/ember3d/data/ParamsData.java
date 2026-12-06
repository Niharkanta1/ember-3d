package dev.ember3d.data;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.render.MaterialParams;

/**
 * The {@code params} kind (F3-011): a component that is a table of shader parameter values, {@link MaterialParams}.
 * In prefab JSON each key is a parameter: a number, {@code true}/{@code false}, a colour {@code "#RRGGBB[AA]"}, a list
 * of 2-4 numbers, or a texture asset ID; {@code null} removes it. Types are checked against the shader when drawn.
 */
final class ParamsData {

    private ParamsData() {
    }

    /** Whether a component class is set this way instead of field by field. */
    static boolean isParams(Class<?> type) {
        return type == MaterialParams.class;
    }

    /** Sets one parameter from a JSON or Java value; throws {@link IllegalArgumentException} with a short reason. */
    static void set(Object component, String name, Object value) {
        MaterialParams p = (MaterialParams) component;
        if (value instanceof JsonValue j) {
            switch (j.type()) {
                case doubleValue, longValue -> p.set(name, j.asFloat());
                case booleanValue -> p.set(name, j.asBoolean() ? 1f : 0f);
                case stringValue -> string(p, name, j.asString());
                case array -> numbers(p, name, j);
                case nullValue -> p.remove(name);
                case object -> throw mismatch(FieldSetter.describe(j));
            }
            return;
        }
        if (value == null) {
            p.remove(name);
        } else if (value instanceof Number n) {
            p.set(name, n.floatValue());
        } else if (value instanceof Boolean b) {
            p.set(name, b ? 1f : 0f);
        } else if (value instanceof Color c) {
            p.set(name, c);
        } else if (value instanceof String s) {
            string(p, name, s);
        } else if (value instanceof float[] f && f.length >= 2 && f.length <= 4) {
            set(p, name, f, f.length);
        } else {
            throw mismatch(FieldSetter.describe(value));
        }
    }

    /** Sets every key of a JSON object. */
    static void setAll(Object component, JsonValue object) {
        for (JsonValue v = object.child; v != null; v = v.next) {
            set(component, v.name, v);
        }
    }

    private static void string(MaterialParams p, String name, String text) {
        if (text.startsWith("#")) {
            String h = text.substring(1);
            if (!h.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
                throw new IllegalArgumentException("\"" + text + "\" is not a colour (expected \"#RRGGBB\" or "
                        + "\"#RRGGBBAA\")");
            }
            p.set(name, Color.valueOf(h));
        } else if (text.isBlank()) {
            throw new IllegalArgumentException("a texture ID must not be blank");
        } else {
            p.setTexture(name, text);
        }
    }

    private static void numbers(MaterialParams p, String name, JsonValue list) {
        if (list.size < 2 || list.size > 4) {
            throw mismatch("a list of " + list.size);
        }
        float[] v = new float[4];
        int i = 0;
        for (JsonValue item = list.child; item != null; item = item.next, i++) {
            if (!item.isNumber()) {
                throw new IllegalArgumentException("[" + i + "] must be a number");
            }
            v[i] = item.asFloat();
        }
        set(p, name, v, list.size);
    }

    private static void set(MaterialParams p, String name, float[] v, int count) {
        switch (count) {
            case 2 -> p.set(name, v[0], v[1]);
            case 3 -> p.set(name, v[0], v[1], v[2]);
            default -> p.set(name, v[0], v[1], v[2], v[3]);
        }
    }

    private static IllegalArgumentException mismatch(String got) {
        return new IllegalArgumentException("expected a number, true/false, a colour \"#RRGGBB\", a list of 2-4 "
                + "numbers or a texture ID, got " + got);
    }
}
