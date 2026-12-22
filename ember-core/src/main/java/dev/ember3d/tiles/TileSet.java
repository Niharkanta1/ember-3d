package dev.ember3d.tiles;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.core.Log;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A tile set file, read and checked (F3-109). */
final class TileSet {

    static final int VERSION = 1;
    private static final Log LOG = Log.get("tiles");
    /** How far a model may reach over its cells before it is worth a warning, in metres. */
    private static final float OVER = 0.3f;

    enum Kind { FLOOR, WALL, BLOCK }

    /** What a piece is solid with. */
    enum Solid { BOX, MESH, NONE }

    /** What a place asks for; the first six for cells, the others for walls. */
    enum Role {
        MIDDLE, EDGE, OUTER_CORNER, INNER_CORNER, STRIP, SINGLE, STRAIGHT, END, CORNER, TEE, CROSS, DOOR, WINDOW;

        String word() {
            return name().toLowerCase(Locale.ROOT).replace('_', '-');
        }

        boolean fits(Kind kind) {
            return this == END || (kind == Kind.WALL) == (ordinal() >= STRAIGHT.ordinal());
        }
    }

    static final class Piece {
        /** Null when only the rules use it. */
        String name;
        Role role;
        String model;
        /** Is spawned where the piece stands, such as a door that opens; or null. */
        String prefab;
        int weight = 1;
        /** Quarter turns; {@link #ANY} for one by chance where the rules leave it open. */
        int turn;
        final Vector3 offset = new Vector3();
        Solid solid;
        int cellsX = 1;
        int cellsZ = 1;
        /** Read when a mesh is solid. */
        private ModelGeometry geometry;

        ModelGeometry geometry(Assets assets) {
            if (geometry == null) {
                geometry = ModelGeometry.read(assets, model);
            }
            return geometry;
        }
    }

    static final int ANY = -1;

    static final class Group {
        String name;
        Kind kind;
        String nav;
        float thickness;
        float height;
        Solid solid = Solid.BOX;
        /** Groups of one number are solid alike, so that their boxes are joined. */
        int alike;
        final List<Piece> pieces = new ArrayList<>();
        private final Map<Role, List<Piece>> byRole = new HashMap<>();
        private final Map<Role, Integer> weights = new HashMap<>();

        /** The pieces of a role, or null. */
        List<Piece> of(Role role) {
            return byRole.get(role);
        }

        int weight(Role role) {
            return weights.get(role);
        }

        Piece named(String wanted) {
            for (Piece piece : pieces) {
                if (wanted.equals(piece.name)) {
                    return piece;
                }
            }
            return null;
        }
    }

    final String id;
    float cell = 2f;
    float storey = 3f;
    /** The material drawn on all pieces, or null for their own. */
    String material;
    /** Group n of a map is number n - 1 here. */
    final List<Group> groups = new ArrayList<>();

    private TileSet(String id) {
        this.id = id;
    }

    /** The set, or null; what is wrong is added to {@code problems}. */
    static TileSet read(Assets assets, String id, List<String> problems) {
        return read(assets, id, null, problems);
    }

    /** @param json what the file says, or null for the asset */
    static TileSet read(Assets assets, String id, JsonValue json, List<String> problems) {
        Json file = json == null ? Json.file(assets, id, "tile set", VERSION, problems)
                : Json.file(id, json, "tile set", VERSION, problems);
        if (file == null) {
            return null;
        }
        int before = problems.size();
        TileSet out = new TileSet(id);
        out.cell = file.above("cell", out.cell);
        out.storey = file.above("storey", out.storey);
        out.material = file.text("material", null);
        for (JsonValue v : file.list("groups")) {
            out.group(assets, new Json(id + ", group " + (out.groups.size() + 1), v, problems));
        }
        file.done();
        if (out.groups.isEmpty() || out.groups.size() > 255) {
            problems.add(id + ": needs 1 to 255 groups (has " + out.groups.size() + ")");
        }
        return problems.size() == before ? out : null;
    }

