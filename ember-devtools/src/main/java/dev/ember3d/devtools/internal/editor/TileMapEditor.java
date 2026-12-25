package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import dev.ember3d.devtools.internal.editor.TileStroke.Hit;
import dev.ember3d.devtools.internal.editor.TileStroke.Tool;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.LevelLoader;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.type.ImString;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/** The open tile map (F3-110): its tools in the scene and the Tiles panel. It is shown in the map it belongs to. */
final class TileMapEditor {

    static final String STAMPS = "tilemaps/stamps/";
    private static final String STAMP = ".stamp.json";
    private static final String WINDOW = "Tiles###editorComponents";
    private static final float PICTURE = 34f;
    private static final int EMPTY = 10;
    private static final int GRID = 8;   // cells on each side of the pointer
    private static final Color LINES = new Color(0.36f, 0.4f, 0.48f, 1f);
    private static final Color PAINT = new Color(0.4f, 1f, 0.6f, 1f);
    private static final Color ERASE = new Color(1f, 0.4f, 0.35f, 1f);
    private static final Color CHOSEN = new Color(1f, 0.8f, 0.3f, 1f);
    private static final Color STAIRS = new Color(0.5f, 0.75f, 1f, 1f);

    interface Changes {
        void change(String key, String label, UnaryOperator<TileState> change);
    }

    /**
     * The map around it.
     *
     * @param json what it says with changes that are not saved, or null
     * @param item the name of the tile map in it, or null for the first of this asset
     */
    record Host(String map, JsonValue json, String item) {
    }

    /** Something copied that follows the pointer until a click puts it down. @param from where it was cut, or null */
    private record Floating(TilePart part, TilePart.Box from, String label) {
    }

    private final TileMapDocument document;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final PrefabPanel texts;
    private final Function<String, JsonValue> open;
    private final Path assetsDir;
    private final Changes changes;
    private Host host;

    private World world;
    private TileView view;
    private int root = World.NONE;
    private final Matrix4 pose = new Matrix4();
    private JsonValue set;
    private int shownGeneration = -1;
    private int shownRevision = -1;
    private String shownSet;
    private List<String> problems = List.of();
    private List<String> unknown = List.of();   // groups that the set does not have
    private String message;

    private Tool tool = Tool.BRUSH;
    private int storey;
    private boolean allStoreys;
    private boolean dim = true;
    private String floor;       // the group that floors and blocks are painted with
    private String wall;
    private boolean walls;      // which of the two is painted
    private String piece;       // set by hand, or null
    private boolean automatic;  // painting gives places back to the rules
    private int turn;

    private Hit hit;
    private Hit from;           // where the stroke began; null for none
    private boolean erase;
    private final Set<Place> painted = new LinkedHashSet<>();
    private Hit drawn;
    private Floating floating;
    private Hit floatingAt;
    private TilePart.Box box;
    private Hit boxFrom;
    private int moves;          // so that every move is a step of its own

    private List<String> stamps;
    private final ImString stampName = new ImString(64);
    private final int[] whole = new int[1];

    /** @param open what a file that is open beside this one says with its changes, or null */
    TileMapEditor(TileMapDocument document, Assets assets, PrefabLibrary prefabs, PrefabPanel texts, Host host,
            Function<String, JsonValue> open, Path assetsDir, Changes changes) {
        this.document = document;
        this.assets = assets;
        this.prefabs = prefabs;
        this.texts = texts;
        this.open = open;
        this.assetsDir = assetsDir;
        this.changes = changes;
        this.host = host != null ? host : hostOf(assets, document.id());
        List<Integer> storeys = document.content().storeys();
        storey = storeys.isEmpty() || storeys.contains(0) ? 0 : storeys.get(0);
    }

    /** The first map that has it. */
    private static Host hostOf(Assets assets, String id) {
        return assets.ids().stream().filter(m -> Editor.isMap(assets, m) && assets.isLoaded(m)).sorted()
                .filter(m -> entry(assets.get(m, JsonValue.class), id, null) != null).findFirst()
                .map(m -> new Host(m, null, null)).orElse(null);
    }

    private static JsonValue entry(JsonValue map, String id, String name) {
        JsonValue tiles = map.get("tiles");
        for (JsonValue v = tiles == null ? null : tiles.child; v != null; v = v.next) {
            if (id.equals(v.getString("map", null)) && (name == null || name.equals(v.getString("name", id)))) {
                return v;
            }
        }
        return null;
    }

