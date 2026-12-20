package dev.ember3d.scene3d;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reads a map's JSON (F3-057): placed objects over an optional glTF base. Collects problems, each naming its object;
 * creates no entities and does not change the JSON.
 *
 * <p>Version 2 (F3-090) adds an optional {@code "place"} header, the rules of a hand-made place set into generated
 * ground, which this class keeps as it is for {@code kit.procgen} to read; version 1 maps read as before.
 */
@PublicApi
public final class MapFile {

    /** The version maps are written with. */
    public static final int VERSION = 2;
    /** The oldest version still read. */
    public static final int OLDEST = 1;

    private static final String FILE_KEYS = "version, base, environment, objects, place (version 2)";
    private static final String OBJECT_KEYS =
            "name, position, rotation, scale, prefab, spawn, model, collider, set, properties";
    /** Keys of an object that game properties may not repeat, because {@link LevelNode#properties} has both. */
    private static final Set<String> OWN_KEYS = Set.of("prefab", "spawn", "model", "collider");

    /**
     * One placed object; at most one of prefab, spawn and model is not null.
     *
     * @param words values of the registry's level words (F3-062), by key
     * @param set {@code Component.field} values
     * @param properties what a glTF node's extras would be, as JSON text
     */
    @PublicApi
    public record MapObject(String name, String where, Vector3 position, Quaternion rotation, Vector3 scale, String prefab,
            String spawn, String model, String collider, Map<String, String> words, Map<String, Object> set,
            String properties) {
    }

    private final String base;
    private final String environment;
    private final List<MapObject> objects;
    private final int version;
    private final JsonValue place;

    private MapFile(String base, String environment, List<MapObject> objects, int version, JsonValue place) {
        this.base = base;
        this.environment = environment;
        this.objects = objects;
        this.version = version;
        this.place = place;
    }

    /** The model asset below the objects, or null for none. */
    public String base() {
        return base;
    }

    /** The asset ID of the environment (F3-072), or null for none. */
    public String environment() {
        return environment;
    }

    /** The objects that can be placed, in file order. */
    public List<MapObject> objects() {
        return objects;
    }

    /** The version the file was written with: 1 or 2. */
    public int version() {
        return version;
    }

    /** The {@code "place"} header as written (F3-090), or null when the map is no place; not to be changed. */
    public JsonValue place() {
        return place;
    }

    /**
     * Reads a map for tools and kits, with every key of an object that is not its own taken for a level word: what
     * cannot be used is left out and added to {@code problems}.
     *
     * @throws LevelException if this is not a map, or one of another version
     */
    public static MapFile read(String id, JsonValue root, List<String> problems) {
        return read(id, root, null, problems);
    }

    /**
     * Reads a map; what cannot be used is left out and added to {@code problems}.
     *
     * @param words the keys of the registry's level words (F3-062), or null when the caller does not know them: then
     *     an unknown key with text is taken for one, and the level loader reports it if it is none
     * @throws LevelException if this is not a map, or one of another version
     */
    static MapFile read(String id, JsonValue root, Set<String> words, List<String> problems) {
        JsonValue version = null;
        JsonValue base = null;
        JsonValue environment = null;
        JsonValue objects = null;
        JsonValue place = null;
        for (JsonValue v = root != null && root.isObject() ? root.child : null; v != null; v = v.next) {
            switch (v.name) {
                case "version" -> version = v;
                case "base" -> base = v;
                case "environment" -> environment = v;
                case "objects" -> objects = v;
                case "place" -> place = v;
                default -> problems.add(id + ": unknown key \"" + v.name + "\" (known: " + FILE_KEYS + ")");
            }
        }
        List<String> unusable = new ArrayList<>();
        if (objects == null || !objects.isArray()) {
            unusable.add(id + ": \"objects\" is required (a list)");
        }
        if (version == null || !version.isLong()) {
            unusable.add(id + ": \"version\" is required (a whole number; current is " + VERSION + ")");
        } else if (version.asLong() < OLDEST || version.asLong() > VERSION) {
            unusable.add(id + ": version " + version.asLong() + " is not supported (current is " + VERSION + ")");
        } else if (place != null && version.asLong() < 2) {
            problems.add(id + ": \"place\" needs version 2 (the file says " + version.asLong() + "); it is left out");
            place = null;
        }
        if (place != null && !place.isObject()) {
            problems.add(id + ": \"place\" must be an object ({ \"ground\": ..., ... }); it is left out");
            place = null;
        }
        if (!unusable.isEmpty()) {
            throw new LevelException("'" + id + "' is not a map this engine can load", unusable);
        }
        List<MapObject> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int index = 0;
        for (JsonValue v = objects.child; v != null; v = v.next, index++) {
            MapObject object = object(id, index, v, names, words, problems);
            if (object != null) {
                out.add(object);
            }
        }
        return new MapFile(base == null ? null : text(base, id, problems),
                environment == null ? null : text(environment, id, problems), out, version.asInt(), place);
    }

