package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The open map (F3-058): its base and its objects as JSON, each object with a number that never changes. States and the
 * JSON in them are never changed; every edit makes a new state, and objects it does not touch keep their JSON. Knows
 * nothing of ImGui, GL or files.
 */
final class MapDocument extends Document<MapDocument.State> {

    /** The kind of an item that is a tile map (F3-109); its key has the asset. The file lists them apart. */
    static final String TILES = "tiles";
    /** The kind and key of the map's landscape (F3-113); there is one at most. */
    static final String TERRAIN = "terrain";
    static final String SHAPE = "shape";
    /** An object's keys in the order they are written (F3-057's table). */
    private static final List<String> KEYS = List.of("name", "parent", "attached", "prefab", "spawn", "model",
            TERRAIN, TILES, SHAPE,
            "position", "rotation", "scale", "seen", "collider", "set", "properties");

    /** One object of the map. */
    record Item(int number, JsonValue json) {

        String name() {
            return text("name");
        }

        /** The name of the object its pose is relative to (F3-104), or an empty text. */
        String parent() {
            return text("parent");
        }

        /**
         * What it is: {@code prefab}, {@code spawn}, {@code model}, {@code tiles}, {@code terrain}, {@code shape}, or
         * {@code marker}.
         */
        String kind() {
            for (String kind : new String[] {"prefab", "spawn", "model", TILES, TERRAIN, SHAPE}) {
                if (value(json, kind) != null) {
                    return kind;
                }
            }
            return "marker";
        }

        /** A text value, or an empty text; of a shape (F3-170) its own kind, such as {@code wall}. */
        String text(String key) {
            JsonValue v = value(json, key);
            if (v != null && v.isObject() && key.equals(SHAPE)) {
                v = value(v, "kind");
            }
            return v != null && v.isString() ? v.asString() : "";
        }

        /** Puts the object's pose as written, relative to a parent, into a transform. */
        Transform pose(Transform out) {
            JsonValue p = value(json, "position");
            JsonValue r = value(json, "rotation");
            JsonValue s = value(json, "scale");
            out.position.set(part(p, 0, 0f), part(p, 1, 0f), part(p, 2, 0f));
            out.rotation.setEulerAngles(part(r, 0, 0f), part(r, 1, 0f), part(r, 2, 0f));
            out.scale.set(part(s, 0, 1f), part(s, 1, 1f), part(s, 2, 1f));
            return out;
        }

        /** The three numbers of {@code position}, {@code rotation} or {@code scale}. */
        float[] numbers(String key) {
            JsonValue v = value(json, key);
            float standard = key.equals("scale") ? 1f : 0f;
            return new float[] {part(v, 0, standard), part(v, 1, standard), part(v, 2, standard)};
        }

        /** The same object with one key set; null removes the key. A new key goes to its place in the usual order. */
        Item with(String key, JsonValue value) {
            JsonValue out = new JsonValue(JsonValue.ValueType.object);
            boolean placed = value == null;
            for (JsonValue v = json.child; v != null; v = v.next) {
                if (v.name.equals(key)) {
                    if (value != null) {
                        out.addChild(key, PrefabDocument.copy(value));
                    }
                    placed = true;
                } else {
                    if (!placed && value(json, key) == null && rank(v.name) > rank(key)) {
                        out.addChild(key, PrefabDocument.copy(value));
                        placed = true;
                    }
                    out.addChild(v.name, PrefabDocument.copy(v));
                }
            }
            if (!placed) {
                out.addChild(key, PrefabDocument.copy(value));
            }
            return new Item(number, out);
        }

        /** A level word such as {@code body} (F3-062) goes behind {@code collider}; unknown keys count as one. */
        private static int rank(String key) {
            int index = KEYS.indexOf(key);
            int collider = KEYS.indexOf("collider");
            return index < 0 ? collider * 2 + 1 : index * 2;
        }