    TileMapDocument document() {
        return document;
    }

    Host host() {
        return host;
    }

    /** The name of the tile map in the map around it, or null. */
    String item() {
        JsonValue its = host == null ? null : entry(hostJson(), document.id(), host.item);
        return its == null ? null : its.getString("name", document.id());
    }

    private JsonValue hostJson() {
        return host.json != null ? host.json : assets.get(host.map, JsonValue.class);
    }

    // ---- Showing ----

    /** Makes the map around it, without the tile map itself, which {@link #follow} makes. */
    IntArray show(World world) {
        this.world = world;
        IntArray out = new IntArray();
        pose.idt();
        if (host != null) {
            try {
                JsonValue json = PrefabDocument.copy(hostJson());
                JsonValue own = entry(json, document.id(), host.item);
                if (own != null) {
                    JsonValue p = own.get("position");
                    pose.set(p == null ? new Vector3() : new Vector3(p.getFloat(0), p.getFloat(1), p.getFloat(2)),
                            new Quaternion(Vector3.Y, own.getFloat("rotation", 0f)));
                    own.remove();
                }
                out.addAll(new LevelLoader(assets, prefabs).setStrict(false).loadData(world, host.map, json)
                        .entities());
            } catch (RuntimeException e) {
                message = host.map + " cannot be shown: " + e.getMessage();
                host = null;
            }
        }
        root = world.create();
        world.setName(root, document.id());
        Transform t = world.add(root, new Transform());
        pose.getTranslation(t.position);
        pose.getRotation(t.rotation, true);
        t.skipInterpolation();
        out.add(root);
        shownGeneration = -1;
        follow();
        return out;
    }

    /** Shows the tiles as they are now; once a frame. */
    void follow() {
        TileState state = document.content();
        boolean again = shownGeneration != assets.generation() || !state.set.equals(shownSet);
        if (again) {
            shownGeneration = assets.generation();
            shownSet = state.set;
            JsonValue changed = open.apply(state.set);
            set = changed != null ? changed : TileView.isTileSet(assets, state.set)
                    ? assets.get(state.set, JsonValue.class) : TileSetDocument.empty();
            if (view != null) {
                view.release();
            }
            problems = new ArrayList<>();
            view = TileView.of(world, assets, prefabs, document.id(), state, changed, root, problems);
            choose();
        } else if (shownRevision != document.revision()) {
            if (view != null) {
                view.show(state);
            }
        }
        if (again || shownRevision != document.revision()) {
            shownRevision = document.revision();
            Set<String> used = new LinkedHashSet<>();
            if (!isHeld()) {
                state.each((place, group, fixed) -> used.add(group));
                used.removeAll(TileSetDocument.names(set));
                unknown = List.copyOf(used);
            }
        }
        if (view != null) {
            view.storey(allStoreys ? Integer.MAX_VALUE : storey, dim && !allStoreys);
        }
    }

    /** Something to paint with, when what was chosen is not in the set. */
    private void choose() {
        if (TileSetDocument.group(set, floor) == null) {
            floor = first(false);
        }
        if (TileSetDocument.group(set, wall) == null) {
            wall = first(true);
        }
        if (floor == null && wall != null) {
            walls = true;
        }
        if (piece != null && TileSetDocument.piece(active(), piece) == null) {
            piece = null;
        }
    }

    private String first(boolean ofWalls) {
        return TileSetDocument.groups(set).stream().filter(g -> TileSetDocument.isWall(g) == ofWalls)
                .map(g -> g.getString("name", null)).findFirst().orElse(null);
    }

    void leave() {
        if (view != null) {
            view.release();
            view = null;
        }
    }

    private JsonValue active() {
        return TileSetDocument.group(set, walls ? wall : floor);
    }

    // ---- What keys and buttons do ----

    Tool tool() {
        return tool;
    }

    void tool(Tool tool) {
        stop();
        this.tool = tool;
        message = null;
    }

    int storey() {
        return storey;
    }

    void storey(int by) {
        storey = Math.max(-TileState.FAR, Math.min(TileState.FAR, storey + by));
        drawn = null;
        floatingAt = null;
    }