    private void group(Assets assets, Json json) {
        Group g = new Group();
        g.name = json.text("name", null);
        if (g.name == null) {
            json.problem("needs a \"name\"");
            g.name = "";
        } else {
            json.where = id + ", group \"" + g.name + "\"";
        }
        if (number(g.name) > 0) {
            json.problem("another group has this name");
        }
        g.kind = json.word("kind", Kind.class, Kind.FLOOR);
        g.solid = json.word("collider", Solid.class, Solid.BOX);
        g.nav = json.text("nav", g.kind == Kind.FLOOR ? "walk" : "block");
        g.thickness = json.above("thickness", 0.2f);
        g.height = json.above("height", storey);
        for (JsonValue v : json.list("pieces")) {
            piece(assets, g, new Json(json.where + ", piece " + (g.pieces.size() + 1), v, json.problems));
        }
        json.done();
        Role plain = g.kind == Kind.WALL ? Role.STRAIGHT : Role.MIDDLE;
        if (g.of(plain) == null) {
            json.problem("needs a piece of the role \"" + plain.word() + "\", which others fall back to");
        }
        g.alike = groups.size() + 1;
        for (Group other : groups) {
            if (other.kind == g.kind && other.nav.equals(g.nav) && other.thickness == g.thickness
                    && other.height == g.height) {
                g.alike = other.alike;
                break;
            }
        }
        groups.add(g);
    }

    private void piece(Assets assets, Group g, Json json) {
        Piece p = new Piece();
        p.name = json.text("name", null);
        if (p.name != null) {
            json.where = json.where + " (\"" + p.name + "\")";
            if (g.named(p.name) != null) {
                json.problem("another piece of the group has this name");
            }
        }
        p.role = json.word("role", Role.class, g.kind == Kind.WALL ? Role.STRAIGHT : Role.MIDDLE);
        if (!p.role.fits(g.kind)) {
            json.problem("the role \"" + p.role.word() + "\" is not for a " + g.kind.name().toLowerCase(Locale.ROOT));
        }
        p.model = json.text("model", null);
        float weight = json.above("weight", 1f);
        p.weight = Math.round(weight);
        if (p.weight != weight || p.weight > 1000) {
            json.problem("\"weight\" is a whole number from 1 to 1000");
            p.weight = 1;
        }
        p.turn = json.turn("turn", true);
        json.numbers("offset", 3, value -> p.offset.set(value[0], value[1], value[2]));
        p.solid = json.word("collider", Solid.class, g.solid);
        p.prefab = json.text("prefab", null);
        json.get("opens");   // for the editor: the floor above is left out over it
        json.numbers("size", 2, value -> {
            p.cellsX = Math.max(1, Math.round(value[0]));
            p.cellsZ = Math.max(1, Math.round(value[1]));
        });
        json.done();
        if (p.model == null || !"model".equals(assets.type(p.model)) || !assets.isLoaded(p.model)) {
            json.problem(p.model == null ? "needs a \"model\"" : "'" + p.model + "' is no loaded model");
        } else {
            measure(assets, g, p, json.where);
        }
        g.pieces.add(p);
        g.byRole.computeIfAbsent(p.role, r -> new ArrayList<>()).add(p);
        g.weights.merge(p.role, p.weight, Integer::sum);
    }

    private void measure(Assets assets, Group g, Piece p, String where) {
        BoundingBox box = new BoundingBox().inf();
        float[] v = p.geometry(assets).vertices;
        for (int i = 0; i < v.length; i += 3) {
            box.ext(v[i], v[i + 1], v[i + 2]);
        }
        boolean post = g.kind == Kind.WALL && p.role != Role.STRAIGHT && p.role != Role.DOOR && p.role != Role.WINDOW;
        float x = p.cellsX * cell;
        float z = g.kind == Kind.WALL ? x : p.cellsZ * cell;
        if (!post && v.length > 0 && (box.getWidth() > x + OVER || box.getDepth() > z + OVER)) {
            LOG.warn(where + ": '" + p.model + "' is " + round(box.getWidth()) + " x " + round(box.getDepth())
                    + " m and larger than its place of " + round(x) + " m; say \"size\" in cells if that is meant");
        }
    }

    private static float round(float metres) {
        return Math.round(metres * 100f) / 100f;
    }

    /** The number of a group, from 1; 0 if there is none of this name. */
    int number(String name) {
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).name.equals(name)) {
                return i + 1;
            }
        }
        return 0;
    }

    Group group(int number) {
        return groups.get(number - 1);
    }
}
