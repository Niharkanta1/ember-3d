package dev.ember3d.kit.procgen;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.scene3d.RoomModule;
import java.util.ArrayList;
import java.util.List;

/**
 * A {@link DungeonLayout} in a file (F3-112): the {@code "layout"} of a rules file, which a dungeon drawn by hand has.
 *
 * <pre>{@code
 * JsonValue file = assets.get("dungeon.crypt", JsonValue.class);
 * DungeonRules rules = DungeonRules.parse(file, "dungeon.crypt");
 * DungeonGenerator generator = new DungeonGenerator(rules, new RoomModules(assets, 2f));
 * DungeonLayout layout = file.has("layout") ? DungeonFile.read(generator, file.get("layout")) : generator.generate(1L);
 * }</pre>
 */
@PublicApi
public final class DungeonFile {

    private DungeonFile() {
    }

    /**
     * Reads a layout.
     *
     * @param generator knows the rules and the rooms made by hand
     * @throws ProcgenException if it does not fit the rules or cannot be read
     */
    public static DungeonLayout read(DungeonGenerator generator, JsonValue json) {
        DungeonRules rules = generator.rules();
        List<String> problems = new ArrayList<>();
        try {
            DungeonLayout layout = read(generator, json, problems);
            if (problems.isEmpty()) {
                return layout;
            }
        } catch (RuntimeException e) {   // a value that is missing or of another kind
            problems.add("the layout cannot be read: " + e.getMessage());
        }
        throw new ProcgenException("The layout of '" + rules.source() + "' does not fit", problems);
    }

    private static DungeonLayout read(DungeonGenerator generator, JsonValue json, List<String> problems) {
        DungeonRules rules = generator.rules();
        if (!fits(rules, json)) {
            JsonValue size = json.get("size");
            problems.add("it was made for " + size.getInt(0) + " x " + size.getInt(1) + " cells and " + size.getInt(2)
                    + " storeys, and does not fit into " + rules.width() + " x " + rules.depth() + " and "
                    + rules.storeys());
            return null;
        }
        DungeonPlan plan = new DungeonPlan(rules);
        int storey = 0;
        for (JsonValue rows = json.get("corridorCells").child; rows != null; rows = rows.next, storey++) {
            int z = rows.getInt("z");
            for (JsonValue row = rows.get("rows").child; row != null; row = row.next, z++) {
                String text = row.asString();
                for (int i = 0; i < text.length(); i++) {
                    if (text.charAt(i) == '#') {
                        plan.cells[plan.index(rows.getInt("x") + i, z, storey)] = DungeonLayout.CORRIDOR;
                    }
                }
            }
        }
        for (JsonValue v = json.get("rooms").child; v != null; v = v.next) {
            room(generator, plan, v, problems);
        }
        for (JsonValue v = json.get("stairs").child; v != null; v = v.next) {
            DungeonLayout.Stairs s = new DungeonLayout.Stairs(plan.stairs.size(), v.getInt("storey"), v.getInt("x"),
                    v.getInt("z"), v.getInt("turns"), v.getInt("length"));
            for (int i = 0; i < s.length(); i++) {
                plan.cells[plan.index(s.cellX(i), s.cellZ(i), s.storey())] = DungeonLayout.cellOfStairs(s.index());
                plan.cells[plan.index(s.cellX(i), s.cellZ(i), s.storey() + 1)] = DungeonLayout.cellOfStairs(s.index());
            }
            plan.stairs.add(s);
        }
        for (JsonValue v = json.get("corridors").child; v != null; v = v.next) {
            plan.corridors.add(new DungeonLayout.Corridor(v.getInt("storey"), v.getInt("from"), v.getInt("to"),
                    v.getInt("length")));
        }
        for (JsonValue v = json.get("doors").child; v != null; v = v.next) {
            int room = v.getInt("room");
            plan.doors.add(new DungeonLayout.Door(plan.doors.size(), room, plan.rooms.get(room).storey, v.getInt("x"),
                    v.getInt("z"), v.getInt("side"), v.getString("lock", null)));
        }
        for (JsonValue v = json.get("keys").child; v != null; v = v.next) {
            plan.keys.add(new DungeonLayout.Key(v.getInt("room"), v.getInt("x"), v.getInt("z"), v.getString("tag")));
        }
        for (JsonValue v = json.get("contents").child; v != null; v = v.next) {
            plan.contents.add(new DungeonLayout.Content(v.getInt("room"), v.getInt("x"), v.getInt("z"),
                    v.getInt("turns"), v.getString("prefab", null), v.getString("loot", null),
                    Long.parseLong(v.getString("seed"))));
        }
        plan.start = json.getInt("start");
        return plan.layout(Long.parseLong(json.getString("seed")), json.getInt("attempt"));
    }