    /** Chooses a group, and a piece of it to set by hand or null for the rules' choice. */
    void paintWith(String group, String piece) {
        JsonValue its = TileSetDocument.group(set, group);
        if (its == null) {
            throw new IllegalArgumentException("The tile set has no group " + group);
        }
        walls = TileSetDocument.isWall(its);
        if (walls) {
            wall = group;
        } else {
            floor = group;
        }
        List<JsonValue> all = TileSetDocument.pieces(its);
        if (piece == null && !all.isEmpty() && all.stream().allMatch(p -> p.getBoolean("opens", false))) {
            piece = all.get(0).getString("name", null);   // stairs are turned by hand
        }
        this.piece = piece;
        automatic = false;
        if (tool == Tool.PICK || tool == Tool.SELECT || piece != null) {
            tool = Tool.BRUSH;
        }
        message = null;
    }

    /** From now on painting gives places back to the rules. */
    void paintAutomatic() {
        automatic = true;
        piece = null;
        if (tool == Tool.PICK || tool == Tool.SELECT) {
            tool = Tool.BRUSH;
        }
    }

    boolean isHeld() {
        return from != null || floating != null || boxFrom != null;
    }

    boolean isFloating() {
        return floating != null;
    }

    boolean hasBox() {
        return box != null && floating == null;
    }

    TilePart.Box box() {
        return box;
    }

    void select(TilePart.Box box) {
        this.box = box;
    }

    /** Ends what is going on, and takes it back. */
    void stop() {
        if (from != null || floating != null) {
            changes.change(key(), "Tiles", start -> start);
        }
        from = null;
        floating = null;
        floatingAt = null;
        boxFrom = null;
        painted.clear();
        drawn = null;
    }

    private String key() {
        return "tiles " + moves;
    }

    /** Turns what is carried, what is set by hand, or the piece under the pointer. */
    void turn(int by) {
        if (floating != null) {
            TilePart part = floating.part;
            for (int i = 0; i < (by & 3); i++) {
                part = part.turned();
            }
            floating = new Floating(part, floating.from, floating.label);
            floatingAt = null;
            return;
        }
        if (piece != null) {
            turn = turn + by & 3;
            drawn = null;
            return;
        }
        Place p = hit == null ? null : fixedAt(hit);
        if (p != null) {
            Fixed old = document.content().fixed(p);
            changes.change("turn " + moves++, "Turn " + old.piece(), start -> start.paint()
                    .fix(p, new Fixed(old.piece(), old.turn() + by & 3)).done());
        } else {
            message = "Q and E turn a piece that was set by hand; choose one under Pieces";
        }
    }

    private Place fixedAt(Hit at) {
        TileState state = document.content();
        return at.wall() != null && state.fixed(at.wall()) != null ? at.wall()
                : state.fixed(at.cell()) != null ? at.cell() : null;
    }

    void mirror() {
        if (floating != null) {
            floating = new Floating(floating.part.mirrored(), floating.from, floating.label);
            floatingAt = null;
        }
    }

    private TilePart chosen() {
        return TilePart.of(document.content(), box);
    }

    /** Puts what the box holds on the clipboard, as the text of a tile map. */
    void copy() {
        Gdx.app.getClipboard().setContents(TileMapDocument.text("clipboard", chosen().alone(document.content().set)));
    }

    void delete() {
        TilePart.Box its = box;
        changes.change("delete " + moves++, "Delete tiles", start -> TilePart.cleared(start, its));
    }

    /** Lets what the box holds follow the pointer. @param keep whether it also stays where it is */
    void move(boolean keep) {
        carry(chosen(), keep ? null : box, keep ? "Copy tiles" : "Move tiles");
    }

    /** Lets what is on the clipboard follow the pointer; false when that is no tile map. */
    boolean paste() {
        return carry(Gdx.app.getClipboard().getContents(), "Paste tiles");
    }

    private boolean carry(String text, String label) {
        try {
            JsonValue json = text == null || !text.contains("\"storeys\"") ? null : new JsonReader().parse(text);
            TilePart part = TileMapDocument.isTileMap(json)
                    ? TilePart.all(new TileMapDocument("clipboard", json).content()) : null;
            if (part != null) {
                carry(part, null, label);
                return true;
            }
        } catch (RuntimeException e) {   // some other text
            message = e.getMessage();
        }
        return false;
    }

