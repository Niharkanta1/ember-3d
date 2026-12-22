package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** An open tile set file (F3-110): groups of pieces as JSON; see {@code dev.ember3d.tiles} for what the keys mean. */
final class TileSetDocument extends Document<JsonValue> {

    static final String FOLDER = "tilesets/";
    static final String ENDING = ".tileset.json";
    static final List<String> KINDS = List.of("floor", "wall", "block");
    static final List<String> COLLIDERS = List.of("box", "mesh", "none");
    static final List<String> CELL_ROLES = List.of("middle", "edge", "outer-corner", "inner-corner", "strip", "end",
            "single");
    static final List<String> WALL_ROLES = List.of("straight", "end", "corner", "tee", "cross", "door", "window");

    private JsonValue json;

    TileSetDocument(String id, JsonValue json) {
        super(id);
        this.json = read(json);
    }

    static JsonValue empty() {
        return new JsonReader().parse("{ \"version\": 1, \"cell\": 2, \"storey\": 3, \"groups\": [] }");
    }

    static boolean isTileSet(JsonValue json) {
        JsonValue groups = json != null && json.isObject() ? MapDocument.value(json, "groups") : null;
        return groups != null && groups.isArray() && json.has("version");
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
        if (!isTileSet(json)) {
            throw new IllegalArgumentException("it is not a tile set");
        }
        for (JsonValue g : groups(json)) {
            if (!g.isObject() || MapDocument.value(g, "pieces") != null && !g.get("pieces").isArray()) {
                throw new IllegalArgumentException("repair the file first: a group must be an object with \"pieces\"");
            }
        }
        return json;
    }

    @Override
    String type() {
        return "json";
    }

    @Override
    Supplier<String> text() {
        JsonValue now = json;
        return () -> text(now);
    }

    // ---- What it says ----

    static List<JsonValue> groups(JsonValue root) {
        return EnvironmentDocument.list(root, "groups");
    }

    static List<JsonValue> pieces(JsonValue group) {
        return EnvironmentDocument.list(group, "pieces");
    }

    static String kind(JsonValue group) {
        return group.getString("kind", "floor");
    }

    static boolean isWall(JsonValue group) {
        return kind(group).equals("wall");
    }

    static List<String> roles(JsonValue group) {
        return isWall(group) ? WALL_ROLES : CELL_ROLES;
    }

    static String role(JsonValue group, JsonValue piece) {
        return piece.getString("role", roles(group).get(0));
    }

    /** The group of this name, or null. */
    static JsonValue group(JsonValue root, String name) {
        return groups(root).stream().filter(g -> name != null && name.equals(g.getString("name", null))).findFirst()
                .orElse(null);
    }

    /** The piece of this name in a group, or null. */
    static JsonValue piece(JsonValue group, String name) {
        return group == null ? null : pieces(group).stream()
                .filter(p -> name != null && name.equals(p.getString("name", null))).findFirst().orElse(null);
    }

    static float cell(JsonValue root) {
        return root.getFloat("cell", 2f);
    }

    static float storey(JsonValue root) {
        return root.getFloat("storey", 3f);
    }

    // ---- Changes; each returns new content ----

    static JsonValue withGroup(JsonValue root, int group, String key, JsonValue value) {
        return EnvironmentDocument.withEntry(root, "groups", group, key, value);
    }

    static JsonValue withPiece(JsonValue root, int group, int piece, String key, JsonValue value) {
        JsonValue of = groups(root).get(group);
        return withGroup(root, group, "pieces",
                MapDocument.value(EnvironmentDocument.withEntry(of, "pieces", piece, key, value), "pieces"));
    }

    static JsonValue withNewGroup(JsonValue root, String name, String kind) {
        JsonValue group = new JsonReader().parse("{ \"name\": " + PrefabFiles.quoted(name) + ", \"kind\": \"" + kind
                + "\", \"pieces\": [] }");
        return EnvironmentDocument.withList(root, "groups", all -> {
            all.add(group);
            return all;
        });
    }

