package dev.ember3d.tiles;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/** One object of a tile file: reads its keys, and tells what is wrong and which keys nobody read. */
final class Json {

    String where;
    final List<String> problems;
    private final JsonValue json;
    private final Set<String> asked = new HashSet<>();

    Json(String where, JsonValue json, List<String> problems) {
        this.where = where;
        this.json = json;
        this.problems = problems;
        if (!json.isObject()) {
            problem("must be an object ({ ... })");
        }
    }

    /** The whole file, or null with a problem. */
    static Json file(Assets assets, String id, String what, int version, List<String> problems) {
        if (!"json".equals(assets.type(id)) || !assets.isLoaded(id)) {
            problems.add("'" + id + "' is no loaded " + what + " (type \"json\" in the manifest)");
            return null;
        }
        return file(id, assets.get(id, JsonValue.class), what, version, problems);
    }

    /** The same for JSON that is not in the assets, such as a file with changes that are not saved. */
    static Json file(String id, JsonValue root, String what, int version, List<String> problems) {
        if (!root.isObject()) {
            problems.add("'" + id + "' is no " + what);
            return null;
        }
        Json out = new Json(id, root, problems);
        JsonValue number = out.get("version");
        if (number == null || !number.isLong() || number.asLong() != version) {
            problems.add(id + ": a " + what + " needs \"version\": " + version);
            return null;
        }
        return out;
    }

    void problem(String text) {
        problems.add(where + ": " + text);
    }

    JsonValue get(String key) {
        asked.add(key);
        for (JsonValue v = json.isObject() ? json.child : null; v != null; v = v.next) {
            if (v.name.equals(key)) {   // JsonValue.get ignores case
                return v;
            }
        }
        return null;
    }

    boolean has(String key) {
        return get(key) != null;
    }

    String text(String key, String fallback) {
        JsonValue v = get(key);
        if (v != null && (!v.isString() || v.asString().isBlank())) {
            problem("\"" + key + "\" must be text");
            return fallback;
        }
        return v == null ? fallback : v.asString();
    }

    /** A number above 0. */
    float above(String key, float fallback) {
        JsonValue v = get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isNumber() || !(v.asFloat() > 0f) || Float.isInfinite(v.asFloat())) {
            problem("\"" + key + "\" must be a number above 0");
            return fallback;
        }
        return v.asFloat();
    }

    int whole(String key, int fallback) {
        JsonValue v = get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isLong() || Math.abs(v.asLong()) > TileGrid.FAR) {
            problem("\"" + key + "\" must be a whole number, at most " + TileGrid.FAR);
            return fallback;
        }
        return v.asInt();
    }

    /** Degrees as quarter turns; {@code "any"} is {@link TileSet#ANY} if {@code open}. */
    int turn(String key, boolean open) {
        JsonValue v = get(key);
        if (v == null) {
            return 0;
        }
        if (open && v.isString() && v.asString().equals("any")) {
            return TileSet.ANY;
        }
        if (!v.isNumber() || v.asFloat() % 90f != 0f) {
            problem("\"" + key + "\" must be a multiple of 90" + (open ? ", or \"any\"" : ""));
            return 0;
        }
        return Math.floorMod(Math.round(v.asFloat() / 90f), 4);
    }

    <E extends Enum<E>> E word(String key, Class<E> type, E fallback) {
        String text = text(key, null);
        if (text == null) {
            return fallback;
        }
        StringBuilder all = new StringBuilder();
        for (E each : type.getEnumConstants()) {
            String word = each.name().toLowerCase(Locale.ROOT).replace('_', '-');
            if (word.equals(text)) {
                return each;
            }
            all.append(all.length() == 0 ? "" : ", ").append(word);
        }
        problem("\"" + key + "\" must be one of " + all + " (was \"" + text + "\")");
        return fallback;
    }

    void numbers(String key, int count, Consumer<float[]> use) {
        JsonValue v = get(key);
        if (v == null) {
            return;
        }
        float[] out = new float[count];
        boolean good = v.isArray() && v.size == count;
        for (int i = 0; good && i < count; i++) {
            good = v.get(i).isNumber() && !Float.isInfinite(v.getFloat(i));
            out[i] = good ? v.getFloat(i) : 0f;
        }
        if (good) {
            use.accept(out);
        } else {
            problem("\"" + key + "\" must be a list of " + count + " numbers");
        }
    }

    Iterable<JsonValue> list(String key) {
        JsonValue v = get(key);
        if (v != null && !v.isArray()) {
            problem("\"" + key + "\" must be a list");
        }
        return v == null || !v.isArray() ? List.of() : v;
    }

    /** Reports the keys that nobody asked for. */
    void done() {
        for (JsonValue v = json.isObject() ? json.child : null; v != null; v = v.next) {
            if (!asked.contains(v.name)) {
                problem("unknown key \"" + v.name + "\"");
            }
        }
    }
}