    private void carry(TilePart part, TilePart.Box from, String label) {
        stop();
        if (part.entries().isEmpty()) {
            message = "Nothing is painted there";
            return;
        }
        moves++;
        floating = new Floating(part, from, label);
    }

    /** Gives the box back to the rules. */
    void freeBox() {
        TilePart.Box its = box;
        List<Place> places = new ArrayList<>();
        document.content().each((p, group, fixed) -> {
            if (fixed != null && its.has(p)) {
                places.add(p);
            }
        });
        changes.change("free " + moves++, "Back to automatic", start -> TileStroke.automatic(start, places));
    }

    // ---- The pointer ----

    /**
     * Once per frame.
     *
     * @param ray under the pointer, or null when it is not in the scene
     * @param free whether a press there is for this
     * @return whether it has the pointer
     */
    boolean pointer(Ray ray, boolean free, boolean ctrl) {
        TileState state = document.content();
        hit = ray == null ? null : TileStroke.hit(ray, pose, TileSetDocument.cell(set), TileSetDocument.storey(set),
                storey, p -> state.group(p) != null);
        boolean pressed = free && ImGui.isMouseClicked(0);
        return act(hit, pressed, ImGui.isMouseDown(0), ctrl) || free;
    }

    /** What {@link #pointer} does with the place it found; for the scripted checks too. */
    boolean act(Hit at, boolean pressed, boolean down, boolean ctrl) {
        if (floating != null) {
            carried(at, pressed);
            return true;
        }
        if (tool == Tool.SELECT) {
            box(at, pressed, down);
            return boxFrom != null;
        }
        if (pressed && at != null && tool == Tool.PICK) {
            pick(at);
            return true;
        }
        if (pressed && at != null && from == null && active() != null) {
            moves++;
            message = null;
            from = at;
            erase = ctrl;
            painted.clear();
            drawn = null;
        }
        if (from == null) {
            return false;
        }
        if (at != null && !at.equals(drawn)) {
            boolean first = drawn == null;
            drawn = at;
            stroke(at, first);
        }
        if (!down) {
            from = null;
            shownRevision = -1;   // looks for unknown groups once more
        }
        return true;
    }

    private void stroke(Hit at, boolean first) {
        boolean single = !erase && piece != null;   // one door or staircase; dragging takes it elsewhere
        if (tool == Tool.BRUSH && walls && !first && !single && at.wall() == null && !at.isNearEdge()) {
            return;
        }
        if (tool != Tool.BRUSH || single) {
            painted.clear();
        }
        Tool its = single ? Tool.BRUSH : tool;
        if (its == Tool.ROOM) {
            room(at);
            return;
        }
        painted.addAll(TileStroke.places(its, walls, document.stepStartOr(document.content()), from, at));
        if (its == Tool.FILL && painted.isEmpty()) {
            message = "This place is not closed in, so it cannot be filled";
        }
        List<Place> places = List.copyOf(painted);
        String group = walls ? wall : floor;
        JsonValue now = set;
        if (automatic && !erase) {
            changes.change(key(), "Back to automatic", start -> TileStroke.automatic(start, places));
            return;
        }
        TileStroke with = new TileStroke(erase ? null : group, walls, piece, turn);
        changes.change(key(), erase ? "Erase tiles" : "Paint " + (piece != null ? piece : group),
                start -> with.apply(start, now, places));
    }

    private void room(Hit at) {
        List<Place> cells = TileStroke.places(Tool.ROOM, false, null, from, at);
        List<Place> round = TileShapes.round(cells);
        TileStroke ground = new TileStroke(erase ? null : floor, false, null, 0);
        TileStroke around = new TileStroke(erase ? null : wall, true, null, 0);
        JsonValue now = set;
        changes.change(key(), erase ? "Erase a room" : "Paint a room",
                start -> around.apply(ground.apply(start, now, cells), now, round));
    }

    private void pick(Hit at) {
        TileState state = document.content();
        Place p = at.wall() != null ? at.wall() : at.cell();
        String group = state.group(p);
        if (group == null || TileSetDocument.group(set, group) == null) {
            message = "Nothing is painted there";
            return;
        }
        Fixed fixed = state.fixed(p);
        paintWith(group, fixed == null ? null : fixed.piece());
        turn = fixed == null ? turn : fixed.turn();
        tool = Tool.BRUSH;
    }

