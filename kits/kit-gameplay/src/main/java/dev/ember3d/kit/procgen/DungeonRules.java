package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Rules of a dungeon (F3-111), read from {@code dungeons/<name>.dungeon.json}:
 *
 * <pre>{@code { "version": 1, "size": [48, 48], "storeys": 2, "rooms": [12, 16], "roomSize": [4, 8],
 *   "corridor": 2, "border": 2, "loops": 0.2, "stairs": { "count": [1, 2], "length": 2 },
 *   "fill": "normal",
 *   "roles": [
 *     { "role": "start", "place": "start" },
 *     { "role": "boss", "place": "far", "size": [7, 9], "lock": "key.boss" },
 *     { "role": "treasure", "place": "aside", "count": [1, 2] } ],
 *   "modules": ["map.vault"], "moduleShare": 0.25,
 *   "contents": { "normal": [ { "prefab": "prefab.guard", "count": [0, 1], "every": 20, "at": "any" } ] },
 *   "tiles": { "set": "tileset.stone", "floor": "floor", "wall": "wall" },
 *   "prefabs": { "locked": "prefab.gate", "key": "prefab.key" } }}</pre>
 *
 * A dungeon drawn in the editor has a {@code "layout"} too, which {@link DungeonFile} reads. All sizes are in cells of
 * the tile set. Only {@code size}, {@code rooms}, {@code roles} with a start, and {@code tiles} are required.
 * Immutable. {@link #parse} reports every problem at once.
 */
@PublicApi
public final class DungeonRules {

    /** The rules format's version (not the generator's {@link DungeonGenerator#VERSION}). */
    public static final int FORMAT = 1;
    public static final int MAX_SIZE = 256;
    public static final int MAX_STOREYS = 8;
    /** The smallest room; a door needs a wall that is no corner. */
    public static final int MIN_ROOM = 3;
    public static final int MAX_CORRIDOR = 4;

    /** Where the rooms of a role are. */
    public enum Place {
        /** Where the player begins: one room. */
        START,
        /** As far from the start as there is one; the way to the first of these is the main way. */
        FAR,
        /** Off the main way. */
        ASIDE,
        /** As near to the start as there is one. */
        NEAR,
        /** Anywhere. */
        ANY
    }

    /** Where in a room something stands. */
    public enum Spot {
        ANY,
        /** Along the walls, facing the room. */
        WALL,
        /** As near to the middle as there is place. */
        MIDDLE
    }

    /** A least and a greatest number, both included. */
    public record Range(int min, int max) {
        boolean has(int value) {
            return value >= min && value <= max;
        }
    }

    /**
     * Rooms with a purpose.
     *
     * @param size   the length of both sides, or null for any room
     * @param storey the only storey they may be on, or -1
     * @param lock   the tag of the key that opens their doors, or null
     */
    public record Role(String role, Place place, Range count, Range size, int storey, String lock) {
    }

    /**
     * Something that rooms of a role hold.
     *
     * @param prefabs one of them is taken each time; empty with {@code loot}
     * @param loot    the table a {@link LootRoller} is asked for, or null
     * @param count   how many at least and at most
     * @param every   one more for each so many cells of the room; 0 for none
     * @param chance  of each being there, in thousandths
     */
    public record Content(List<String> prefabs, String loot, Range count, int every, int chance, Spot at) {
    }

    /** The tile set's groups and pieces that a dungeon is built of. */
    public record Tiles(String set, String floor, String corridor, String wall, String door, String locked,
            String stairs, String stairsPiece) {
    }

    private static final Set<String> KEYS = Set.of("version", "size", "storeys", "rooms", "roomSize", "corridor",
            "border", "loops", "stairs", "fill", "roles", "modules", "moduleShare", "contents", "tiles", "prefabs",
                    "layout", "editor");

    private final String source;
    private final List<String> problems;

    private int width;
    private int depth;
    private int storeys;
    private Range rooms;
    private Range roomSize;
    private int corridor;
    private int border;
    private int loops;
    private Range stairs;
    private int stairsLength;
    private String fill;
    private final List<Role> roles = new ArrayList<>();
    private final List<String> modules = new ArrayList<>();
    private int moduleShare;
    private final Map<String, List<Content>> contents = new LinkedHashMap<>();
    private Tiles tiles;
    private String door;
    private String locked;
    private String key;

    private DungeonRules(String source, List<String> problems) {
        this.source = source;
        this.problems = problems;
    }

    /**
     * Reads rules from JSON.
     *
     * @param source names them in messages (the asset ID)
     * @throws ProcgenException with every problem
     */
    public static DungeonRules parse(JsonValue json, String source) {
        List<String> problems = new ArrayList<>();
        DungeonRules rules = new DungeonRules(source, problems);
        if (json == null || !json.isObject()) {
            problems.add(source + ": not a JSON object");
        } else {
            rules.read(json);
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Dungeon rules '" + source + "' are invalid", problems);
        }
        return rules;
    }

    private void read(JsonValue json) {
        keys(json, KEYS, source);
        JsonValue version = json.get("version");
        if (version == null || !version.isLong() || version.asInt() != FORMAT) {
            problems.add(source + ": \"version\" must be " + FORMAT);
        }
        JsonValue size = json.get("size");
        if (size == null || !size.isArray() || size.size != 2 || !size.get(0).isLong() || !size.get(1).isLong()) {
            problems.add(source + ": \"size\" must be [width, depth] in cells");
        } else {
            width = within("size", size.get(0).asInt(), 8, MAX_SIZE);
            depth = within("size", size.get(1).asInt(), 8, MAX_SIZE);
        }
        storeys = within("storeys", whole(json, "storeys", 1, source), 1, MAX_STOREYS);
        rooms = range(json, "rooms", null, 1, 1000, source);
        roomSize = range(json, "roomSize", new Range(4, 8), MIN_ROOM, 64, source);
        corridor = within("corridor", whole(json, "corridor", 2, source), 1, MAX_CORRIDOR);
        border = whole(json, "border", corridor, source);
        if (border < corridor) {
            problems.add(source + ": \"border\" must be at least \"corridor\" (" + corridor
                    + "), so that a corridor fits between two rooms");
        }
        loops = share(json, "loops", 150, source);
        JsonValue st = json.get("stairs");
        stairs = new Range(1, 1);
        stairsLength = 2;
        if (st != null && object(st, "\"stairs\"", source)) {
            keys(st, Set.of("count", "length"), source + ", stairs");
            stairs = range(st, "count", stairs, 1, 16, source + ", stairs");
            stairsLength = within("stairs.length", whole(st, "length", 2, source + ", stairs"), 1, 16);
        }
        fill = text(json, "fill", "normal", source);
        readRoles(json.get("roles"));
        for (JsonValue m : list(json, "modules", source)) {
            if (!m.isString() || m.asString().isBlank()) {
                problems.add(source + ": \"modules\" must be asset IDs of rooms");
            } else if (modules.contains(m.asString())) {
                problems.add(source + ": module \"" + m.asString() + "\" is listed twice");
            } else {
                modules.add(m.asString());
            }
        }
        moduleShare = share(json, "moduleShare", 250, source);
        readContents(json.get("contents"));
        readTiles(json.get("tiles"));
        JsonValue pf = json.get("prefabs");
        if (pf != null && object(pf, "\"prefabs\"", source)) {
            keys(pf, Set.of("door", "locked", "key"), source + ", prefabs");
            door = text(pf, "door", null, source + ", prefabs");
            locked = text(pf, "locked", door, source + ", prefabs");
            key = text(pf, "key", null, source + ", prefabs");
        }
    }

    private void readRoles(JsonValue json) {
        if (json == null || !json.isArray()) {
            problems.add(source + ": \"roles\" must be a list with at least the start: { \"role\": \"start\", "
                    + "\"place\": \"start\" }");
            return;
        }
        int number = 1;
        int starts = 0;
        int most = 0;
        Set<String> names = new HashSet<>();
        for (JsonValue v = json.child; v != null; v = v.next, number++) {
            String where = source + ", role " + number;
            if (!object(v, "each role", where)) {
                continue;
            }
            keys(v, Set.of("role", "place", "count", "size", "storey", "lock"), where);
            String name = text(v, "role", null, where);
            if (name == null) {
                problems.add(where + ": \"role\" is required");
                continue;
            }
            where = source + ", role \"" + name + "\"";
            if (!names.add(name) || name.equals(fill)) {
                problems.add(where + ": " + (name.equals(fill) ? "is the \"fill\" role, which needs no entry"
                        : "is there twice; give it a \"count\""));
            }
            Place place = word(v, "place", Place.ANY, Place.values(), where);
            Range count = range(v, "count", new Range(1, 1), 0, 100, where);
            Range size = v.has("size") ? range(v, "size", null, MIN_ROOM, 64, where) : null;
            int storey = whole(v, "storey", -1, where);
            if (v.has("storey") && (storey < 0 || storey >= storeys)) {
                problems.add(where + ": \"storey\" must be 0 to " + (storeys - 1) + " (was " + storey + ")");
            }
            String lock = text(v, "lock", null, where);
            if (place == Place.START) {
                starts++;
                if (count.min != 1 || count.max != 1) {
                    problems.add(where + ": the start is one room, without a \"count\"");
                }
                if (lock != null) {
                    problems.add(where + ": the start cannot be locked");
                }
            }
            most += count.max;
            roles.add(new Role(name, place, count, size, storey, lock));
        }
        if (starts != 1) {
            problems.add(source + ": one role must have \"place\": \"start\" (there are " + starts + ")");
        }
        if (rooms != null && rooms.min < most) {
            problems.add(source + ": \"rooms\" must be at least " + most + ", as many as its roles may ask for");
        }
    }

    private void readContents(JsonValue json) {
        if (json == null || !object(json, "\"contents\"", source)) {
            return;
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            String where = source + ", contents of \"" + v.name + "\"";
            boolean known = v.name.equals(fill);
            for (Role role : roles) {
                known |= role.role.equals(v.name);
            }
            if (!known) {
                problems.add(where + ": no role has this name");
            }
            if (!v.isArray()) {
                problems.add(where + ": must be a list");
                continue;
            }
            List<Content> out = new ArrayList<>();
            int number = 1;
            for (JsonValue c = v.child; c != null; c = c.next) {
                String at = where + ", " + number++;
                if (!object(c, "each entry", at)) {
                    continue;
                }
                keys(c, Set.of("prefab", "loot", "count", "every", "chance", "at"), at);
                List<String> prefabs = new ArrayList<>();
                JsonValue p = c.get("prefab");
                if (p != null && p.isArray()) {
                    for (JsonValue each = p.child; each != null; each = each.next) {
                        prefabs.add(each.isString() ? each.asString() : "");
                    }
                } else if (p != null) {
                    prefabs.add(p.isString() ? p.asString() : "");
                }
                String loot = text(c, "loot", null, at);
                if (prefabs.contains("") || prefabs.isEmpty() == (loot == null)) {
                    problems.add(at + ": needs a \"prefab\" (an ID or a list of them) or a \"loot\" table");
                }
                out.add(new Content(List.copyOf(prefabs), loot, range(c, "count", new Range(1, 1), 0, 1000, at),
                        Math.max(0, whole(c, "every", 0, at)), share(c, "chance", 1000, at),
                        word(c, "at", Spot.ANY, Spot.values(), at)));
            }
            contents.put(v.name, List.copyOf(out));
        }
    }

    private void readTiles(JsonValue json) {
        if (json == null || !json.isObject()) {
            problems.add(source + ": \"tiles\" must name the tile \"set\" and its groups");
            return;
        }
        String where = source + ", tiles";
        keys(json, Set.of("set", "floor", "corridor", "wall", "door", "locked", "stairs", "stairsPiece"), where);
        String set = text(json, "set", null, where);
        if (set == null) {
            problems.add(where + ": \"set\" is required, the tile set's asset ID");
        }
        String floor = text(json, "floor", "floor", where);
        String way = text(json, "door", "door", where);
        String up = text(json, "stairs", "stairs", where);
        tiles = new Tiles(set, floor, text(json, "corridor", floor, where), text(json, "wall", "wall", where), way,
                text(json, "locked", way, where), up, text(json, "stairsPiece", up, where));
    }

    // ---- Reading ----

    private void keys(JsonValue json, Set<String> known, String where) {
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!known.contains(v.name)) {
                problems.add(where + ": unknown key \"" + v.name + "\"");
            }
        }
    }

    private boolean object(JsonValue json, String what, String where) {
        if (!json.isObject()) {
            problems.add(where + ": " + what + " must be an object ({ ... })");
        }
        return json.isObject();
    }

    private List<JsonValue> list(JsonValue json, String key, String where) {
        JsonValue v = json.get(key);
        List<JsonValue> out = new ArrayList<>();
        if (v != null && !v.isArray()) {
            problems.add(where + ": \"" + key + "\" must be a list");
        } else if (v != null) {
            for (JsonValue each = v.child; each != null; each = each.next) {
                out.add(each);
            }
        }
        return out;
    }

    private int within(String key, int value, int min, int max) {
        if (value < min || value > max) {
            problems.add(source + ": \"" + key + "\" must be " + min + " to " + max + " (was " + value + ")");
        }
        return value;
    }

    private int whole(JsonValue json, String key, int fallback, String where) {
        JsonValue v = json.get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isLong()) {
            problems.add(where + ": \"" + key + "\" must be a whole number");
            return fallback;
        }
        return v.asInt();
    }

    /** A number, or [least, greatest]. */
    private Range range(JsonValue json, String key, Range fallback, int min, int max, String where) {
        JsonValue v = json.get(key);
        if (v == null) {
            if (fallback == null) {
                problems.add(where + ": \"" + key + "\" is required, a number or [least, most]");
            }
            return fallback == null ? new Range(min, min) : fallback;
        }
        int least = min;
        int most = min;
        boolean good = false;
        if (v.isLong()) {
            least = v.asInt();
            most = least;
            good = true;
        } else if (v.isArray() && v.size == 2 && v.get(0).isLong() && v.get(1).isLong()) {
            least = v.get(0).asInt();
            most = v.get(1).asInt();
            good = true;
        }
        if (!good || least < min || most > max || least > most) {
            problems.add(where + ": \"" + key + "\" must be a whole number or [least, most], from " + min + " to "
                    + max);
            return new Range(min, min);
        }
        return new Range(least, most);
    }

    /** 0 to 1, in thousandths: the generator has whole numbers only. */
    private int share(JsonValue json, String key, int fallback, String where) {
        JsonValue v = json.get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isNumber() || !(v.asDouble() >= 0.0) || v.asDouble() > 1.0) {
            problems.add(where + ": \"" + key + "\" must be 0 to 1");
            return fallback;
        }
        return (int) Math.round(v.asDouble() * 1000.0);
    }

    private String text(JsonValue json, String key, String fallback, String where) {
        JsonValue v = json.get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isString() || v.asString().isBlank()) {
            problems.add(where + ": \"" + key + "\" must be text");
            return fallback;
        }
        return v.asString();
    }

    private <T extends Enum<T>> T word(JsonValue json, String key, T fallback, T[] all, String where) {
        String text = text(json, key, null, where);
        if (text == null) {
            return fallback;
        }
        StringBuilder known = new StringBuilder();
        for (T each : all) {
            String name = each.name().toLowerCase(Locale.ROOT);
            if (name.equals(text)) {
                return each;
            }
            known.append(known.length() == 0 ? "" : ", ").append(name);
        }
        problems.add(where + ": \"" + key + "\" must be one of " + known + " (was \"" + text + "\")");
        return fallback;
    }

    // ---- What they say ----

    /** What names these rules in messages: their asset ID. */
    public String source() {
        return source;
    }

    /** Cells along X. */
    public int width() {
        return width;
    }

    /** Cells along Z. */
    public int depth() {
        return depth;
    }

    public int storeys() {
        return storeys;
    }

    /** How many rooms, all storeys together. */
    public Range rooms() {
        return rooms;
    }

    /** The length of a room's sides. */
    public Range roomSize() {
        return roomSize;
    }

    /** Cells across a corridor. */
    public int corridor() {
        return corridor;
    }

    /** Cells between rooms, and to the dungeon's edge. */
    public int border() {
        return border;
    }

    /** Joins beyond those that are needed to reach every room, in thousandths of those. */
    public int loops() {
        return loops;
    }

    /** Stairs from each storey to the next. */
    public Range stairs() {
        return stairs;
    }

    /** Cells that stairs take, from their foot to the storey above. */
    public int stairsLength() {
        return stairsLength;
    }

    /** The role of rooms that have no other. */
    public String fill() {
        return fill;
    }

    /** In the file's order, unmodifiable. */
    public List<Role> roles() {
        return List.copyOf(roles);
    }

    /** The role with that name; null for {@link #fill} and unknown ones. */
    public Role role(String name) {
        for (Role role : roles) {
            if (role.role.equals(name)) {
                return role;
            }
        }
        return null;
    }

    /** Asset IDs of rooms made by hand: maps or models that {@code RoomModules} can read. */
    public List<String> modules() {
        return List.copyOf(modules);
    }

    /** How many of the {@link #fill} rooms are made by hand where a module has that role, in thousandths. */
    public int moduleShare() {
        return moduleShare;
    }

    /** What rooms of a role hold; empty for a role without contents. */
    public List<Content> contents(String role) {
        List<Content> found = contents.get(role);
        return found == null ? List.of() : found;
    }

    public Tiles tiles() {
        return tiles;
    }

    /** The prefab in doorways, or null for open ones. */
    public String door() {
        return door;
    }

    /** The prefab in locked doorways; the {@link #door} if the file names no other. */
    public String locked() {
        return locked;
    }

    /** The prefab of keys, or null. */
    public String key() {
        return key;
    }

    /** Every prefab the rules name, once. */
    Set<String> prefabs() {
        Set<String> out = new HashSet<>();
        for (String each : new String[] {door, locked, key}) {
            if (each != null) {
                out.add(each);
            }
        }
        for (List<Content> list : contents.values()) {
            for (Content each : list) {
                out.addAll(each.prefabs);
            }
        }
        return out;
    }
}
