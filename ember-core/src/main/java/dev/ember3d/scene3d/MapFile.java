package dev.ember3d.scene3d;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.core.PublicApi;
import dev.ember3d.shapes.LevelShape;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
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
 *
 * <p>Version 3 (F3-104) lets an object name a {@code "parent"}, another object of the map: its pose is then relative to
 * the parent's. {@link #objects()} has the poses as written, {@link #placed()} and {@link #worldPose} where they are.
 *
 * <p>Version 4 (F3-109) adds {@code "tiles"}, the tile maps of the map: {@code { "name": "house", "map":
 * "tilemap.house", "position": [0, 0, 0], "rotation": 90 }}, all but {@code map} optional, turned in degrees about +Y.
 *
 * <p>Version 5 (F3-113) adds {@code "terrain"}, the map's landscape: {@code { "map": "terrain.hills", "position":
 * [0, 0, 0] }}, its middle; the position is optional.
 *
 * <p>Version 6 (F3-170) adds the object's kind {@code "shape"}, a {@link LevelShape}: {@code { "name": "step", "shape":
 * { "kind": "box", "size": [4, 1, 2] } }}, solid without another word. With it, {@code "collider": "none"} makes it air
 * and {@code "seen": false} an invisible wall.
 */
@PublicApi
public final class MapFile {

    /** The version maps are written with. */
    public static final int VERSION = 6;
    /** The oldest version still read. */
    public static final int OLDEST = 1;

    private static final String FILE_KEYS = "version, base, environment, objects, "
            + "place (version 2), tiles (version 4), "
            + "terrain (version 5)";
    private static final String TILE_KEYS = "name, map, position, rotation";
    private static final String OBJECT_KEYS =
            "name, position, rotation, scale, prefab, spawn, model, shape, seen, collider, set, properties, parent, attached";
    /** Keys of an object that game properties may not repeat, because {@link LevelNode#properties} has both. */
    private static final Set<String> OWN_KEYS = Set.of("prefab", "spawn", "model", "collider", "shape", "seen");

    /**
     * The map's terrain (F3-113).
     *
     * @param where the file and place for messages
     * @param map the asset ID of the terrain's settings
     * @param position its middle
     */
    @PublicApi
    public record Land(String where, String map, Vector3 position) {
    }

    /**
     * One placed tile map (F3-109).
     *
     * @param name its own name in the map; the asset ID when it has none
     * @param where for messages
     * @param map the asset ID of the tile map file
     * @param rotation degrees about +Y
     */
    @PublicApi
    public record Tiles(String name, String where, String map, Vector3 position, float rotation) {

        /** Where its cell (0, 0) begins, in the map. */
        public Matrix4 pose() {
            return new Matrix4(position, new Quaternion(Vector3.Y, rotation), new Vector3(1f, 1f, 1f));
        }
    }

    /**
     * One placed object; at most one of prefab, spawn, model and shape is not null.
     *
     * <p>Position, rotation and scale are relative to the parent, if there is one ({@link MapFile#worldPose}).
     *
     * @param words values of the registry's level words (F3-062), by key
     * @param set {@code Component.field} values
     * @param properties what a glTF node's extras would be, as JSON text
     * @param parent the name of another object of the map (F3-104), or null
     * @param attached whether the entity becomes a child of the parent's, so that it rides along in the game
     * @param shape a simple solid (F3-170), or null
     * @param seen whether the shape is drawn
     */
    @PublicApi
    public record MapObject(String name, String where, Vector3 position, Quaternion rotation, Vector3 scale, String prefab,
            String spawn, String model, String collider, Map<String, String> words, Map<String, Object> set,
            String properties, String parent, boolean attached, LevelShape shape, boolean seen) {
    }

    /** Columns of a matrix this far from square stand for a skewed object, which no transform can hold. */
    private static final float SKEW = 1e-3f;

    private final String base;
    private final String environment;
    private final List<MapObject> objects;
    private final int version;
    private final JsonValue place;
    private final List<Tiles> tiles;
    private final Land terrain;
    /** Where the objects that have a parent are in the map, by name. */
    private final Map<String, Matrix4> poses;
    private List<MapObject> placed;

