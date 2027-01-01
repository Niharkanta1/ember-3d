package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.MapFile;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomModuleException;
import dev.ember3d.scene3d.RoomSocket;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The rules of a hand-made place set into generated ground (F3-090), read from the {@code "place"} header of a map file
 * of version 2:
 *
 * <pre>{@code "place": { "ground": "flatten", "rim": 4, "baseHeight": 0, "role": "boss", "weight": 1,
 *            "footprint": [32, 32], "gates": [ { "side": "south", "offset": 16 } ] }}</pre>
 *
 * <ul>
 * <li>{@code ground}: {@code "flatten"} levels the ground inside the footprint to the floor's height, blending over the
 * {@code rim} metres inside its edge; {@code "carve"} lowers it there to {@code depth} metres under the floor, for a
 * place that brings its own floor; {@code "keep"} leaves the ground, and the place's objects are set onto it.</li>
 * <li>The floor's height is the height where the area's paths meet plus {@code baseHeight} metres.</li>
 * <li>{@code footprint}: [x, z] metres, at most {@value AreaModules#MAX_CELLS} cells of 32 m each way; the place takes
 * as many whole cells and sits in their middle. Its objects' positions are metres from its -X, -Z corner, heights from
 * the floor (or the ground, for keep).</li>
 * <li>{@code gates}: where the area's gates are, each at the middle of a 32 m cell edge.</li>
 * <li>{@code role} (default {@code "normal"}) and {@code weight} (default 1) are the module's for the generator.</li>
 * </ul>
 * Immutable.
 */
@PublicApi
public final class PlaceRules {

    /** What the place does to the ground. */
    public enum Ground { FLATTEN, KEEP, CARVE }

    /** The tag of every module made from a place. */
    public static final String TAG = "place";

    private static final Set<String> KEYS =
            Set.of("ground", "rim", "depth", "baseHeight", "role", "weight", "footprint", "gates", "theme");
    private static final Set<String> GATE_KEYS = Set.of("side", "offset");
    /** Positions within this of the footprint's edge count as inside, in metres. */
    private static final float SLACK = 0.01f;
    /** How far a gate may be from the middle of its cell edge, in metres. */
    private static final float GATE_SLACK = 0.5f;

    public final String id;
    public final Ground ground;
    /** Metres inside the footprint's edge over which the ground blends into the floor. */
    public final float rim;
    /** Metres the ground is lowered under the floor (carve). */
    public final float depth;
    /** Metres the floor stands above the height where the area's paths meet. */
    public final float baseHeight;
    public final float footprintX;
    public final float footprintZ;
    public final List<PlaceGate> gates;
    public final String role;
    public final float weight;
    /** The theme the place's area always has, as an area's {@code "theme:<id>"} tag (F3-091), or null. */
    public final String theme;

    final int rimMm;
    final int depthMm;
    final int baseMm;
    final int footXMm;
    final int footZMm;
    final int cellsX;
    final int cellsZ;

    private PlaceRules(String id, Ground ground, float rim, float depth, float baseHeight, float footprintX,
            float footprintZ, List<PlaceGate> gates, String role, float weight, String theme) {
        this.id = id;
        this.ground = ground;
        this.rim = rim;
        this.depth = depth;
        this.baseHeight = baseHeight;
        this.footprintX = footprintX;
        this.footprintZ = footprintZ;
        this.gates = List.copyOf(gates);
        this.role = role;
        this.weight = weight;
        this.theme = theme;
        rimMm = Math.round(rim * 1000f);
        depthMm = Math.round(depth * 1000f);
        baseMm = Math.round(baseHeight * 1000f);
        footXMm = Math.round(footprintX * 1000f);
        footZMm = Math.round(footprintZ * 1000f);
        cellsX = cells(footprintX);
        cellsZ = cells(footprintZ);
    }

    /** Whether {@code map} is a place: it has a {@code "place"} header. */
    public static boolean isPlace(MapFile map) {
        return map.place() != null;
    }

    /**
     * Reads the place of map {@code id}.
     *
     * @throws ProcgenException naming the map and every problem: no header, unknown keys, a footprint too large, a gate
     *     off the footprint or not at the middle of a cell edge, an object outside the footprint
     */
    public static PlaceRules read(String id, MapFile map) {
        List<String> problems = new ArrayList<>();
        JsonValue p = map.place();
        if (p == null) {
            throw new ProcgenException("'" + id + "' is no place", List.of(id + ": the map has no \"place\" header"
                    + " (version 2, F3-090)"));
        }
        for (JsonValue v = p.child; v != null; v = v.next) {
            if (!KEYS.contains(v.name)) {
                problems.add(id + ": unknown key \"" + v.name + "\" in \"place\" (known: " + String.join(", ",
                        new java.util.TreeSet<>(KEYS)) + ")");
            }
        }
        for (MapFile.MapObject object : map.objects()) {
            if (object.shape() != null) {
                problems.add(object.where() + ": shapes cannot be in a hand-made place yet (F3-170)");
            }
        }
        Ground ground = Ground.FLATTEN;
        String g = p.getString("ground", null);
        if (g == null) {
            problems.add(id + ": \"ground\" is required: \"flatten\", \"keep\" or \"carve\"");
        } else {
            try {
                ground = Ground.valueOf(g.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                problems.add(id + ": \"ground\" must be \"flatten\", \"keep\" or \"carve\" (was \"" + g + "\")");
            }
        }
        float rim = number(p, "rim", 4f, 0f, 48f, id, problems);
        float depth = number(p, "depth", ground == Ground.CARVE ? 2f : 0f, 0f, 20f, id, problems);
        float base = number(p, "baseHeight", 0f, -20f, 20f, id, problems);
        float weight = number(p, "weight", 1f, 0.001f, 1000f, id, problems);
        String role = p.getString("role", "normal");
        String theme = null;
        JsonValue t = p.get("theme");
        if (t != null) {
            if (!t.isString() || t.asString().isEmpty()) {
                problems.add(id + ": \"theme\" must be a theme's ID");
            } else {
                theme = t.asString();
            }
        }
        float fx = 0f;
        float fz = 0f;
        float largest = AreaModules.MAX_CELLS * GroundRule.CELL_SIZE;
        JsonValue fp = p.get("footprint");
        if (fp == null || !fp.isArray() || fp.size != 2 || !fp.get(0).isNumber() || !fp.get(1).isNumber()) {
            problems.add(id + ": \"footprint\" is required: [x, z] in metres");
        } else {
            fx = fp.getFloat(0);
            fz = fp.getFloat(1);
            if (!(fx > 0f) || !(fz > 0f) || fx > largest || fz > largest) {
                problems.add(id + ": \"footprint\" must be above 0 and at most " + (int) largest + " m each way (was "
                        + fx + " x " + fz + ")");
                fx = 0f;
            }
        }
        List<PlaceGate> gates = new ArrayList<>();
        JsonValue gs = p.get("gates");
        if (gs == null || !gs.isArray() || gs.size == 0) {
            problems.add(id + ": \"gates\" must list at least one gate");
        } else {
            int n = 0;
            for (JsonValue v = gs.child; v != null; v = v.next, n++) {
                PlaceGate gate = gate(v, id + ", gate " + n, problems);
                if (gate != null) {
                    gates.add(gate);
                }
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("The place '" + id + "' is invalid", problems);
        }
        PlaceRules rules = new PlaceRules(id, ground, rim, depth, base, fx, fz, gates, role, weight, theme);
        rules.checkGates(problems);
        for (MapFile.MapObject o : map.placed()) {
            float x = o.position().x;
            float z = o.position().z;
            if (x < -SLACK || z < -SLACK || x > fx + SLACK || z > fz + SLACK) {
                problems.add(id + ": object \"" + o.name() + "\" at (" + x + ", " + z + ") is outside the footprint"
                        + " (0 to " + fx + ", 0 to " + fz + " m)");
            }
        }
        if (!problems.isEmpty()) {
            throw new ProcgenException("The place '" + id + "' is invalid", problems);
        }
        rules.module();   // the module's own checks, so that problems come at reading
        return rules;
    }

    /**
     * The plan module the generator places (F3-059): its cells, role, weight, the tag {@value #TAG} (and
     * {@code "theme:<id>"} with a theme), its gates.
     */
    public RoomModule module() {
        List<RoomSocket> sockets = new ArrayList<>();
        for (int n = 0; n < gates.size(); n++) {
            PlaceGate g = gates.get(n);
            int cell = gateCell(g);
            boolean alongX = g.side() == RoomGrid.PLUS_Z || g.side() == RoomGrid.MINUS_Z;
            int cx = alongX ? cell : g.side() == RoomGrid.PLUS_X ? cellsX - 1 : 0;
            int cz = alongX ? (g.side() == RoomGrid.PLUS_Z ? cellsZ - 1 : 0) : cell;
            sockets.add(new RoomSocket(n, cx, cz, g.side(), AreaModules.GATE_TAG, AreaModules.GATE_WIDTH, null));
        }
        try {
            List<String> tags = theme == null ? List.of(TAG) : List.of(TAG, "theme:" + theme);
            return RoomModule.of(id, role, cellsX, cellsZ, weight, tags, sockets);
        } catch (RoomModuleException e) {
            throw new ProcgenException("The place '" + id + "' is invalid", e.problems());
        }
    }

    /** Whole cells of the module across {@code metres}. */
    private static int cells(float metres) {
        return Math.max(1, (int) Math.ceil(metres / GroundRule.CELL_SIZE - 1e-4f));
    }

    /** The module-space X of the footprint's -X edge: the footprint sits in the middle of its cells. */
    int footMinXMm() {
        return -GroundRule.CELL_MM / 2 + (cellsX * GroundRule.CELL_MM - footXMm) / 2;
    }

    int footMinZMm() {
        return -GroundRule.CELL_MM / 2 + (cellsZ * GroundRule.CELL_MM - footZMm) / 2;
    }

    /** The cell along its side whose edge's middle the gate stands at, or -1. */
    private int gateCell(PlaceGate g) {
        boolean alongX = g.side() == RoomGrid.PLUS_Z || g.side() == RoomGrid.MINUS_Z;
        float along = (alongX ? footMinXMm() : footMinZMm()) / 1000f + g.offset();
        int cell = Math.round(along / GroundRule.CELL_SIZE);
        int cells = alongX ? cellsX : cellsZ;
        return cell >= 0 && cell < cells && Math.abs(along - cell * GroundRule.CELL_SIZE) <= GATE_SLACK ? cell : -1;
    }

    private void checkGates(List<String> problems) {
        for (int n = 0; n < gates.size(); n++) {
            PlaceGate g = gates.get(n);
            boolean alongX = g.side() == RoomGrid.PLUS_Z || g.side() == RoomGrid.MINUS_Z;
            float length = alongX ? footprintX : footprintZ;
            String where = id + ", gate " + n + " (" + g.sideName() + ", offset " + g.offset() + " m)";
            if (g.offset() < 0f || g.offset() > length) {
                problems.add(where + ": is off the footprint's " + g.sideName() + " edge (0 to " + length + " m)");
            } else if (gateCell(g) < 0) {
                List<String> good = new ArrayList<>();
                int cells = alongX ? cellsX : cellsZ;
                float min = (alongX ? footMinXMm() : footMinZMm()) / 1000f;
                for (int c = 0; c < cells; c++) {
                    float o = c * GroundRule.CELL_SIZE - min;
                    if (o >= 0f && o <= length) {
                        good.add(trim(o));
                    }
                }
                problems.add(where + ": is not at the middle of a " + (int) GroundRule.CELL_SIZE + " m cell edge,"
                        + " where the ground's gates are" + (good.isEmpty() ? "" : "; offsets that are: "
                        + String.join(", ", good)));
            }
        }
    }

    private static String trim(float f) {
        return f == Math.rint(f) ? Integer.toString((int) f) : Float.toString(f);
    }

    private static PlaceGate gate(JsonValue v, String where, List<String> problems) {
        if (!v.isObject()) {
            problems.add(where + ": must be { \"side\": ..., \"offset\": ... }");
            return null;
        }
        for (JsonValue k = v.child; k != null; k = k.next) {
            if (!GATE_KEYS.contains(k.name)) {
                problems.add(where + ": unknown key \"" + k.name + "\" (known: side, offset)");
            }
        }
        int side = PlaceGate.side(v.getString("side", ""));
        JsonValue offset = v.get("offset");
        if (side < 0) {
            problems.add(where + ": \"side\" must be north, east, south or west");
        }
        if (offset == null || !offset.isNumber()) {
            problems.add(where + ": \"offset\" must be metres along the side");
        }
        return side < 0 || offset == null || !offset.isNumber() ? null : new PlaceGate(side, offset.asFloat());
    }

    private static float number(JsonValue p, String key, float fallback, float min, float max, String id,
            List<String> problems) {
        JsonValue v = p.get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isNumber() || !(v.asFloat() >= min) || !(v.asFloat() <= max)) {
            problems.add(id + ": \"" + key + "\" must be a number from " + trim(min) + " to " + trim(max));
            return fallback;
        }
        return v.asFloat();
    }

    @Override
    public String toString() {
        return "place " + id + " (" + ground.name().toLowerCase(Locale.ROOT) + ", " + footprintX + " x " + footprintZ
                + " m, " + role + ")";
    }
}
