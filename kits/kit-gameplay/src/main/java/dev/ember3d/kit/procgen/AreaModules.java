package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomModuleException;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The plan modules of a world of generated ground (F3-078), read from {@code areas.json}; they have no glTF and go to
 * {@link SectorGenerator} as they are:
 *
 * <pre>{@code { "version": 1, "areas": [
 *   { "id": "area.meadow", "role": "normal", "size": [1, 1], "weight": 2, "tags": ["theme:forest"],
 *     "gates": [ { "cell": [0, 0], "side": "+Z" }, { "cell": [0, 0], "side": "-X" } ] } ] }}</pre>
 *
 * Sides are {@code "+Z"}, {@code "+X"}, {@code "-Z"} and {@code "-X"}; a tag {@code "theme:<id>"} fixes the area's
 * theme (otherwise the seed picks one). Gates carry the tag {@code "door"}, the rules' usual edge tag. A list
 * {@code "places": ["map.arena"]} names hand-made places (F3-090), whose modules {@link Places} makes.
 */
@PublicApi
public final class AreaModules {

    public static final int FORMAT = 1;
    /** The largest footprint per side: an area's ground mesh must stay under 65,536 vertices. */
    public static final int MAX_CELLS = 3;
    /** The tag of every gate. */
    public static final String GATE_TAG = "door";
    /** A path is 3 m wide. */
    public static final float GATE_WIDTH = 3f;

    /**
     * {@code "places"} lists hand-made places by map asset ID (F3-090), which {@link Places#read} reads;
     * {@code "themes"} gives themes by depth (F3-091), which {@link ThemeBands#read} reads.
     */
    private static final Set<String> KEYS = Set.of("version", "areas", "places", "themes");
    private static final Set<String> AREA_KEYS = Set.of("id", "role", "size", "weight", "tags", "gates");
    private static final String[] SIDES = {"+Z", "+X", "-Z", "-X"};

    private AreaModules() {
    }

    /**
     * Reads the modules; {@code source} names the file in messages.
     *
     * @throws ProcgenException listing every problem
     */
    public static List<RoomModule> parse(JsonValue json, String source) {
        if (json == null || !json.isObject()) {
            throw new ProcgenException("Areas '" + source + "' are invalid", List.of(source + ": not a JSON object"));
        }
        List<String> problems = new ArrayList<>();
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!KEYS.contains(v.name)) {
                problems.add(source + ": unknown key \"" + v.name + "\"");
            }
        }
        JsonValue version = json.get("version");
        if (version == null || !version.isLong() || version.asInt() != FORMAT) {
            problems.add(source + ": \"version\" must be " + FORMAT);
        }
        List<RoomModule> modules = new ArrayList<>();
        JsonValue areas = json.get("areas");
        if (areas == null || !areas.isArray() || areas.size == 0) {
            problems.add(source + ": \"areas\" must list the area modules");
        } else {
            int i = 0;
            for (JsonValue a = areas.child; a != null; a = a.next, i++) {
                RoomModule m = area(a, source + ", area " + i, problems);
                if (m == null) {
                    continue;
                }
                for (RoomModule other : modules) {
                    if (other.asset().equals(m.asset())) {
                        problems.add(source + ", area " + i + ": id \"" + m.asset() + "\" is used twice");
                    }
                }
                modules.add(m);
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("Areas '" + source + "' are invalid", problems);
        }
        return List.copyOf(modules);
    }

    private static RoomModule area(JsonValue a, String where, List<String> problems) {
        if (!a.isObject()) {
            problems.add(where + ": not an object");
            return null;
        }
        int before = problems.size();
        for (JsonValue v = a.child; v != null; v = v.next) {
            if (!AREA_KEYS.contains(v.name)) {
                problems.add(where + ": unknown key \"" + v.name + "\"");
            }
        }
        String id = a.getString("id", null);
        String role = a.getString("role", "normal");
        JsonValue size = a.get("size");
        int width = 1;
        int depth = 1;
        if (size == null || !size.isArray() || size.size != 2 || !size.get(0).isLong() || !size.get(1).isLong()) {
            problems.add(where + ": \"size\" must be [width, depth] in cells");
        } else {
            width = size.get(0).asInt();
            depth = size.get(1).asInt();
            if (width < 1 || depth < 1 || width > MAX_CELLS || depth > MAX_CELLS) {
                problems.add(where + ": \"size\" must be 1 to " + MAX_CELLS + " cells each way (was " + width + " x "
                        + depth + ")");
            }
        }
        float weight = a.getFloat("weight", 1f);
        List<String> tags = new ArrayList<>();
        JsonValue t = a.get("tags");
        if (t != null) {
            for (JsonValue v = t.child; v != null; v = v.next) {
                tags.add(v.asString());
            }
        }
        List<RoomSocket> sockets = new ArrayList<>();
        JsonValue gates = a.get("gates");
        if (gates == null || !gates.isArray() || gates.size == 0) {
            problems.add(where + ": \"gates\" must list at least one gate");
        } else {
            int g = 0;
            for (JsonValue v = gates.child; v != null; v = v.next, g++) {
                JsonValue cell = v.get("cell");
                int side = side(v.getString("side", ""));
                if (cell == null || !cell.isArray() || cell.size != 2 || side < 0) {
                    problems.add(where + ", gate " + g + ": needs \"cell\": [x, z] and \"side\": one of +Z, +X, -Z, -X");
                    continue;
                }
                sockets.add(new RoomSocket(g, cell.get(0).asInt(), cell.get(1).asInt(), side, GATE_TAG, GATE_WIDTH,
                        null));
            }
        }
        if (problems.size() > before) {
            return null;
        }
        try {
            return RoomModule.of(id, role, width, depth, weight, tags, sockets);
        } catch (RoomModuleException e) {
            for (String p : e.problems()) {
                problems.add(where + ": " + p);
            }
            return null;
        }
    }

    private static int side(String name) {
        for (int s = 0; s < SIDES.length; s++) {
            if (SIDES[s].equals(name)) {
                return s == 0 ? RoomGrid.PLUS_Z : s == 1 ? RoomGrid.PLUS_X : s == 2 ? RoomGrid.MINUS_Z : RoomGrid.MINUS_X;
            }
        }
        return -1;
    }
}