    /** Whether everything is inside of the size that the rules have now, which may be another than it was made for. */
    private static boolean fits(DungeonRules rules, JsonValue json) {
        boolean out = true;
        for (JsonValue v = json.get("rooms").child; v != null; v = v.next) {
            out &= inside(rules, v.getInt("x"), v.getInt("z"), v.getInt("width"), v.getInt("depth"),
                    v.getInt("storey"));
        }
        for (JsonValue v = json.get("stairs").child; v != null; v = v.next) {
            DungeonLayout.Stairs s = new DungeonLayout.Stairs(0, v.getInt("storey"), v.getInt("x"), v.getInt("z"),
                    v.getInt("turns"), v.getInt("length"));
            out &= inside(rules, s.x(), s.z(), 1, 1, s.storey() + 1)
                    && inside(rules, s.cellX(s.length() - 1), s.cellZ(s.length() - 1), 1, 1, s.storey());
        }
        int storey = 0;
        for (JsonValue v = json.get("corridorCells").child; v != null; v = v.next, storey++) {
            JsonValue rows = v.get("rows");
            out &= rows.size == 0
                    || inside(rules, v.getInt("x"), v.getInt("z"), rows.getString(0).length(), rows.size, storey);
        }
        return out;
    }

    private static boolean inside(DungeonRules rules, int x, int z, int width, int depth, int storey) {
        return x >= 0 && z >= 0 && storey >= 0 && x + width <= rules.width() && z + depth <= rules.depth()
                && storey < rules.storeys();
    }

    private static void room(DungeonGenerator generator, DungeonPlan plan, JsonValue v, List<String> problems) {
        String asset = v.getString("module", null);
        RoomModule module = asset == null ? null : generator.module(asset);
        if (asset != null && module == null) {
            problems.add("room " + plan.rooms.size() + " is \"" + asset + "\", which the rules do not list");
        }
        DungeonPlan.Placed room = new DungeonPlan.Placed(v.getInt("storey"), v.getInt("x"), v.getInt("z"),
                v.getInt("width"), v.getInt("depth"), module, v.getInt("turns", 0), v.getString("role"));
        room.name = v.getString("name", null);
        room.lock = v.getString("lock", null);
        room.distance = v.getInt("distance");
        room.middleX = v.getInt("middleX", room.middleX);
        room.middleZ = v.getInt("middleZ", room.middleZ);
        int cell = DungeonLayout.cellOf(plan.rooms.size());
        JsonValue shape = v.get("shape");
        if (shape == null) {
            plan.take(room.x, room.z, room.width, room.depth, room.storey, cell);
        } else {
            for (int j = 0; j < shape.size; j++) {
                for (int i = 0; i < shape.getString(j).length(); i++) {
                    if (shape.getString(j).charAt(i) == '#') {
                        plan.cells[plan.index(room.x + i, room.z + j, room.storey)] = cell;
                    }
                }
            }
        }
        plan.rooms.add(room);
    }