    private void carried(Hit at, boolean pressed) {
        if (at == null) {
            return;
        }
        if (!at.equals(floatingAt)) {
            floatingAt = at;
            Floating its = floating;
            int x = at.x() - its.part.width() / 2;
            int z = at.z() - its.part.depth() / 2;
            changes.change(key(), its.label, start -> its.part.over(
                    its.from == null ? start : TilePart.cleared(start, its.from), x, z, at.storey()));
        }
        if (pressed) {
            int x = at.x() - floating.part.width() / 2;
            int z = at.z() - floating.part.depth() / 2;
            box = new TilePart.Box(x, z, at.storey(), x + floating.part.width() - 1, z + floating.part.depth() - 1,
                    at.storey() + floating.part.storeys() - 1);
            floating = null;
            floatingAt = null;
            shownRevision = -1;
        }
    }

    private void box(Hit at, boolean pressed, boolean down) {
        if (pressed && at != null) {
            boxFrom = at;
        }
        if (boxFrom != null && at != null) {
            box = TilePart.Box.of(boxFrom.x(), boxFrom.z(), at.x(), at.z(), storey, storey);
        }
        if (!down) {
            boxFrom = null;
        }
    }

    String hint() {
        if (floating != null) {
            return "Click puts it down; Q and E turn it, M mirrors it, Page Up and Down change the storey, Escape ends";
        }
        return switch (tool) {
            case SELECT -> box == null ? "Drag a box over cells; I picks, B paints" : "G moves, Shift + D copies, "
                    + "Ctrl + C and V copy and paste, X deletes what is in the box";
            case PICK -> "Click a tile to go on painting with it";
            default -> (piece != null ? "Click sets " + piece + ", Q and E turn it" : "Drag paints")
                    + "; Ctrl erases; Page Up and Down change the storey; Tab goes back to the map";
        };
    }

    // ---- Lines in the scene ----

    void shapes(DebugOverlay debug, boolean grid) {
        if (set == null) {
            return;
        }
        if (hit != null && grid) {
            for (int i = -GRID; i <= GRID + 1; i++) {
                line(debug, hit.x() + i, hit.z() - GRID, hit.x() + i, hit.z() + GRID + 1, storey, LINES);
                line(debug, hit.x() - GRID, hit.z() + i, hit.x() + GRID + 1, hit.z() + i, storey, LINES);
            }
        }
        if (box != null && floating == null) {
            for (int s = box.storey0(); s <= box.storey1() + 1; s++) {
                line(debug, box.x0(), box.z0(), box.x1() + 1, box.z0(), s, CHOSEN);
                line(debug, box.x0(), box.z1() + 1, box.x1() + 1, box.z1() + 1, s, CHOSEN);
                line(debug, box.x0(), box.z0(), box.x0(), box.z1() + 1, s, CHOSEN);
                line(debug, box.x1() + 1, box.z0(), box.x1() + 1, box.z1() + 1, s, CHOSEN);
            }
        }
        if (hit == null || floating != null || tool == Tool.SELECT || active() == null) {
            return;
        }
        boolean erasing = from != null ? erase : SceneTools.ctrl();
        Color colour = tool == Tool.PICK ? CHOSEN : erasing ? ERASE : PAINT;
        boolean corners = tool == Tool.LINE && walls && piece == null;
        if (corners) {
            float s = 0.15f;
            line(debug, hit.cornerX() - s, hit.cornerZ(), hit.cornerX() + s, hit.cornerZ(), storey, colour);
            line(debug, hit.cornerX(), hit.cornerZ() - s, hit.cornerX(), hit.cornerZ() + s, storey, colour);
            return;
        }
        boolean onWall = tool == Tool.PICK ? hit.wall() != null : walls && (tool == Tool.BRUSH || piece != null);
        if (onWall) {
            Place p = hit.edge();
            boolean along = p.layer() == TileState.WALLS_X;
            int x1 = p.x() + (along ? 1 : 0);
            int z1 = p.z() + (along ? 0 : 1);
            line(debug, p.x(), p.z(), x1, z1, storey, colour);
            line(debug, p.x(), p.z(), x1, z1, storey + 1, colour);
            upright(debug, p.x(), p.z(), colour);
            upright(debug, x1, z1, colour);
            return;
        }
        cell(debug, hit.x(), hit.z(), storey, colour);
        JsonValue its = piece == null || erasing ? null : TileSetDocument.piece(active(), piece);
        if (its != null) {
            for (Place p : TileStroke.footprint(its, hit.cell(), turn)) {
                cell(debug, p.x(), p.z(), storey, colour);
            }
            for (Place p : TileStroke.opening(set, floor, piece, hit.cell(), turn)) {
                cell(debug, p.x(), p.z(), storey + 1, STAIRS);
            }
        }
    }

