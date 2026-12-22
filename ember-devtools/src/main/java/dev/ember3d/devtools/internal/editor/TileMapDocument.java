package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;

/** An open tile map file (F3-110). A stroke is one step; steps share the chunks that they do not change. */
final class TileMapDocument extends Document<TileState> {

    static final String FOLDER = "tilemaps/";
    static final String ENDING = ".tilemap.json";
    /** A storey whose rectangle is larger, and mostly empty, is written in the parts that have something. */
    private static final int LARGE = 1 << 16;

    private TileState state;
    /** The letters that groups have in the file, by name. */
    private final Map<String, Character> letters = new LinkedHashMap<>();

    /** @throws IllegalArgumentException when the editor could not keep everything in the data, saying why */
    TileMapDocument(String id, JsonValue json) {
        super(id);
        state = read(json);
    }

    static JsonValue empty(String set) {
        return new JsonReader().parse("{ \"version\": 1, \"set\": " + PrefabFiles.quoted(set)
                + ", \"groups\": {}, \"storeys\": [] }");
    }

    static boolean isTileMap(JsonValue json) {
        return json != null && json.isObject() && json.has("set") && json.has("storeys");
    }

    @Override
    TileState content() {
        return state;
    }

    @Override
    void put(TileState state) {
        this.state = state;
    }

    @Override
    String type() {
        return "json";
    }

    // ---- Reading ----

    @Override
    TileState read(JsonValue json) {
        if (!isTileMap(json) || json.getInt("version", 0) != 1) {
            throw new IllegalArgumentException("it is not a tile map of version 1");
        }
        Map<Character, String> names = new HashMap<>();
        JsonValue groups = json.get("groups");
        for (JsonValue g = groups == null ? null : groups.child; g != null; g = g.next) {
            if (g.name.length() != 1 || !g.isString()) {
                throw new IllegalArgumentException("repair the file first: "
                        + "\"groups\" must be { \"letter\": \"group\" }");
            }
            names.put(g.name.charAt(0), g.asString());
            letters.put(g.asString(), g.name.charAt(0));
        }
        TileState.Painter out = TileState.empty(json.getString("set")).paint();
        for (JsonValue storey = json.get("storeys").child; storey != null; storey = storey.next) {
            rows(out, storey, "cells", TileState.CELLS, names);
            rows(out, storey, "walls-x", TileState.WALLS_X, names);
            rows(out, storey, "walls-z", TileState.WALLS_Z, names);
            JsonValue fixed = storey.get("fixed");
            for (JsonValue f = fixed == null ? null : fixed.child; f != null; f = f.next) {
                String wall = f.getString("wall", "");
                Place place = new Place(wall.equals("x") ? TileState.WALLS_X : wall.equals("z") ? TileState.WALLS_Z
                        : TileState.CELLS, f.getInt("x", 0), f.getInt("z", 0), storey.getInt("storey", 0));
                if (out.group(place) == null) {
                    throw new IllegalArgumentException("repair the file first: a \"fixed\" piece at " + place.x()
                            + ", " + place.z() + " where nothing is painted");
                }
                out.fix(place, new Fixed(f.getString("piece"), Math.floorMod(Math.round(f.getFloat("turn", 0f) / 90f),
                        4)));
            }
        }
        return out.done();
    }