    private MapFile(String base, String environment, List<MapObject> objects, int version, JsonValue place,
            List<Tiles> tiles, Land terrain, Map<String, Matrix4> poses) {
        this.base = base;
        this.environment = environment;
        this.objects = objects;
        this.version = version;
        this.place = place;
        this.tiles = tiles;
        this.terrain = terrain;
        this.poses = poses;
    }

    /** The model asset below the objects, or null for none. */
    public String base() {
        return base;
    }

    /** The asset ID of the environment (F3-072), or null for none. */
    public String environment() {
        return environment;
    }

    /** The objects that can be placed, in file order, with their poses as written: relative to a parent, if any. */
    public List<MapObject> objects() {
        return objects;
    }

    /**
     * The objects in file order with their poses in the map, whatever parents they have (F3-104): what tools and kits
     * that look at positions want.
     */
    public List<MapObject> placed() {
        if (placed == null) {
            if (poses.isEmpty()) {
                placed = objects;
            } else {
                List<MapObject> out = new ArrayList<>(objects.size());
                for (MapObject o : objects) {
                    out.add(poses.containsKey(o.name()) ? inMap(o) : o);
                }
                placed = out;
            }
        }
        return placed;
    }

    private MapObject inMap(MapObject o) {
        Matrix4 pose = poses.get(o.name());
        Vector3 scale = LevelLoader.scaleOf(pose, new Vector3());
        return new MapObject(o.name(), o.where(), pose.getTranslation(new Vector3()),
                LevelLoader.rotationOf(pose, scale, new Quaternion()), scale, o.prefab(), o.spawn(), o.model(),
                o.collider(), o.words(), o.set(), o.properties(), o.parent(), o.attached(), o.shape(), o.seen());
    }

    /** Where an object of this map is in the map, its parents' poses included (F3-104); returns {@code out}. */
    public Matrix4 worldPose(MapObject object, Matrix4 out) {
        Matrix4 pose = poses.get(object.name());
        return pose != null ? out.set(pose) : out.set(object.position(), object.rotation(), object.scale());
    }

    /** The version the file was written with: 1 to 6. */
    public int version() {
        return version;
    }

    /** The terrain of the map (F3-113), or null. */
    public Land terrain() {
        return terrain;
    }