    private void cell(DebugOverlay debug, int x, int z, int s, Color colour) {
        line(debug, x, z, x + 1, z, s, colour);
        line(debug, x, z + 1, x + 1, z + 1, s, colour);
        line(debug, x, z, x, z + 1, s, colour);
        line(debug, x + 1, z, x + 1, z + 1, s, colour);
    }

    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();

    private void line(DebugOverlay debug, float x0, float z0, float x1, float z1, int s, Color colour) {
        float cell = TileSetDocument.cell(set);
        float y = s * TileSetDocument.storey(set) + 0.02f;
        a.set(x0 * cell, y, z0 * cell).mul(pose);
        b.set(x1 * cell, y, z1 * cell).mul(pose);
        debug.line(a.x, a.y, a.z, b.x, b.y, b.z, colour);
    }

    private void upright(DebugOverlay debug, int x, int z, Color colour) {
        float cell = TileSetDocument.cell(set);
        float height = TileSetDocument.storey(set);
        a.set(x * cell, storey * height, z * cell).mul(pose);
        debug.line(a.x, a.y, a.z, a.x, a.y + height, a.z, colour);
    }

    /** A place on the open storey, counted in cells, in the world. */
    Vector3 at(float x, float z) {
        float cell = TileSetDocument.cell(set);
        return new Vector3(x * cell, storey * TileSetDocument.storey(set), z * cell).mul(pose);
    }

    List<String> problems() {
        List<String> out = new ArrayList<>(problems);
        unknown.forEach(name -> out.add("no group " + name));
        return out;
    }

    /** The environment of the map around it, or null. */
    String environment() {
        return host == null ? null : hostJson().getString("environment", null);
    }

    /** What the camera looks at when all is to be seen, in the world: the tiles, or the first cells. */
    void extent(BoundingBox out) {
        extent(document.content(), set, pose, out);
    }

    static void extent(TileState state, JsonValue set, Matrix4 pose, BoundingBox out) {
        Vector3 a = new Vector3();
        float cell = TileSetDocument.cell(set);
        float height = TileSetDocument.storey(set);
        out.inf();
        state.each((p, group, fixed) -> {
            out.ext(a.set(p.x() * cell, p.storey() * height, p.z() * cell).mul(pose));
            out.ext(a.set((p.x() + 1) * cell, (p.storey() + 1) * height, (p.z() + 1) * cell).mul(pose));
        });
        if (!out.isValid()) {   // a place to begin at
            out.ext(a.set(0f, 0f, 0f).mul(pose));
            out.ext(a.set(EMPTY * cell, height, EMPTY * cell).mul(pose));
        }
    }

    // ---- The panel ----