    static JsonValue withNewPiece(JsonValue root, int group, String role, String model) {
        JsonValue piece = new JsonReader().parse("{ \"role\": \"" + role + "\", \"model\": "
                + PrefabFiles.quoted(model) + " }");
        JsonValue of = groups(root).get(group);
        return withGroup(root, group, "pieces", MapDocument.value(EnvironmentDocument.withList(of, "pieces", all -> {
            all.add(piece);
            return all;
        }), "pieces"));
    }

    static JsonValue withoutGroup(JsonValue root, int group) {
        return EnvironmentDocument.withList(root, "groups", all -> {
            all.remove(group);
            return all;
        });
    }

    static JsonValue withoutPiece(JsonValue root, int group, int piece) {
        JsonValue of = groups(root).get(group);
        return withGroup(root, group, "pieces", MapDocument.value(EnvironmentDocument.withList(of, "pieces", all -> {
            all.remove(piece);
            return all;
        }), "pieces"));
    }

    /** With what {@link TileSetGuess} found: a group that is there already gets the pieces whose models it lacks. */
    static JsonValue withGuess(JsonValue root, JsonValue guess) {
        JsonValue out = root;
        for (JsonValue g : groups(guess)) {
            String name = g.getString("name");
            int at = names(out).indexOf(name);
            if (at < 0) {
                out = EnvironmentDocument.withList(out, "groups", all -> {
                    all.add(g);
                    return all;
                });
                continue;
            }
            List<String> has = new ArrayList<>();
            pieces(groups(out).get(at)).forEach(p -> has.add(role(g, p) + p.getString("model", "")));
            JsonValue old = groups(out).get(at);
            out = withGroup(out, at, "pieces", MapDocument.value(EnvironmentDocument.withList(old, "pieces", all -> {
                for (JsonValue p : pieces(g)) {
                    if (!has.contains(role(g, p) + p.getString("model", ""))) {
                        all.add(p);
                    }
                }
                return all;
            }), "pieces"));
        }
        return out;
    }

    static List<String> names(JsonValue root) {
        return groups(root).stream().map(g -> g.getString("name", "")).toList();
    }

    // ---- The file ----

    /** A line for each piece, where it fits. */
    static String text(JsonValue json) {
        StringBuilder out = new StringBuilder("{");
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (v.name.equals("groups")) {
                out.append("\n  \"groups\": [");
                for (JsonValue g = v.child; g != null; g = g.next) {
                    group(out, g);
                }
                out.append(v.child == null ? "]" : "\n  ]");
            } else {
                out.append("\n  ").append(PrefabFiles.quoted(v.name)).append(": ").append(PrefabFiles.inline(v));
            }
            out.append(v.next == null ? "" : ",");
        }
        return out.append("\n}\n").toString();
    }

    private static void group(StringBuilder out, JsonValue group) {
        out.append("\n    {");
        for (JsonValue v = group.child; v != null; v = v.next) {
            out.append(' ').append(PrefabFiles.quoted(v.name)).append(": ");
            if (v.name.equals("pieces") && v.child != null) {
                out.append('[');
                for (JsonValue p = v.child; p != null; p = p.next) {
                    out.append("\n      ").append(PrefabFiles.inline(p)).append(p.next == null ? "" : ",");
                }
                out.append(" ]");
            } else {
                out.append(PrefabFiles.inline(v));
            }
            out.append(v.next == null ? "" : ",");
        }
        out.append(" }").append(group.next == null ? "" : ",");
    }

    @Override
    Edit edit(JsonValue before, JsonValue after, String label) {
        return new Change(this, PrefabDocument.copy(before), PrefabDocument.copy(after), label);
    }

    private record Change(TileSetDocument document, JsonValue before, JsonValue after, String label)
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