    /** The tile maps placed in the map (F3-109), in file order. */
    public List<Tiles> tiles() {
        return tiles;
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
        JsonValue tiles = null;
        JsonValue terrain = null;
        for (JsonValue v = root != null && root.isObject() ? root.child : null; v != null; v = v.next) {
            switch (v.name) {
                case "version" -> version = v;
                case "base" -> base = v;
                case "environment" -> environment = v;
                case "objects" -> objects = v;
                case "place" -> place = v;
                case "tiles" -> tiles = v;
                case "terrain" -> terrain = v;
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
        List<Tiles> tileMaps = new ArrayList<>();
        if (tiles != null && version.asLong() < 4) {
            problems.add(id + ": \"tiles\" needs version 4 (the file says " + version.asLong() + "); it is left out");
        } else if (tiles != null) {
            tileMaps = tiles(id, tiles, problems);
        }
        Land land = null;
        if (terrain != null && version.asLong() < 5) {
            problems.add(id + ": \"terrain\" needs version 5 (the file says " + version.asLong() + "); it is left "
                    + "out");
        } else if (terrain != null) {
            land = land(id + ", terrain", terrain, problems);
        }
        List<MapObject> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        int index = 0;
        for (JsonValue v = objects.child; v != null; v = v.next, index++) {
            MapObject object = object(id, index, v, names, words, version.asInt(), problems);
            if (object != null) {
                out.add(object);
            }
        }
        Map<String, Matrix4> poses = new HashMap<>();
        out = placeable(out, names, poses, problems);
        return new MapFile(base == null ? null : text(base, id, problems),
                environment == null ? null : text(environment, id, problems), out, version.asInt(), place,
                List.copyOf(tileMaps), land, poses);
    }

    private static Land land(String where, JsonValue json, List<String> problems) {
        String map = null;
        Vector3 position = new Vector3();
        for (JsonValue v = json.isObject() ? json.child : null; v != null; v = v.next) {
            switch (v.name) {
                case "map" -> map = v.isString() ? v.asString() : null;
                case "position" -> {
                    boolean good = v.isArray() && v.size == 3;
                    for (JsonValue n = good ? v.child : null; n != null; n = n.next) {
                        good &= n.isNumber() && Float.isFinite(n.asFloat());
                    }
                    if (good) {
                        position.set(v.getFloat(0), v.getFloat(1), v.getFloat(2));
                    } else {
                        problems.add(where + ": \"position\" must be a list of 3 numbers");
                    }
                }
                default -> problems.add(where + ": unknown key \"" + v.name + "\" (known: map, position)");
            }
        }
        if (map == null) {
            problems.add(where + ": must be { \"map\": \"terrain.hills\" }, the ID of a terrain's settings");
            return null;
        }
        return new Land(where, map, position);
    }

    private static List<Tiles> tiles(String id, JsonValue json, List<String> problems) {
        List<Tiles> out = new ArrayList<>();
        if (!json.isArray()) {
            problems.add(id + ": \"tiles\" must be a list; it is left out");
            return out;
        }
        Set<String> names = new HashSet<>();
        int number = 1;
        for (JsonValue v = json.child; v != null; v = v.next, number++) {
            String where = id + ", tiles " + number;
            int before = problems.size();
            String name = null;
            String map = null;
            Vector3 position = new Vector3();
            float rotation = 0f;
            if (!v.isObject()) {
                problems.add(where + ": must be an object ({ \"map\": ... })");
            }
            for (JsonValue k = v.isObject() ? v.child : null; k != null; k = k.next) {
                switch (k.name) {
                    case "name" -> name = text(k, where, problems);
                    case "map" -> map = text(k, where, problems);
                    case "position" -> {
                        if (k.isArray() && k.size == 3 && k.get(0).isNumber() && k.get(1).isNumber()
                                && k.get(2).isNumber()) {
                            position.set(k.getFloat(0), k.getFloat(1), k.getFloat(2));
                        } else {
                            problems.add(where + ": \"position\" must be [x, y, z]");
                        }
                    }
                    case "rotation" -> {
                        if (k.isNumber()) {
                            rotation = k.asFloat();
                        } else {
                            problems.add(where + ": \"rotation\" must be a number of degrees");
                        }
                    }
                    default -> problems.add(where + ": unknown key \"" + k.name + "\" (known: " + TILE_KEYS + ")");
                }
            }
            if (problems.size() > before) {
                continue;
            }
            name = name == null ? map : name;
            if (map == null) {
                problems.add(where + ": names no \"map\"");
            } else if (!names.add(name)) {
                problems.add(where + ": other tiles are called \"" + name + "\"; give each a \"name\"");
            } else {
                out.add(new Tiles(name, where, map, position, rotation));
            }
        }
        return out;
    }

    /**
     * Works out where the objects with parents are; each object once, however deep it is.
     *
     * @param names all that the file has, also of objects that are left out
     * @param poses gets the poses of those with a parent
     * @return the objects without those that have no place, each with a problem
     */
    private static List<MapObject> placeable(List<MapObject> objects, Set<String> names, Map<String, Matrix4> poses,
            List<String> problems) {
        Map<String, MapObject> byName = new HashMap<>();
        boolean any = false;
        for (MapObject object : objects) {
            byName.put(object.name(), object);
            any |= object.parent() != null;
        }
        if (!any) {
            return objects;
        }
        Set<String> gone = new HashSet<>();
        Deque<MapObject> way = new ArrayDeque<>();   // from an object up to the first whose place is known
        Set<String> onWay = new HashSet<>();
        Matrix4 own = new Matrix4();
        for (MapObject object : objects) {
            MapObject at = object;
            while (at != null && at.parent() != null && !poses.containsKey(at.name()) && !gone.contains(at.name())) {
                if (!onWay.add(at.name())) {
                    problems.add(at.where() + ": is its own parent, over \"" + at.parent() + "\"");
                    gone.add(at.name());
                    break;
                }
                way.push(at);
                MapObject parent = byName.get(at.parent());
                if (parent == null) {
                    problems.add(at.where() + (names.contains(at.parent())
                            ? ": its parent \"" + at.parent() + "\" cannot be used"
                            : ": the map has no object \"" + at.parent() + "\" to be its parent"));
                    gone.add(at.name());
                }
                at = parent;
            }
            while (!way.isEmpty()) {
                MapObject next = way.pop();
                if (gone.contains(next.name())) {
                    continue;
                }
                if (gone.contains(next.parent())) {
                    problems.add(next.where() + ": its parent \"" + next.parent() + "\" cannot be used");
                    gone.add(next.name());
                    continue;
                }
                MapObject parent = byName.get(next.parent());
                Matrix4 above = poses.get(parent.name());
                Matrix4 pose = above != null ? new Matrix4(above)
                        : new Matrix4(parent.position(), parent.rotation(), parent.scale());
                pose.mul(own.set(next.position(), next.rotation(), next.scale()));
                if (isSkewed(pose)) {
                    problems.add(next.where() + ": is turned below an uneven scale, which would skew it; "
                            + "scale the objects above it evenly");
                    gone.add(next.name());
                } else {
                    poses.put(next.name(), pose);
                }
            }
            onWay.clear();
        }
        List<MapObject> out = new ArrayList<>(objects);
        out.removeIf(object -> gone.contains(object.name()));
        return out;
    }

    /** Whether the axes of a pose are not at right angles. */
    private static boolean isSkewed(Matrix4 pose) {
        float[] v = pose.val;
        return isSkewed(v[Matrix4.M00], v[Matrix4.M10], v[Matrix4.M20], v[Matrix4.M01], v[Matrix4.M11], v[Matrix4.M21])
                || isSkewed(v[Matrix4.M01], v[Matrix4.M11], v[Matrix4.M21], v[Matrix4.M02], v[Matrix4.M12],
                        v[Matrix4.M22])
                || isSkewed(v[Matrix4.M02], v[Matrix4.M12], v[Matrix4.M22], v[Matrix4.M00], v[Matrix4.M10],
                        v[Matrix4.M20]);
    }

    private static boolean isSkewed(float ax, float ay, float az, float bx, float by, float bz) {
        float dot = ax * bx + ay * by + az * bz;
        return dot * dot > SKEW * SKEW * (ax * ax + ay * ay + az * az) * (bx * bx + by * by + bz * bz);
    }

    /** Reads one object, or returns null when it has no usable name, pose or kind. */
    private static MapObject object(String id, int index, JsonValue json, Set<String> names, Set<String> known,
            int version, List<String> problems) {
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
        String parent = null;
        boolean attached = false;
        LevelShape shape = null;
        boolean seen = true;
        Map<String, String> words = new LinkedHashMap<>();
        Map<String, Object> set = new LinkedHashMap<>();
        Map<String, JsonValue> properties = new LinkedHashMap<>();
        boolean usable = true;
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (version < 3 && (v.name.equals("parent") || v.name.equals("attached"))) {
                problems.add(where + ": \"" + v.name + "\" needs version 3 (the file says " + version
                        + "); it is left out");
                continue;
            }
            switch (v.name) {
                case "name" -> { }
                case "parent" -> {
                    parent = text(v, where, problems);
                    usable &= parent != null;
                }
                case "attached" -> {
                    if (v.isBoolean()) {
                        attached = v.asBoolean();
                    } else {
                        problems.add(where + ": \"attached\" must be true or false");
                    }
                }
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
                case "shape" -> {
                    kinds.put(v.name, "");
                    if (version < 6) {
                        problems.add(where + ": \"shape\" needs version 6 (the file says " + version + ")");
                    } else {
                        shape = LevelShape.read(v, where, problems);
                    }
                    usable &= shape != null;
                }
                case "seen" -> {
                    if (v.isBoolean() && json.has("shape")) {
                        seen = v.asBoolean();
                    } else {
                        problems.add(where + ": \"seen\" is for a \"shape\", true or false");
                    }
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
        if (attached && parent == null) {
            problems.add(where + ": \"attached\" needs a \"parent\"");
            attached = false;
        }
        return new MapObject(name, where, position, rotation, scale, kinds.get("prefab"), kinds.get("spawn"),
                kinds.get("model"), collider, words, set, flat(kinds, collider, words, set, properties),
                parent, attached, shape, seen);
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
