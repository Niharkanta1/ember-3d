package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * An open dungeon (F3-112): the rules and, as {@code "layout"}, the dungeon that was thrown or drawn. What only the
 * editor needs is in {@code "editor"}: the rooms that are kept, and the map it was turned into.
 */
final class DungeonDocument extends Document<JsonValue> {

    static final String FOLDER = "dungeons/";
    static final String ENDING = ".dungeon.json";
    static final String LAYOUT = "layout";
    static final String EDITOR = "editor";

    private JsonValue json;

    DungeonDocument(String id, JsonValue json) {
        super(id);
        this.json = read(json);
    }

    /** Rules to begin with. */
    static JsonValue empty(String set) {
        return new JsonReader().parse("{ \"version\": 1, \"size\": [32, 32], \"storeys\": 1, \"rooms\": [6, 9], "
                + "\"roomSize\": [4, 7], \"corridor\": 2, \"border\": 2, \"loops\": 0.15, \"roles\": [ "
                + "{ \"role\": \"start\", \"place\": \"start\" }, { \"role\": \"boss\", \"place\": \"far\" } ], "
                + "\"tiles\": { \"set\": " + PrefabFiles.quoted(set) + " } }");
    }

    static boolean isDungeon(JsonValue json) {
        return json != null && json.isObject() && json.has("roles") && json.has("rooms") && json.has("tiles");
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
        if (!isDungeon(json) || !json.get("roles").isArray() || !json.get("tiles").isObject()) {
            throw new IllegalArgumentException("it is not a dungeon: \"roles\", \"rooms\" and \"tiles\" are needed");
        }
        return json;
    }

    @Override
    String type() {
        return "json";
    }

    // ---- What it says ----

    /** The rooms that stay when the rest is thrown again. */
    static Set<Integer> kept(JsonValue root) {
        Set<Integer> out = new TreeSet<>();
        JsonValue keep = root.has(EDITOR) ? root.get(EDITOR).get("keep") : null;
        for (JsonValue v = keep == null ? null : keep.child; v != null; v = v.next) {
            out.add(v.asInt());
        }
        return out;
    }

    static List<JsonValue> list(JsonValue root, String key) {
        return EnvironmentDocument.list(root, key);
    }

    // ---- Changes; each returns new content ----

    /** With a value at the end of a path of keys and numbers of list entries; null removes it. */
    static JsonValue with(JsonValue root, JsonValue value, Object... path) {
        JsonValue out = shallow(root);
        JsonValue at = out;
        for (int i = 0; i < path.length; i++) {
            boolean last = i == path.length - 1;
            JsonValue old = path[i] instanceof Integer n ? at.get(n) : at.get((String) path[i]);
            JsonValue next = last ? value == null ? null : PrefabDocument.copy(value) : old != null ? shallow(old)
                    : new JsonValue(path[i + 1] instanceof Integer ? JsonValue.ValueType.array
                    : JsonValue.ValueType.object);
            put(at, old, path[i], next);
            at = next;
        }
        return out;
    }

    private static void put(JsonValue parent, JsonValue old, Object key, JsonValue next) {
        String name = key instanceof String s ? s : null;
        List<JsonValue> children = new ArrayList<>();
        for (JsonValue v = parent.child; v != null; v = v.next) {
            children.add(v == old ? next : v);
        }
        if (old == null) {
            children.add(next);
        }
        while (parent.child != null) {
            parent.child.remove();
        }
        for (JsonValue each : children) {
            if (each == null) {
                continue;
            }
            String its = each == next && name != null ? name : each.name;
            each.next = null;
            each.prev = null;
            if (parent.isObject()) {
                parent.addChild(its, each);
            } else {
                parent.addChild(each);
            }
        }
    }

    private static JsonValue shallow(JsonValue v) {
        return PrefabDocument.copy(v);
    }

    @Override
    Edit edit(JsonValue before, JsonValue after, String label) {
        return new Change(this, before, after, label);
    }

    private record Change(DungeonDocument document, JsonValue before, JsonValue after, String label) implements Edit {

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
            return before == after || PrefabDocument.same(before, after);
        }
    }

    // ---- The file ----

    @Override
    Supplier<String> text() {
        JsonValue now = json;
        return () -> text(now);
    }

    /** A line for each value of the rules, and for each thing of the layout. */
    static String text(JsonValue root) {
        StringBuilder out = new StringBuilder("{");
        for (JsonValue v = root.child; v != null; v = v.next) {
            out.append("\n  ").append(PrefabFiles.quoted(v.name)).append(": ");
            if (v.name.equals(LAYOUT) && v.isObject() || v.name.equals("contents") && v.isObject()) {
                out.append('{');
                for (JsonValue part = v.child; part != null; part = part.next) {
                    out.append(part.isArray() && part.child != null && part.child.isObject() || part.prev == null
                            ? "\n    " : " ").append(PrefabFiles.quoted(part.name)).append(": ");
                    value(out, part, "      ");
                    out.append(part.next == null ? "" : ",");
                }
                out.append(" }");
            } else {
                value(out, v, "    ");
            }
            out.append(v.next == null ? "" : ",");
        }
        return out.append("\n}\n").toString();
    }

    /** Lists of objects have a line for each entry, and rows of cells one for each row. */
    private static void value(StringBuilder out, JsonValue v, String indent) {
        if (!v.isArray() || v.child == null || !v.child.isObject()) {
            out.append(PrefabFiles.inline(v));
            return;
        }
        out.append('[');
        for (JsonValue each = v.child; each != null; each = each.next) {
            out.append('\n').append(indent);
            JsonValue rows = each.get("rows");
            if (rows == null || rows.child == null) {
                out.append(PrefabFiles.inline(each));
            } else {
                out.append("{ \"x\": ").append(each.getInt("x")).append(", \"z\": ").append(each.getInt("z"))
                        .append(", \"rows\": [");
                for (JsonValue row = rows.child; row != null; row = row.next) {
                    out.append('\n').append(indent).append("  ").append(PrefabFiles.inline(row))
                            .append(row.next == null ? "" : ",");
                }
                out.append(" ] }");
            }
            out.append(each.next == null ? "" : ",");
        }
        out.append(" ]");
    }
}
