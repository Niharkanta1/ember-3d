package dev.ember3d.games.tumble.enemy;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Reads the fields of one JSON object of the game's data and collects every problem with its file and field, so a
 * mistake is reported at start with all the others (F3-092's error handling). Call {@link #check()} at the end.
 */
public final class JsonFields {

    private final String where;
    private final JsonValue json;
    private final List<String> problems;

    /** The top object of a data file; {@code source} names it in problems, such as {@code enemies/lobber.json}. */
    public JsonFields(String source, JsonValue json) {
        this(source, json, new ArrayList<>());
        if (json == null || !json.isObject()) {
            problems.add(source + ": must be a JSON object");
        }
    }

    private JsonFields(String where, JsonValue json, List<String> problems) {
        this.where = where;
        this.json = json;
        this.problems = problems;
    }

    /** Notes every key that is not one of {@code keys}. */
    public JsonFields known(Set<String> keys) {
        if (json != null) {
            for (JsonValue v = json.child; v != null; v = v.next) {
                if (!keys.contains(v.name)) {
                    problems.add(where + ": unknown key \"" + v.name + "\" (known: " + keys + ")");
                }
            }
        }
        return this;
    }

    /** A number from {@code least} to {@code most}; missing or wrong is a problem, and gives {@code least}. */
    public float number(String name, float least, float most) {
        JsonValue v = json == null ? null : json.get(name);
        if (v == null || !v.isNumber()) {
            problems.add(where + ": \"" + name + "\" must be a number");
            return least;
        }
        float f = v.asFloat();
        if (!(f >= least && f <= most)) {
            problems.add(where + ": \"" + name + "\" must be " + least + " to " + most + " (was " + f + ")");
            return least;
        }
        return f;
    }

    /** A whole number from {@code least} to {@code most}. */
    public int integer(String name, int least, int most) {
        JsonValue v = json == null ? null : json.get(name);
        if (v == null || !v.isLong()) {
            problems.add(where + ": \"" + name + "\" must be a whole number");
            return least;
        }
        long n = v.asLong();
        if (n < least || n > most) {
            problems.add(where + ": \"" + name + "\" must be " + least + " to " + most + " (was " + n + ")");
            return least;
        }
        return (int) n;
    }

    /** A string that is not empty. */
    public String text(String name) {
        JsonValue v = json == null ? null : json.get(name);
        if (v == null || !v.isString() || v.asString().isEmpty()) {
            problems.add(where + ": \"" + name + "\" must be a string");
            return "";
        }
        return v.asString();
    }

    /** {@code count} numbers in a list. */
    public float[] numbers(String name, int count) {
        JsonValue v = json == null ? null : json.get(name);
        float[] out = new float[count];
        if (v == null || !v.isArray() || v.size != count) {
            problems.add(where + ": \"" + name + "\" must be a list of " + count + " numbers");
            return out;
        }
        int i = 0;
        for (JsonValue n = v.child; n != null; n = n.next) {
            if (!n.isNumber()) {
                problems.add(where + ": \"" + name + "\" must be a list of " + count + " numbers");
                return out;
            }
            out[i++] = n.asFloat();
        }
        return out;
    }

    /** Whether the object has {@code name}. */
    public boolean has(String name) {
        return json != null && json.has(name);
    }

    /** The fields of an inner object; a missing one is a problem and reads as empty. */
    public JsonFields object(String name) {
        JsonValue v = json == null ? null : json.get(name);
        if (v == null || !v.isObject()) {
            problems.add(where + ": \"" + name + "\" must be an object");
            v = null;
        }
        return new JsonFields(where + " " + name, v, problems);
    }

    /** The raw value, for lists and maps the caller walks; null when missing. */
    public JsonValue raw(String name) {
        return json == null ? null : json.get(name);
    }

    /** Adds a problem of the caller's. */
    public void problem(String text) {
        problems.add(where + ": " + text);
    }

    /**
     * Throws if anything was wrong.
     *
     * @throws IllegalArgumentException with every problem, one a line
     */
    public void check() {
        if (!problems.isEmpty()) {
            throw new IllegalArgumentException("The game's data is invalid:\n  " + String.join("\n  ", problems));
        }
    }
}
