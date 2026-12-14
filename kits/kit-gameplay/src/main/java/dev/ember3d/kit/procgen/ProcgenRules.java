package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.JsonWriter;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Generation rules (F3-038), read from a JSON asset:
 *
 * <pre>{@code { "version": 1, "grid": 8, "rooms": [16, 22],
 *   "modules": ["room.safe", "room.cross", "room.boss"],
 *   "safe": "safe", "fill": "normal", "edgeTag": "door",
 *   "specials": [ { "role": "boss", "place": "deepest", "lock": "key.boss" } ],
 *   "pieces": { "door": "prefab.door", "locked": "prefab.door.locked", "cap": "prefab.wall" } }}</pre>
 *
 * Immutable. {@link #parse} reports every problem at once.
 */
@PublicApi
public final class ProcgenRules {

    /** The rules format's version (not the generator's {@link SectorGenerator#VERSION}). */
    public static final int FORMAT = 1;
    public static final int MIN_GRID = 3;
    public static final int MAX_GRID = 32;

    /** Where a special room goes. */
    public enum Placement {
        /** At an open socket of the deepest room that has room for it. */
        DEEPEST,
        /** At a random open socket. */
        RANDOM,
        /** At an open socket of a room with only one door. */
        LEAF
    }

    /** A special room: its role, where it goes, and its lock's key tag (null: not locked). */
    public record Special(String role, Placement place, String lock) {
    }

    private static final Set<String> KEYS =
            Set.of("version", "grid", "rooms", "modules", "safe", "fill", "edgeTag", "specials", "pieces");
    private static final Set<String> SPECIAL_KEYS = Set.of("role", "place", "lock");

    private final int grid;
    private final int minRooms;
    private final int maxRooms;
    private final List<String> modules;
    private final String safeRole;
    private final String fillRole;
    private final String edgeTag;
    private final List<Special> specials;
    private final String[] pieces;

    private ProcgenRules(int grid, int minRooms, int maxRooms, List<String> modules, String safeRole,
            String fillRole, String edgeTag, List<Special> specials, String[] pieces) {
        this.grid = grid;
        this.minRooms = minRooms;
        this.maxRooms = maxRooms;
        this.modules = List.copyOf(modules);
        this.safeRole = safeRole;
        this.fillRole = fillRole;
        this.edgeTag = edgeTag;
        this.specials = List.copyOf(specials);
        this.pieces = pieces;
    }

    /**
     * Reads rules from JSON; {@code source} names it in messages (the asset ID).
     *
     * @throws ProcgenException with every problem
     */
    public static ProcgenRules parse(JsonValue json, String source) {
        List<String> problems = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new ProcgenException("Rules '" + source + "' are invalid", List.of(source + ": not a JSON object"));
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!KEYS.contains(v.name)) {
                problems.add(source + ": unknown key \"" + v.name + "\"");
            }
        }
        JsonValue version = json.get("version");
        if (version == null || !version.isLong() || version.asInt() != FORMAT) {
            problems.add(source + ": \"version\" must be " + FORMAT);
        }
        int grid = whole(json.get("grid"), 8, "grid", source, problems);
        if (grid < MIN_GRID || grid > MAX_GRID) {
            problems.add(source + ": \"grid\" must be " + MIN_GRID + " to " + MAX_GRID + " cells (was " + grid + ")");
        }
        int minRooms = 0;
        int maxRooms = 0;
        JsonValue rooms = json.get("rooms");
        if (rooms == null || !rooms.isArray() || rooms.size != 2 || !rooms.get(0).isLong() || !rooms.get(1).isLong()) {
            problems.add(source + ": \"rooms\" must be [min, max], whole numbers");
        } else {
            minRooms = rooms.get(0).asInt();
            maxRooms = rooms.get(1).asInt();
            if (minRooms < 1 || maxRooms < minRooms) {
                problems.add(source + ": \"rooms\" must have 1 <= min <= max (was [" + minRooms + ", " + maxRooms
                        + "])");
            }
        }
        List<String> modules = new ArrayList<>();
        JsonValue list = json.get("modules");
        if (list == null || !list.isArray() || list.size == 0) {
            problems.add(source + ": \"modules\" must list the room module asset IDs");
        } else {
            for (JsonValue m = list.child; m != null; m = m.next) {
                if (!m.isString() || m.asString().isBlank()) {
                    problems.add(source + ": \"modules\" entries must be asset IDs");
                } else if (modules.contains(m.asString())) {
                    problems.add(source + ": module \"" + m.asString() + "\" is listed twice");
                } else {
                    modules.add(m.asString());
                }
            }
        }
        String safe = text(json.get("safe"), "safe", "safe", source, problems);
        String fill = text(json.get("fill"), "normal", "fill", source, problems);
        String edgeTag = text(json.get("edgeTag"), "door", "edgeTag", source, problems);
        List<Special> specials = new ArrayList<>();
        JsonValue sp = json.get("specials");
        if (sp != null && !sp.isArray()) {
            problems.add(source + ": \"specials\" must be a list");
        } else if (sp != null) {
            int i = 0;
            for (JsonValue s = sp.child; s != null; s = s.next, i++) {
                String w = source + ", special " + i;
                if (!s.isObject()) {
                    problems.add(w + ": must be an object");
                    continue;
                }
                for (JsonValue v = s.child; v != null; v = v.next) {
                    if (!SPECIAL_KEYS.contains(v.name)) {
                        problems.add(w + ": unknown key \"" + v.name + "\"");
                    }
                }
                String role = text(s.get("role"), null, "role", w, problems);
                if (role == null && s.get("role") == null) {
                    problems.add(w + ": \"role\" is required");
                }
                Placement place = Placement.RANDOM;
                JsonValue p = s.get("place");
                if (p != null) {
                    try {
                        place = Placement.valueOf(p.asString().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException | IllegalStateException e) {
                        problems.add(w + ": \"place\" must be deepest, random or leaf (was "
                                + (p.isString() ? "\"" + p.asString() + "\"" : p.toJson(JsonWriter.OutputType.json))
                                + ")");
                    }
                }
                String lock = text(s.get("lock"), null, "lock", w, problems);
                if (role != null) {
                    specials.add(new Special(role, place, lock));
                }
            }
        }
        String[] pieces = new String[RoomBuilder.Piece.values().length];
        JsonValue pc = json.get("pieces");
        if (pc != null && !pc.isObject()) {
            problems.add(source + ": \"pieces\" must be an object");
        } else if (pc != null) {
            for (JsonValue v = pc.child; v != null; v = v.next) {
                RoomBuilder.Piece kind = null;
                for (RoomBuilder.Piece k : RoomBuilder.Piece.values()) {
                    if (k.name().toLowerCase(Locale.ROOT).equals(v.name)) {
                        kind = k;
                    }
                }
                if (kind == null) {
                    problems.add(source + ": unknown piece \"" + v.name + "\" (door, locked, cap or exit)");
                } else {
                    pieces[kind.ordinal()] = text(v, null, "pieces." + v.name, source, problems);
                }
            }
        }
        if (minRooms > 0 && minRooms < 1 + specials.size()) {
            problems.add(source + ": \"rooms\" min must be at least 1 + the number of specials (" + (1 + specials.size())
                    + ")");
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Rules '" + source + "' are invalid", problems);
        }
        return new ProcgenRules(grid, minRooms, maxRooms, modules, safe, fill, edgeTag, specials, pieces);
    }

    private static int whole(JsonValue v, int fallback, String key, String source, List<String> problems) {
        if (v == null) {
            return fallback;
        }
        if (!v.isLong()) {
            problems.add(source + ": \"" + key + "\" must be a whole number");
            return fallback;
        }
        return v.asInt();
    }

    private static String text(JsonValue v, String fallback, String key, String where, List<String> problems) {
        if (v == null) {
            return fallback;
        }
        if (!v.isString() || v.asString().isBlank()) {
            problems.add(where + ": \"" + key + "\" must be text");
            return fallback;
        }
        return v.asString();
    }

    /** Cells along each side of a sector. */
    public int grid() {
        return grid;
    }

    public int minRooms() {
        return minRooms;
    }

    public int maxRooms() {
        return maxRooms;
    }

    /** The room module asset IDs, unmodifiable. */
    public List<String> modules() {
        return modules;
    }

    /** The role of the room in every sector's middle (default {@code "safe"}). */
    public String safeRole() {
        return safeRole;
    }

    /** The role of the rooms that make paths and fill a sector (default {@code "normal"}). */
    public String fillRole() {
        return fillRole;
    }

    /** The socket tag of the doors between sectors (default {@code "door"}). */
    public String edgeTag() {
        return edgeTag;
    }

    /** The prefab ID placed at sockets of that kind (F3-039), or null when the rules name none. */
    public String piece(RoomBuilder.Piece kind) {
        return pieces[kind.ordinal()];
    }

    /** The special rooms, in placement order, unmodifiable. */
    public List<Special> specials() {
        return specials;
    }
}