    /** Draws it; the asset that is to be opened, or null. */
    String draw() {
        String next = null;
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            problems.forEach(TileMapEditor::red);
            if (!unknown.isEmpty()) {
                red("The tile set has no group " + String.join(", ", unknown)
                        + "; what is painted with it cannot be shown or played");
            }
            if (message != null) {
                ImGui.textWrapped(message);
            }
            texts.beginTexts();
            next = header();
            tools();
            ImGui.separator();
            if (ImGui.beginTabBar("palette")) {
                if (ImGui.beginTabItem("Groups")) {
                    groups();
                    ImGui.endTabItem();
                }
                if (ImGui.beginTabItem("Pieces")) {
                    pieces();
                    ImGui.endTabItem();
                }
                if (ImGui.beginTabItem("Selection")) {
                    selection();
                    ImGui.endTabItem();
                }
                if (ImGui.beginTabItem("Stamps")) {
                    stamps();
                    ImGui.endTabItem();
                }
                ImGui.endTabBar();
            }
            texts.endTexts();
        }
        ImGui.end();
        return next;
    }

    private static void red(String text) {
        Tones.PROBLEM.push();
        ImGui.textWrapped(text);
        ImGui.popStyleColor();
    }

    private String header() {
        String next = null;
        String its = document.content().set;
        if (ImGui.button("Edit set")) {
            next = its;
        }
        ImGui.setItemTooltip("Opens the tile set, to change its pieces");
        ImGui.sameLine();
        ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 60f));
        if (ImGui.beginCombo("set", its)) {
            for (String id : assets.ids()) {
                if (TileView.isTileSet(assets, id) && ImGui.selectable(id, id.equals(its)) && !id.equals(its)) {
                    changes.change("set " + moves++, "Change the tile set", start -> start.withSet(id));
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("A set whose groups have the same names shows the same tiles otherwise");
        ImGui.popItemWidth();
        if (host != null) {
            if (ImGui.button("Back to " + host.map)) {
                next = host.map;
            }
            ImGui.setItemTooltip("Tab in the scene");
        }
        ImGui.alignTextToFramePadding();
        ImGui.text("Storey " + storey);
        ImGui.sameLine();
        if (ImGui.smallButton("-##storey")) {
            storey(-1);
        }
        ImGui.setItemTooltip("Page Down");
        ImGui.sameLine();
        if (ImGui.smallButton("+##storey")) {
            storey(1);
        }
        ImGui.setItemTooltip("Page Up");
        ImGui.sameLine();
        if (ImGui.checkbox("all", allStoreys)) {
            allStoreys = !allStoreys;
        }
        ImGui.setItemTooltip("Shows the storeys above too");
        ImGui.beginDisabled(allStoreys);
        if (ImGui.checkbox("darken below", dim)) {
            dim = !dim;
        }
        ImGui.endDisabled();
        return next;
    }

    private void tools() {
        String[] names = {"Brush", "Line", "Rectangle", "Room", "Fill", "Pick", "Select"};
        String[] tips = {"B: paints under the mouse", "L: from one place to another; walls go from corner to corner",
            "R: an area; with walls chosen, the walls round it", "Shift + R: a floor with walls round it",
            "F: everything alike as far as the walls; with walls chosen, the walls round it",
            "I: goes on with the tile that is clicked", "C: a box over cells, to move, copy and turn"};
        for (Tool each : Tool.values()) {
            int i = each.ordinal();
            if (i % 3 != 0) {
                ImGui.sameLine();
            }
            if (ImGui.radioButton(names[i], tool == each)) {
                tool(each);
            }
            ImGui.setItemTooltip(tips[i]);
        }
    }

    private void groups() {
        List<JsonValue> all = TileSetDocument.groups(set);
        if (all.isEmpty()) {
            ImGui.textWrapped("The tile set has no groups yet: \"Edit set\" adds them.");
        }
        for (String kind : TileSetDocument.KINDS) {
            List<JsonValue> its = all.stream().filter(g -> TileSetDocument.kind(g).equals(kind)).toList();
            if (its.isEmpty()) {
                continue;
            }
            ImGui.separatorText(kind.equals("wall") ? "Walls: stand between cells"
                    : kind.equals("floor") ? "Floors: fill cells" : "Blocks: fill cells up to the ceiling");
            for (JsonValue g : its) {
                String name = g.getString("name", "");
                List<JsonValue> of = TileSetDocument.pieces(g);
                boolean now = !automatic && name.equals(walls ? wall : floor);
                if (line(name + "##group " + name, of.isEmpty() ? null : of.get(0).getString("model", null), now)) {
                    paintWith(name, null);
                }
            }
        }
    }

    private void pieces() {
        if (ImGui.selectable("Back to automatic", automatic)) {
            paintAutomatic();
        }
        ImGui.setItemTooltip("Painting takes away pieces that were set by hand");
        ImGui.textDisabled("Set by hand, they stay when neighbours change.");
        if (piece != null) {
            ImGui.text("Turned by " + turn * 90 + " degrees");
            ImGui.sameLine();
            if (ImGui.smallButton("Turn")) {
                turn(1);
            }
            ImGui.setItemTooltip("Q and E in the scene");
        }
        for (JsonValue g : TileSetDocument.groups(set)) {
            String group = g.getString("name", "");
            List<JsonValue> named = TileSetDocument.pieces(g).stream().filter(p -> p.has("name")).toList();
            if (named.isEmpty()) {
                continue;
            }
            ImGui.separatorText(group);
            for (JsonValue p : named) {
                String name = p.getString("name");
                boolean now = name.equals(piece) && group.equals(walls ? wall : floor);
                if (line(name + "##piece " + group + " " + name, p.getString("model", null), now)) {
                    paintWith(group, name);
                }
            }
        }
        ImGui.textWrapped("Only pieces with a name are here; the set gives them names.");
    }

    private boolean line(String label, String model, boolean chosen) {
        if (model == null || !ImGui.isRectVisible(PICTURE, PICTURE) || texts.pictures == null
                || !texts.pictures.draw(model, PICTURE)) {
            ImGui.dummy(PICTURE, PICTURE);
        }
        ImGui.sameLine();
        return ImGui.selectable(label, chosen, 0, 0f, PICTURE);
    }

    private void selection() {
        if (box == null) {
            ImGui.textWrapped("C, then drag a box over cells in the scene.");
            return;
        }
        ImGui.text(box.x1() - box.x0() + 1 + " x " + (box.z1() - box.z0() + 1) + " cells");
        ImGui.pushItemWidth(100f);
        whole[0] = box.storey0();
        if (ImGui.dragInt("from storey", whole, 0.05f)) {
            box = TilePart.Box.of(box.x0(), box.z0(), box.x1(), box.z1(), whole[0], Math.max(whole[0], box.storey1()));
        }
        whole[0] = box.storey1();
        if (ImGui.dragInt("to storey", whole, 0.05f)) {
            box = TilePart.Box.of(box.x0(), box.z0(), box.x1(), box.z1(), Math.min(whole[0], box.storey0()), whole[0]);
        }
        ImGui.popItemWidth();
        ImGui.beginDisabled(floating != null);
        if (ImGui.button("Move")) {
            move(false);
        }
        ImGui.sameLine();
        if (ImGui.button("Copy")) {
            move(true);
        }
        ImGui.sameLine();
        if (ImGui.button("Delete")) {
            delete();
        }
        if (ImGui.button("Back to automatic")) {
            freeBox();
        }
        ImGui.sameLine();
        if (ImGui.button("Save as stamp...")) {
            stampName.set("");
            ImGui.openPopup("stamp");
        }
        ImGui.endDisabled();
        if (ImGui.beginPopup("stamp")) {
            ImGui.setNextItemWidth(200f);
            ImGui.inputTextWithHint("##name", "name", stampName);
            String name = stampName.get().trim();
            String problem = PrefabFiles.problem(assetsDir, name, STAMPS, STAMP);
            ImGui.textDisabled(problem != null ? problem : STAMPS + name + STAMP);
            ImGui.beginDisabled(problem != null || assetsDir == null);
            if (ImGui.button("Save")) {
                saveStamp(name);
                ImGui.closeCurrentPopup();
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
    }

    void saveStamp(String name) {
        TilePart part = chosen();
        if (part.entries().isEmpty()) {
            message = "Nothing is painted in the box";
            return;
        }
        try {
            PrefabFiles.save(assetsDir, STAMPS + name + STAMP,
                    TileMapDocument.text(name, part.alone(document.content().set)));
            message = "Saved the stamp " + name;
        } catch (IOException e) {
            message = "The stamp was not saved: " + e.getMessage();
        }
        stamps = null;
    }

    boolean useStamp(String name) {
        try {
            return carry(PrefabFiles.read(assetsDir, STAMPS + name + STAMP), "Put down " + name);
        } catch (IOException e) {
            message = "The stamp cannot be read: " + e.getMessage();
            return false;
        }
    }

    private void stamps() {
        if (stamps == null) {
            stamps = List.of();
            Path dir = assetsDir == null ? null : assetsDir.resolve(STAMPS);
            if (dir != null && Files.isDirectory(dir)) {
                try (Stream<Path> all = Files.list(dir)) {
                    stamps = all.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(STAMP))
                            .map(f -> f.substring(0, f.length() - STAMP.length())).sorted().toList();
                } catch (IOException e) {
                    message = "The stamps cannot be listed: " + e.getMessage();
                }
            }
        }
        if (stamps.isEmpty()) {
            ImGui.textWrapped("\"Save as stamp\" in the Selection tab keeps a part here, for every map of the game.");
        }
        for (String name : stamps) {
            if (ImGui.selectable(name + "##stamp")) {
                useStamp(name);
            }
        }
    }
}