        /** With {@code position}, {@code rotation} or {@code scale}, to 0.001; left out at its default. */
        Item withNumbers(String key, float x, float y, float z) {
            if (value(json, TILES) != null) {   // stands upright and has its set's size
                if (key.equals("scale")) {
                    return this;
                } else if (key.equals("rotation")) {
                    y = 0f;
                    z = 0f;
                }
            }
            if (value(json, TERRAIN) != null && !key.equals("position")) {   // lies as it is
                return this;
            }
            float standard = key.equals("scale") ? 1f : 0f;
            float least = key.equals("scale") ? 0.001f : -Float.MAX_VALUE;   // a map's scale must be above 0
            float a = Math.max(least, rounded(x));
            float b = Math.max(least, rounded(y));
            float c = Math.max(least, rounded(z));
            if (a == standard && b == standard && c == standard) {
                return with(key, null);
            }
            return with(key, key.equals("scale") && a == b && b == c ? new JsonValue((double) a)
                    : PrefabPanel.array(a, b, c));
        }

        Item withPose(Vector3 position, Quaternion rotation, Vector3 scale) {
            return withNumbers("position", position.x, position.y, position.z)
                    .withNumbers("rotation", rotation.getYaw(), rotation.getPitch(), rotation.getRoll())
                    .withNumbers("scale", scale.x, scale.y, scale.z);
        }
    }

    /** The whole map at one moment. */
    /** @param place the header of a hand-made place (F3-090), not to be changed; null when the map is no place */
    record State(String base, String environment, List<Item> items, JsonValue place) {

        State(String base, String environment, List<Item> items) {
            this(base, environment, items, null);
        }

        /** The object with this number, or null. */
        Item item(int number) {
            for (Item item : items) {
                if (item.number() == number) {
                    return item;
                }
            }
            return null;
        }

        State withBase(String base) {
            return new State(base, environment, items, place);
        }

        /** With this environment file (F3-072), or null for none. */
        State withEnvironment(String environment) {
            return new State(base, environment, items, place);
        }

        /** With this place header (F3-090), or null to be no place; the map is written as version 2 with one. */
        State withPlace(JsonValue place) {
            return new State(base, environment, items, place);
        }

        /** With this object changed, or added at the end. */
        State with(Item item) {
            List<Item> out = new ArrayList<>(items);
            for (int i = 0; i < out.size(); i++) {
                if (out.get(i).number() == item.number()) {
                    out.set(i, item);
                    return new State(base, environment, List.copyOf(out), place);
                }
            }
            out.add(item);
            return new State(base, environment, List.copyOf(out), place);
        }

        /** With these objects changed; those that are not in the map come to its end. */
        State withAll(Collection<Item> changed) {
            Map<Integer, Item> rest = new LinkedHashMap<>();
            changed.forEach(item -> rest.put(item.number(), item));
            List<Item> out = new ArrayList<>(items.size() + changed.size());
            for (Item item : items) {
                Item now = rest.remove(item.number());
                out.add(now == null ? item : now);
            }
            out.addAll(rest.values());
            return withItems(out);
        }

        State withItems(List<Item> items) {
            return new State(base, environment, List.copyOf(items), place);
        }

        State without(Collection<Integer> numbers) {
            List<Item> out = new ArrayList<>(items);
            out.removeIf(item -> numbers.contains(item.number()));
            return new State(base, environment, List.copyOf(out), place);
        }
    }

    /** Keys of the file the editor does not know; the loader reports them, and they are kept. Never changed. */
    private JsonValue others = new JsonValue(JsonValue.ValueType.object);
    private State state;
    private int nextNumber;

