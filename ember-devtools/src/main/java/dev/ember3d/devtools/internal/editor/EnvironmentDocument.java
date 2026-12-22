package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/** An open {@code .env.json} (F3-124): sky, sun, fog and the rest, each a part the file may leave out, and lists. */
final class EnvironmentDocument extends Document<JsonValue> {

    static final String POST = "post";
    static final String DAY = "day";

    private JsonValue json;

    EnvironmentDocument(String id, JsonValue json) {
        super(id);
        this.json = read(json);
    }

    static JsonValue empty() {
        return new JsonReader().parse("""
                { "version": 2,
                  "sky": { "top": "#3d7cc9", "horizon": "#cfe4f2", "ground": "#aab4b0", "sunSize": 2.5,
                    "sunGlow": 0.6 },
                  "sun": { "yaw": 40, "pitch": 50, "color": "#fff1d8", "intensity": 3 },
                  "ambient": { "sky": "#bcd6f0", "ground": "#8a7a66", "intensity": 0.5 } }""");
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
        if (json == null || !json.isObject()) {
            throw new IllegalArgumentException("it is not an environment");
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
        return "environment";
    }

    /** A part of the file, or null. */
    JsonValue part(String name) {
        return MapDocument.value(json, name);
    }

    /** A value of a part, or null where the file does not have it; {@code fog.low} is a part too. */
    static JsonValue value(JsonValue root, String part, String key) {
        JsonValue at = root;
        for (String name : part.split("\\.")) {
            at = at == null || !at.isObject() ? null : MapDocument.value(at, name);
        }
        return at == null || !at.isObject() ? null : MapDocument.value(at, key);
    }

    // ---- Changes to some content; each returns a new one ----

    /** Sets a value of a part, or with null takes it out. */
    static JsonValue with(JsonValue root, String part, String key, JsonValue value) {
        int dot = part.indexOf('.');
        String first = dot < 0 ? part : part.substring(0, dot);
        JsonValue now = MapDocument.value(root, first);
        JsonValue object = now == null || !now.isObject() ? new JsonValue(JsonValue.ValueType.object) : now;
        return withPart(root, first, dot < 0 ? PrefabPanel.with(object, key, value)
                : with(object, part.substring(dot + 1), key, value));
    }

    /** Sets a whole part, or with null takes it out. */
    static JsonValue withPart(JsonValue root, String part, JsonValue value) {
        JsonValue out = PrefabPanel.with(root, part, value);
        boolean second = MapDocument.value(out, POST) != null || MapDocument.value(out, DAY) != null;
        return second && out.getInt("version", 1) < 2 ? PrefabPanel.with(out, "version", new JsonValue(2L)) : out;
    }

    /** The entries of a list of the file, such as its post effects. */
    static List<JsonValue> list(JsonValue root, String part) {
        List<JsonValue> out = new ArrayList<>();
        JsonValue all = MapDocument.value(root, part);
        for (JsonValue v = all == null || !all.isArray() ? null : all.child; v != null; v = v.next) {
            out.add(v);
        }
        return out;
    }

    /** Changes a list; {@code change} gets a copy of it that it may alter. */
    static JsonValue withList(JsonValue root, String part, UnaryOperator<List<JsonValue>> change) {
        JsonValue all = new JsonValue(JsonValue.ValueType.array);
        for (JsonValue v : change.apply(list(root, part))) {
            all.addChild(PrefabDocument.copy(v));
        }
        return withPart(root, part, all);
    }

    /** Sets a value of a list's entry, or with null takes it out. */
    static JsonValue withEntry(JsonValue root, String part, int index, String key, JsonValue value) {
        return withList(root, part, all -> {
            all.set(index, PrefabPanel.with(all.get(index), key, value));
            return all;
        });
    }

    /** Puts an entry one place earlier ({@code by} -1) or later. */
    static JsonValue moved(JsonValue root, String part, int index, int by) {
        return withList(root, part, all -> {
            all.add(index + by, all.remove(index));
            return all;
        });
    }

    // ---- The file ----

    static String text(JsonValue json) {
        StringBuilder out = new StringBuilder("{");
        for (JsonValue v = json.child; v != null; v = v.next) {
            String key = "  " + PrefabFiles.quoted(v.name) + ": ";
            out.append('\n').append(key).append(PrefabFiles.wrapped(v, 2, key.length()))
                    .append(v.next == null ? "" : ",");
        }
        return out.append("\n}\n").toString();
    }

    @Override
    Edit edit(JsonValue before, JsonValue after, String label) {
        return new Change(this, PrefabDocument.copy(before), PrefabDocument.copy(after), label);
    }

    private record Change(EnvironmentDocument document, JsonValue before, JsonValue after, String label)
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