    /** The layout as {@link #read} takes it, a line for each thing, each after {@code indent}. */
    public static String text(DungeonLayout l, String indent) {
        StringBuilder out = new StringBuilder("{ \"size\": [").append(l.width()).append(", ").append(l.depth())
                .append(", ").append(l.storeys()).append("], \"seed\": \"").append(l.seed())
                .append("\", \"attempt\": ").append(l.attempt()).append(", \"start\": ").append(l.start()).append(',');
        List<String> lines = new ArrayList<>();
        for (DungeonLayout.Room r : l.rooms()) {
            lines.add(room(l, r));
        }
        list(out, indent, "rooms", lines, ",");
        for (DungeonLayout.Stairs s : l.stairs()) {
            lines.add("{ \"storey\": " + s.storey() + ", \"x\": " + s.x() + ", \"z\": " + s.z() + ", \"turns\": "
                    + s.turns() + ", \"length\": " + s.length() + " }");
        }
        list(out, indent, "stairs", lines, ",");
        for (DungeonLayout.Corridor c : l.corridors()) {
            lines.add("{ \"storey\": " + c.storey() + ", \"from\": " + c.from() + ", \"to\": " + c.to()
                    + ", \"length\": " + c.length() + " }");
        }
        list(out, indent, "corridors", lines, ",");
        for (int storey = 0; storey < l.storeys(); storey++) {
            lines.add(cells(l, storey, indent + "      "));
        }
        list(out, indent, "corridorCells", lines, ",");
        for (DungeonLayout.Door d : l.doors()) {
            lines.add("{ \"room\": " + d.room() + ", \"x\": " + d.x() + ", \"z\": " + d.z() + ", \"side\": " + d.side()
                    + text("lock", d.lock()) + " }");
        }
        list(out, indent, "doors", lines, ",");
        for (DungeonLayout.Key k : l.keys()) {
            lines.add("{ \"room\": " + k.room() + ", \"x\": " + k.x() + ", \"z\": " + k.z() + text("tag", k.tag())
                    + " }");
        }
        list(out, indent, "keys", lines, ",");
        for (DungeonLayout.Content c : l.contents()) {
            lines.add("{ \"room\": " + c.room() + ", \"x\": " + c.x() + ", \"z\": " + c.z() + ", \"turns\": "
                    + c.turns() + text("prefab", c.prefab()) + text("loot", c.loot()) + ", \"seed\": \"" + c.seed()
                    + "\" }");
        }
        list(out, indent, "contents", lines, " }");
        return out.toString();
    }

    private static String room(DungeonLayout l, DungeonLayout.Room r) {
        StringBuilder out = new StringBuilder("{ \"storey\": ").append(r.storey()).append(", \"x\": ").append(r.x())
                .append(", \"z\": ").append(r.z()).append(", \"width\": ").append(r.width()).append(", \"depth\": ")
                .append(r.depth()).append(text("role", r.role())).append(text("name", r.name()))
                .append(text("lock", r.lock()));
        if (r.module() != null) {
            out.append(text("module", r.module().asset())).append(", \"turns\": ").append(r.turns());
        }
        out.append(", \"distance\": ").append(r.distance());
        boolean full = true;
        StringBuilder shape = new StringBuilder();
        for (int z = r.z(); z < r.z() + r.depth(); z++) {
            shape.append(z == r.z() ? "\"" : ", \"");
            for (int x = r.x(); x < r.x() + r.width(); x++) {
                boolean in = l.roomAt(x, z, r.storey()) == r.index();
                full &= in;
                shape.append(in ? '#' : '.');
            }
            shape.append('"');
        }
        if (!full) {
            out.append(", \"middleX\": ").append(r.middleX()).append(", \"middleZ\": ").append(r.middleZ())
                    .append(", \"shape\": [").append(shape).append(']');
        }
        return out.append(" }").toString();
    }

    private static String cells(DungeonLayout l, int storey, String indent) {
        int x0 = l.width();
        int x1 = -1;
        int z0 = l.depth();
        int z1 = -1;
        for (int z = 0; z < l.depth(); z++) {
            for (int x = 0; x < l.width(); x++) {
                if (l.at(x, z, storey) == DungeonLayout.CORRIDOR) {
                    x0 = Math.min(x0, x);
                    x1 = Math.max(x1, x);
                    z0 = Math.min(z0, z);
                    z1 = z;
                }
            }
        }
        StringBuilder out = new StringBuilder("{ \"x\": ").append(Math.min(x0, x1 + 1)).append(", \"z\": ")
                .append(Math.min(z0, z1 + 1)).append(", \"rows\": [");
        for (int z = z0; z <= z1; z++) {
            out.append(z == z0 ? "\n" : ",\n").append(indent).append('"');
            for (int x = x0; x <= x1; x++) {
                out.append(l.at(x, z, storey) == DungeonLayout.CORRIDOR ? '#' : '.');
            }
            out.append('"');
        }
        return out.append(" ] }").toString();
    }

    /** Writes the lines and empties the list. */
    private static void list(StringBuilder out, String indent, String key, List<String> lines, String end) {
        out.append('\n').append(indent).append("  \"").append(key).append("\": [");
        for (int i = 0; i < lines.size(); i++) {
            out.append(i == 0 ? "\n" : ",\n").append(indent).append("    ").append(lines.get(i));
        }
        out.append(" ]").append(end);
        lines.clear();
    }

    private static String text(String key, String value) {
        return value == null ? "" : ", \"" + key + "\": \"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }
}