    /**
     * @throws IllegalArgumentException when the editor could not keep everything in the data, listing why
     */
    MapDocument(String id, JsonValue json) {
        super(id);
        JsonValue objects = json.isObject() ? value(json, "objects") : null;
        JsonValue number = json.isObject() ? value(json, "version") : null;
        if (objects == null || !objects.isArray() || number == null || !number.isLong() || number.asLong() < 1
                || number.asLong() > MapFile.VERSION) {
            throw new IllegalArgumentException("it is not a map of version 1 to " + MapFile.VERSION);
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!v.name.equals("version") && !v.name.equals("base") && !v.name.equals("environment")
                    && !v.name.equals("objects") && !v.name.equals("place") && !v.name.equals(TILES)
                    && !v.name.equals(TERRAIN)) {
                others.addChild(v.name, PrefabDocument.copy(v));
            }
        }
        List<String> mistakes = new ArrayList<>();
        JsonValue base = value(json, "base");
        if (base != null && !base.isString()) {
            mistakes.add("\"base\" must be text");
        }
        JsonValue environment = value(json, "environment");
        if (environment != null && !environment.isString()) {
            mistakes.add("\"environment\" must be text");
        }
        List<Item> items = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int index = 1;
        for (JsonValue v = objects.child; v != null; v = v.next, index++) {
            JsonValue name = v.isObject() ? value(v, "name") : null;
            if (name == null || !name.isString() || name.asString().isBlank()) {
                mistakes.add("object " + index + " has no name");
            } else if (!names.add(name.asString())) {
                mistakes.add("two objects are called \"" + name.asString() + "\"");
            } else if (!threeNumbers(value(v, "position")) || !threeNumbers(value(v, "rotation"))
                    || !threeNumbers(value(v, "scale")) && !value(v, "scale").isNumber()) {
                mistakes.add("\"" + name.asString() + "\" has a wrong position, rotation or scale");
            } else if (value(v, "parent") != null && !value(v, "parent").isString()) {
                mistakes.add("the parent of \"" + name.asString() + "\" must be a name");
            }
            items.add(new Item(nextNumber++, PrefabDocument.copy(v)));
        }
        terrain(value(json, TERRAIN), items, names, mistakes);
        tiles(value(json, TILES), items, names, mistakes);
        if (!mistakes.isEmpty()) {
            throw new IllegalArgumentException("repair the file first: " + String.join("; ", mistakes));
        }
        JsonValue place = value(json, "place");
        state = new State(base == null ? null : base.asString(),
                environment == null ? null : environment.asString(), List.copyOf(items),
                place == null ? null : PrefabDocument.copy(place));
    }

    /** The file's terrain as an item; it has no name of its own there. */
    private void terrain(JsonValue terrain, List<Item> items, Set<String> names, List<String> mistakes) {
        if (terrain == null) {
            return;
        }
        JsonValue map = terrain.isObject() ? value(terrain, "map") : null;
        if (map == null || !map.isString() || !threeNumbers(value(terrain, "position"))) {
            mistakes.add("the terrain needs \"map\", and three numbers as \"position\"");
            return;
        }
        String name = TERRAIN;
        for (int i = 2; !names.add(name); i++) {
            name = TERRAIN + "-" + i;
        }
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("name", new JsonValue(name));
        out.addChild(TERRAIN, new JsonValue(map.asString()));
        for (JsonValue each = terrain.child; each != null; each = each.next) {
            if (!each.name.equals("map")) {
                out.addChild(each.name, PrefabDocument.copy(each));
            }
        }
        items.add(new Item(nextNumber++, out));
    }

    /** An item as the file has the terrain. */
    private static JsonValue terrain(Item item) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("map", new JsonValue(item.text(TERRAIN)));
        for (JsonValue v = item.json().child; v != null; v = v.next) {
            if (!v.name.equals("name") && !v.name.equals(TERRAIN)) {
                out.addChild(v.name, PrefabDocument.copy(v));
            }
        }
        return out;
    }

    /** Reads the file's list of tile maps, each as an item; their names may be those of objects nowhere else. */
    private void tiles(JsonValue tiles, List<Item> items, Set<String> names, List<String> mistakes) {
        if (tiles != null && !tiles.isArray()) {
            mistakes.add("\"tiles\" must be a list");
            return;
        }
        for (JsonValue v = tiles == null ? null : tiles.child; v != null; v = v.next) {
            JsonValue map = v.isObject() ? value(v, "map") : null;
            JsonValue turn = v.isObject() ? value(v, "rotation") : null;
            if (map == null || !map.isString() || !threeNumbers(value(v, "position"))
                    || turn != null && !turn.isNumber()) {
                mistakes.add("a tile map needs \"map\", three numbers as \"position\" and one as \"rotation\"");
                continue;
            }
            String name = v.getString("name", map.asString());
            if (!names.add(name)) {
                mistakes.add("two objects are called \"" + name + "\"");
            }
            JsonValue out = new JsonValue(JsonValue.ValueType.object);
            out.addChild("name", new JsonValue(name));
            out.addChild(TILES, new JsonValue(map.asString()));
            for (JsonValue each = v.child; each != null; each = each.next) {
                if (each.name.equals("rotation")) {
                    out.addChild("rotation", PrefabPanel.array(turn.asFloat(), 0f, 0f));
                } else if (!each.name.equals("name") && !each.name.equals("map")) {
                    out.addChild(each.name, PrefabDocument.copy(each));
                }
            }
            items.add(new Item(nextNumber++, out));
        }
    }

    /** An item as the file lists tile maps. */
    private static JsonValue tiles(Item item) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        if (!item.name().equals(item.text(TILES))) {
            out.addChild("name", new JsonValue(item.name()));
        }
        out.addChild("map", new JsonValue(item.text(TILES)));
        for (JsonValue v = item.json().child; v != null; v = v.next) {
            if (v.name.equals("rotation")) {
                out.addChild("rotation", new JsonValue((double) item.numbers("rotation")[0]));
            } else if (!v.name.equals("name") && !v.name.equals(TILES)) {
                out.addChild(v.name, PrefabDocument.copy(v));
            }
        }
        return out;
    }

    /** A new map's data. */
    static JsonValue empty(String base) {
        return empty(base, null);
    }

    private static JsonValue empty(String base, String environment) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("version", new JsonValue(1L));
        if (base != null) {
            out.addChild("base", new JsonValue(base));
        }
        if (environment != null) {
            out.addChild("environment", new JsonValue(environment));
        }
        out.addChild("objects", new JsonValue(JsonValue.ValueType.array));
        return out;
    }

    /** Whether loaded JSON is a map, as {@link Editor#isPrefab} tells prefabs. */
    static boolean isMap(JsonValue json) {
        JsonValue objects = json != null && json.isObject() ? value(json, "objects") : null;
        return objects != null && objects.isArray() && value(json, "version") != null;
    }

    State state() {
        return state;
    }

    @Override
    State content() {
        return state;
    }

    @Override
    void put(State state) {
        this.state = state;
    }

    /** Objects keep their number by their name. Keys the editor does not know are taken over for good. */
    @Override
    State read(JsonValue json) {
        MapDocument theirs = new MapDocument(id, json);
        Map<String, Integer> numbers = new HashMap<>();
        state.items().forEach(item -> numbers.put(item.name(), item.number()));
        List<Item> items = new ArrayList<>();
        for (Item item : theirs.state.items()) {
            Integer number = numbers.get(item.name());
            items.add(new Item(number != null ? number : nextNumber++, item.json()));
        }
        others = theirs.others;
        return new State(theirs.state.base(), theirs.state.environment(), List.copyOf(items), theirs.state.place());
    }

    @Override
    Supplier<String> text() {
        State now = state;
        JsonValue rest = others;
        return () -> MapFiles.text(json(now.base(), now.environment(), now.items(), now.place(), rest));
    }

    @Override
    String type() {
        return "json";
    }

    /** The whole map, as Save writes it. */
    JsonValue json() {
        return json(state.base(), state.environment(), state.items(), state.place());
    }

    /** A map with these objects. */
    JsonValue json(String base, String environment, List<Item> items) {
        return json(base, environment, items, state.place());
    }

    /** A map with these objects and this place header (F3-090; null: none), in the oldest version that can hold it. */
    JsonValue json(String base, String environment, List<Item> items, JsonValue place) {
        return json(base, environment, items, place, others);
    }

    private static JsonValue json(String base, String environment, List<Item> items, JsonValue place,
            JsonValue others) {
        JsonValue out = empty(base, environment);
        if (place != null) {
            out.get("version").set(2L, null);
            out.addChild("place", PrefabDocument.copy(place));
        }
        JsonValue tiles = new JsonValue(JsonValue.ValueType.array);
        JsonValue terrain = null;
        boolean shapes = false;
        for (Item item : items) {
            shapes |= value(item.json(), SHAPE) != null;
            if (item.kind().equals(TERRAIN)) {
                terrain = terrain(item);
                continue;
            }
            if (item.kind().equals(TILES)) {
                tiles.addChild(tiles(item));
                continue;
            }
            out.get("objects").addChild(PrefabDocument.copy(item.json()));
            if (value(item.json(), "parent") != null || value(item.json(), "attached") != null) {
                out.get("version").set(3L, null);
            }
        }
        for (JsonValue v = others.child; v != null; v = v.next) {
            out.addChild(v.name, PrefabDocument.copy(v));
        }
        if (tiles.child != null) {
            out.get("version").set(4L, null);
            out.addChild(TILES, tiles);
        }
        if (terrain != null) {
            out.get("version").set(5L, null);
            out.addChild(TERRAIN, terrain);
        }
        if (shapes) {
            out.get("version").set(6L, null);
        }
        return out;
    }

    /** A new object from keys such as {@code prefab}; not in the map yet. */
    Item make(String name, JsonValue keys) {
        Item item = new Item(nextNumber++, new JsonValue(JsonValue.ValueType.object)).with("name", new JsonValue(name));
        for (JsonValue v = keys.child; v != null; v = v.next) {
            if (!v.name.equals("name")) {
                item = item.with(v.name, v);
            }
        }
        return item;
    }

    /**
     * A name no object has: {@code wanted} without its number, and the next free one ({@code crate-7} gives
     * {@code crate-8}).
     *
     * @param taken names that are used elsewhere, such as those of the base
     */
    static String freeName(State state, Collection<String> taken, String wanted) {
        return freeName(used(state, taken), wanted);
    }

    private static Set<String> used(State state, Collection<String> taken) {
        Set<String> used = new HashSet<>(taken);
        state.items().forEach(item -> used.add(item.name()));
        return used;
    }

    static String freeName(Set<String> used, String wanted) {
        int dash = wanted.lastIndexOf('-');
        String stem = wanted;
        int number = 1;
        if (dash > 0 && wanted.substring(dash + 1).matches("[0-9]{1,6}")) {
            stem = wanted.substring(0, dash);
            number = Integer.parseInt(wanted.substring(dash + 1)) + 1;
        }
        while (used.contains(stem + "-" + number)) {
            number++;
        }
        return stem + "-" + number;
    }

    /** The name for a new object of an asset: the last part of the ID ({@code prefab.crate.big} gives {@code big}). */
    static String stem(String asset) {
        String last = asset.substring(Math.max(asset.lastIndexOf('.'), asset.lastIndexOf('/')) + 1);
        return last.isEmpty() ? "object" : last;
    }

    /** {@link MapTree#transformed} of the state. */
    static State transformed(State state, Collection<Integer> numbers, PoseChange change) {
        return new MapTree(state).transformed(numbers, change);
    }

    static State transformed(State state, Collection<Integer> numbers, Pose from, Transform now) {
        return new MapTree(state).transformed(numbers, from, now);
    }

    /** Copies of objects with names of their own, in place; not in the map yet. */
    List<Item> copies(Collection<Integer> numbers, Collection<String> taken) {
        return adopted(state.items().stream().filter(item -> numbers.contains(item.number())).toList(), taken);
    }

    /**
     * Copies of objects of this or another map, not in this one yet: with names that are free here, and with parents
     * among the copies where they have them.
     *
     * @param taken names that are used elsewhere, such as those of the base
     */
    List<Item> adopted(List<Item> items, Collection<String> taken) {
        Set<String> used = used(state, taken);
        Map<String, String> names = new HashMap<>();
        for (Item item : items) {
            String name = used.contains(item.name()) ? freeName(used, item.name()) : item.name();
            used.add(name);
            names.put(item.name(), name);
        }
        List<Item> out = new ArrayList<>();
        for (Item item : items) {
            Item copy = new Item(nextNumber++, item.json()).with("name", new JsonValue(names.get(item.name())));
            String parent = names.get(item.parent());
            out.add(parent == null ? copy : copy.with("parent", new JsonValue(parent)));
        }
        return out;
    }

    /** Objects and what is below them as a map of their own, for the clipboard: where they are, without the rest. */
    static String clip(State state, Collection<Integer> numbers) {
        MapTree tree = new MapTree(state);
        Set<Integer> all = tree.withBelow(numbers);
        State freed = tree.freed(tree.topmost(numbers).stream().map(Item::number).toList());
        return MapFiles.text(json(null, null, freed.items().stream().filter(i -> all.contains(i.number())).toList(),
                null, new JsonValue(JsonValue.ValueType.object)));
    }

    /** The objects of a map as text, such as {@link #clip} writes; empty when it is no map the editor can keep. */
    static List<Item> clipped(String text) {
        try {
            JsonValue json = text == null || !text.contains("\"objects\"") ? null : new JsonReader().parse(text);
            return isMap(json) ? new MapDocument("clipboard", json).state().items() : List.of();
        } catch (RuntimeException e) {   // some other text
            return List.of();
        }
    }

    /** The change from one state to another, as one step. */
    @Override
    Edit edit(State before, State after, String label) {
        return new Change(this, header(before), header(after),
                ListChange.between(before.items(), after.items(), Item::number, (a, b) -> alike(a.json(), b.json())),
                label);
    }

    private static State header(State state) {
        return new State(state.base(), state.environment(), List.of(), state.place());
    }

    /** The same text in a file. */
    private static boolean alike(JsonValue a, JsonValue b) {
        return a == b || a != null && b != null && PrefabFiles.inline(a).equals(PrefabFiles.inline(b));
    }

    /** @param before what the map says beside its objects, without them */
    private record Change(MapDocument document, State before, State after, ListChange<Item> items, String label)
            implements Edit {

        @Override
        public void apply() {
            document.show(new State(after.base(), after.environment(), items.apply(document.state().items()),
                    after.place()));
        }

        @Override
        public void revert() {
            document.show(new State(before.base(), before.environment(), items.revert(document.state().items()),
                    before.place()));
        }

        @Override
        public long bytes() {
            long out = 200;
            for (ListChange.At<Item> each : items.before()) {
                out += PrefabFiles.bytes(each.value().json());
            }
            for (ListChange.At<Item> each : items.after()) {
                out += PrefabFiles.bytes(each.value().json());
            }
            return out;
        }

        @Override
        public boolean changesNothing() {
            return items.isEmpty() && Objects.equals(before.base(), after.base())
                    && Objects.equals(before.environment(), after.environment())
                    && alike(before.place(), after.place());
        }
    }

    // ---- Overrides: "set" as components, for the Components panel (F3-056) ----

    /**
     * An object's {@code set} in the form of a prefab, {@code Transform} left out. With a prefab its components are all
     * there, and without values of their own where the map sets nothing.
     *
     * @param prefab the prefab's data, or null for an object that is none
     */
    static JsonValue components(Item item, JsonValue prefab) {
        return components(value(item.json(), "set"), "", prefab == null ? null : value(prefab, "components"));
    }

    /**
     * What a {@code set} says about one entity of a prefab (F3-105).
     *
     * @param path of the prefab's child, or an empty text for the root
     * @param own the entity's components in the prefab; null for an object that is none
     */
    static JsonValue components(JsonValue set, String path, JsonValue own) {
        JsonValue components = new JsonValue(JsonValue.ValueType.object);
        for (JsonValue c = own == null ? null : own.child; c != null; c = c.next) {
            if (!c.name.equals("Transform")) {
                components.addChild(c.name, new JsonValue(JsonValue.ValueType.object));
            }
        }
        for (JsonValue v = set == null || !set.isObject() ? null : set.child; v != null; v = v.next) {
            String key = keyOf(v.name, path);
            int dot = key == null ? -1 : key.indexOf('.');
            if (dot <= 0) {
                continue;
            }
            String component = key.substring(0, dot);
            JsonValue c = value(components, component);
            if (c == null) {
                c = new JsonValue(JsonValue.ValueType.object);
                components.addChild(component, c);
            }
            c.addChild(key.substring(dot + 1), PrefabDocument.copy(v));
        }
        return PrefabTree.form(components);
    }

    /** {@code Component.field} of a key for that entity; null for another's, and for its {@code Transform}. */
    private static String keyOf(String key, String path) {
        if (!PrefabTree.childOf(key).equals(path)) {
            return null;
        }
        String own = path.isEmpty() ? key : key.substring(path.length() + 1);
        return own.startsWith("Transform.") ? null : own;
    }

    /**
     * The object with the changed form of {@link #components}. Keys keep their place. A component without values cannot
     * be written in a map, so on an object without a prefab it gets its first field, at its default.
     */
    static Item withComponents(Item item, JsonValue changed, boolean prefab, Schema schema) {
        return item.with("set", withComponents(value(item.json(), "set"), "", changed, prefab, schema));
    }

    /** A {@code set} with the changed form of what it says about one entity; null when nothing is left in it. */
    static JsonValue withComponents(JsonValue old, String path, JsonValue changed, boolean prefab, Schema schema) {
        JsonValue components = value(changed, "components");
        String front = path.isEmpty() ? "" : path + ".";
        JsonValue set = new JsonValue(JsonValue.ValueType.object);
        for (JsonValue v = old == null || !old.isObject() ? null : old.child; v != null; v = v.next) {
            String key = keyOf(v.name, path);
            int dot = key == null ? -1 : key.indexOf('.');
            JsonValue kept = v;
            if (dot > 0) {
                JsonValue c = value(components, key.substring(0, dot));
                kept = c == null ? null : value(c, key.substring(dot + 1));
            }
            if (kept != null) {
                set.addChild(v.name, PrefabDocument.copy(kept));
            }
        }
        for (JsonValue c = components.child; c != null; c = c.next) {
            for (JsonValue f = c.child; f != null; f = f.next) {
                if (value(set, front + c.name + "." + f.name) == null) {
                    set.addChild(front + c.name + "." + f.name, PrefabDocument.copy(f));
                }
            }
            Schema.Field first = prefab || c.child != null ? null : firstField(schema.component(c.name));
            if (first != null) {
                set.addChild(c.name + "." + first.name(), PrefabDocument.copy(first.standard()));
            }
        }
        return set.child == null ? null : set;
    }

    /** The first field that has a default data can hold; null when a map cannot add the component. */
    static Schema.Field firstField(Schema.Component component) {
        if (component != null) {
            for (Schema.Field field : component.fields()) {
                if (!field.standard().isNull()) {
                    return field;
                }
            }
        }
        return null;
    }

    // ---- JSON helpers ----

    /** By exact name; {@code JsonValue.get} ignores upper and lower case. */
    static JsonValue value(JsonValue object, String name) {
        for (JsonValue v = object.child; v != null; v = v.next) {
            if (name.equals(v.name)) {
                return v;
            }
        }
        return null;
    }

    private static float part(JsonValue v, int index, float standard) {
        return v == null ? standard : v.isNumber() ? v.asFloat() : v.get(index).asFloat();
    }

    private static boolean threeNumbers(JsonValue v) {
        return v == null || v.isArray() && v.size == 3 && v.get(0).isNumber() && v.get(1).isNumber()
                && v.get(2).isNumber();
    }

    /** To 0.001, so that float noise does not get into files; never -0. */
    static float rounded(float value) {
        return Math.round(value * 1000f) / 1000f + 0f;
    }
}