    private static void rows(TileState.Painter out, JsonValue storey, String key, int layer,
            Map<Character, String> names) {
        JsonValue rows = storey.get(key);
        int z = storey.getInt("z", 0);
        for (JsonValue row = rows == null ? null : rows.child; row != null; row = row.next, z++) {
            String text = row.asString();
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) == '.') {
                    continue;
                }
                String group = names.get(text.charAt(i));
                if (group == null) {
                    throw new IllegalArgumentException("repair the file first: the letter '" + text.charAt(i)
                            + "' is not in \"groups\"");
                }
                out.set(new Place(layer, storey.getInt("x", 0) + i, z, storey.getInt("storey", 0)), group);
            }
        }
    }

    // ---- Writing ----

    @Override
    Supplier<String> text() {
        TileState now = state;
        now.groups.forEach(this::letter);
        Map<String, Character> its = new LinkedHashMap<>(letters);
        return () -> text(now, its);
    }

    private char letter(String group) {
        return letters.computeIfAbsent(group, name -> {
            for (char c : (name.toLowerCase(java.util.Locale.ROOT) + name.toUpperCase(java.util.Locale.ROOT)
                    + "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789").toCharArray()) {
                if (Character.isLetterOrDigit(c) && !letters.containsValue(c)) {
                    return c;
                }
            }
            char c = 0x100;   // more than 62 groups
            while (letters.containsValue(c)) {
                c++;
            }
            return c;
        });
    }

    /** The file's text for some content, with letters of its own. */
    static String text(String id, TileState state) {
        TileMapDocument out = new TileMapDocument(id, empty(state.set));
        out.put(state);
        return out.text().get();
    }

    private record Part(int storey, int x0, int z0, int x1, int z1) {
    }

    private static String text(TileState state, Map<String, Character> letters) {
        StringBuilder out = new StringBuilder("{ \"version\": 1, \"set\": ").append(PrefabFiles.quoted(state.set))
                .append(",\n  \"groups\": {");
        List<String> used = new ArrayList<>();
        state.each((place, group, fixed) -> {
            if (!used.contains(group)) {
                used.add(group);
            }
        });
        String comma = " ";
        for (Map.Entry<String, Character> each : letters.entrySet()) {
            if (used.contains(each.getKey())) {
                out.append(comma).append(PrefabFiles.quoted(each.getValue().toString())).append(": ")
                        .append(PrefabFiles.quoted(each.getKey()));
                comma = ", ";
            }
        }
        out.append(" },\n  \"storeys\": [");
        comma = "\n";
        for (Part part : parts(state)) {
            out.append(comma);
            part(out, state, part, letters);
            comma = ",\n";
        }
        return out.append(" ] }\n").toString();
    }

    private static List<Part> parts(TileState state) {
        Map<Integer, List<TileState.Key>> storeys = new TreeMap<>();
        state.chunks.keySet().forEach(k -> storeys.computeIfAbsent(k.storey(), s -> new ArrayList<>()).add(k));
        List<Part> out = new ArrayList<>();
        storeys.forEach((storey, keys) -> {
            keys.sort(Comparator.comparingInt(TileState.Key::z).thenComparingInt(TileState.Key::x));
            Part all = part(state, storey, keys);
            long area = (all.x1 - all.x0 + 1L) * (all.z1 - all.z0 + 1L);
            if (area > LARGE && area > 4L * keys.size() * TileState.SIZE * TileState.SIZE) {
                keys.forEach(key -> out.add(part(state, storey, List.of(key))));
            } else {
                out.add(all);
            }
        });
        return out;
    }

    /** The smallest rectangle round what these chunks have. */
    private static Part part(TileState state, int storey, List<TileState.Key> keys) {
        int[] b = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (TileState.Key key : keys) {
            TileState.Chunk chunk = state.chunks.get(key);
            for (int layer = 0; layer < 3; layer++) {
                for (int at = 0; at < TileState.SIZE * TileState.SIZE; at++) {
                    if (chunk.group(layer, at) != 0) {
                        Place p = TileState.place(key, layer, at);
                        b[0] = Math.min(b[0], p.x());
                        b[1] = Math.min(b[1], p.z());
                        b[2] = Math.max(b[2], p.x());
                        b[3] = Math.max(b[3], p.z());
                    }
                }
            }
        }
        return new Part(storey, b[0], b[1], b[2], b[3]);
    }

    private static void part(StringBuilder out, TileState state, Part part, Map<String, Character> letters) {
        out.append("  { \"storey\": ").append(part.storey).append(", \"x\": ").append(part.x0).append(", \"z\": ")
                .append(part.z0);
        List<String> fixed = new ArrayList<>();
        String[] keys = {"cells", "walls-x", "walls-z"};
        for (int layer = 0; layer < 3; layer++) {
            StringBuilder rows = new StringBuilder();
            boolean any = false;
            for (int z = part.z0; z <= part.z1; z++) {
                rows.append(z == part.z0 ? "\n      \"" : ",\n      \"");
                for (int x = part.x0; x <= part.x1; x++) {
                    Place p = new Place(layer, x, z, part.storey);
                    String group = state.group(p);
                    rows.append(group == null ? '.' : (char) letters.get(group));
                    any |= group != null;
                    Fixed piece = group == null ? null : state.fixed(p);
                    if (piece != null) {
                        fixed.add("{ \"x\": " + x + ", \"z\": " + z
                                + (layer == 0 ? "" : layer == 1 ? ", \"wall\": \"x\"" : ", \"wall\": \"z\"")
                                + ", \"piece\": " + PrefabFiles.quoted(piece.piece())
                                + (piece.turn() == 0 ? "" : ", \"turn\": " + piece.turn() * 90) + " }");
                    }
                }
                rows.append('"');
            }
            if (any) {
                out.append(",\n    \"").append(keys[layer]).append("\": [").append(rows).append(" ]");
            }
        }
        if (!fixed.isEmpty()) {
            out.append(",\n    \"fixed\": [\n      ").append(String.join(",\n      ", fixed)).append(" ]");
        }
        out.append(" }");
    }

    // ---- Steps ----

    @Override
    Edit edit(TileState before, TileState after, String label) {
        return new Change(this, before, after, label);
    }

    private record Change(TileMapDocument document, TileState before, TileState after, String label)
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
            return 300 + 900L * (before.ownChunks(after) + after.ownChunks(before));
        }

        @Override
        public boolean changesNothing() {
            return before == after || before.sameAs(after);
        }
    }
}