    /** Reads one object, or returns null when it has no usable name, pose or kind. */
    private static MapObject object(String id, int index, JsonValue json, Set<String> names, Set<String> known,
            List<String> problems) {
        String where = id + ", object " + (index + 1);
        if (!json.isObject()) {
            problems.add(where + ": must be an object ({ \"name\": ..., ... })");
            return null;
        }
        String name = null;
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (v.name.equals("name") && v.isString() && !v.asString().isBlank()) {
                name = v.asString();
            }
        }
        if (name == null) {
            problems.add(where + ": \"name\" is required");
            return null;
        }
        where = id + ", object \"" + name + "\"";
        if (!names.add(name)) {
            problems.add(where + ": another object has the same name");
            return null;
        }
        Vector3 position = new Vector3();
        Quaternion rotation = new Quaternion();
        Vector3 scale = new Vector3(1f, 1f, 1f);
        Map<String, String> kinds = new LinkedHashMap<>();
        String collider = null;
        Map<String, String> words = new LinkedHashMap<>();
        Map<String, Object> set = new LinkedHashMap<>();
        Map<String, JsonValue> properties = new LinkedHashMap<>();
        boolean usable = true;
        for (JsonValue v = json.child; v != null; v = v.next) {
            switch (v.name) {
                case "name" -> { }
                case "position" -> usable &= numbers(v, position, "[x, y, z]", where, problems);
                case "rotation" -> {
                    Vector3 angles = new Vector3();
                    usable &= numbers(v, angles, "[yaw, pitch, roll]", where, problems);
                    rotation.setEulerAngles(angles.x, angles.y, angles.z);
                }
                case "scale" -> usable &= scale(v, scale, where, problems);
                case "prefab", "spawn", "model" -> {
                    String kind = text(v, where, problems);
                    usable &= kind != null;
                    kinds.put(v.name, kind);
                }
                case "collider" -> collider = text(v, where, problems);
                case "set" -> {
                    if (isObject(v, where, problems)) {
                        for (JsonValue f = v.child; f != null; f = f.next) {
                            set.put(f.name, f);
                        }
                    }
                }
                case "properties" -> {
                    if (isObject(v, where, problems)) {
                        properties(v, properties, known, where, problems);
                    }
                }
                default -> {
                    if (known == null ? v.isString() : known.contains(v.name)) {
                        String word = text(v, where, problems);
                        if (word != null) {
                            words.put(v.name, word);
                        }
                    } else {
                        problems.add(where + ": unknown key \"" + v.name + "\" (known: " + OBJECT_KEYS
                                + (known == null || known.isEmpty() ? "" : ", " + String.join(", ", known)) + ")");
                    }
                }
            }
        }
        if (kinds.size() > 1) {
            List<String> both = new ArrayList<>(kinds.keySet());
            problems.add(where + ": has both \"" + both.get(0) + "\" and \"" + both.get(1) + "\"; use one");
            usable = false;
        }
        if (kinds.containsKey("prefab")) {
            if (collider != null) {
                problems.add(where + ": \"collider\" is not used with \"prefab\"; set Collider fields instead");
                collider = null;
            }
            for (String key : words.keySet()) {
                problems.add(where + ": \"" + key + "\" is not used with \"prefab\"; "
                        + "set its component's fields instead");
            }
            words.clear();
            for (String key : set.keySet()) {   // code may shorten an override's key, data may not
                if (key.indexOf('.') <= 0) {
                    problems.add(where + ": \"" + key + "\": write Component.field");
                    usable = false;
                }
            }
        }
        if (!usable) {
            return null;
        }
        return new MapObject(name, where, position, rotation, scale, kinds.get("prefab"), kinds.get("spawn"),
                kinds.get("model"), collider, words, set, flat(kinds, collider, words, set, properties));
    }

    /** The object's properties as the extras of a glTF node would hold them, for {@link LevelNode#properties}. */
    private static String flat(Map<String, String> kinds, String collider, Map<String, String> words,
            Map<String, Object> set, Map<String, JsonValue> properties) {
        List<String> out = new ArrayList<>();
        for (String kind : new String[] {"prefab", "spawn"}) {
            if (kinds.get(kind) != null) {
                out.add(pair(kind, new JsonValue(kinds.get(kind))));
            }
        }
        if (collider != null) {
            out.add(pair("collider", new JsonValue(collider)));
        }
        words.forEach((key, value) -> out.add(pair(key, new JsonValue(value))));
        set.forEach((key, value) -> out.add(pair(key, (JsonValue) value)));
        properties.forEach((key, value) -> out.add(pair(key, value)));
        return "{" + String.join(",", out) + "}";
    }

    private static String pair(String key, JsonValue value) {
        JsonWriter.OutputType json = JsonWriter.OutputType.json;
        return json.quoteValue(key) + ":" + (value.isString() ? json.quoteValue(value.asString()) : value.toJson(json));
    }

    private static void properties(JsonValue json, Map<String, JsonValue> out, Set<String> words, String where,
            List<String> problems) {
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (OWN_KEYS.contains(v.name) || words != null && words.contains(v.name)) {
                problems.add(where + ": \"" + v.name + "\" in \"properties\" belongs to the object itself");
            } else if (v.name.indexOf('.') > 0 && Character.isUpperCase(v.name.charAt(0))) {
                problems.add(where + ": \"" + v.name + "\" in \"properties\" belongs in \"set\"");
            } else {
                out.put(v.name, v);
            }
        }
    }

    private static boolean isObject(JsonValue v, String where, List<String> problems) {
        if (!v.isObject()) {
            problems.add(where + ": \"" + v.name + "\" must be an object ({ ... })");
        }
        return v.isObject();
    }

    private static String text(JsonValue v, String where, List<String> problems) {
        if (v.isString() && !v.asString().isBlank()) {
            return v.asString();
        }
        problems.add(where + ": \"" + v.name + "\" must be text");
        return null;
    }

    private static boolean numbers(JsonValue v, Vector3 out, String form, String where, List<String> problems) {
        if (v.isArray() && v.size == 3 && v.get(0).isNumber() && v.get(1).isNumber() && v.get(2).isNumber()) {
            out.set(v.getFloat(0), v.getFloat(1), v.getFloat(2));
            return true;
        }
        problems.add(where + ": \"" + v.name + "\" must be " + form);
        return false;
    }

    private static boolean scale(JsonValue v, Vector3 out, String where, List<String> problems) {
        if (v.isNumber()) {
            out.set(v.asFloat(), v.asFloat(), v.asFloat());
        } else if (!numbers(v, out, "[x, y, z] or one number", where, problems)) {
            return false;
        }
        if (out.x > 0f && out.y > 0f && out.z > 0f) {
            return true;
        }
        problems.add(where + ": \"scale\" must be above 0");
        return false;
    }
}
