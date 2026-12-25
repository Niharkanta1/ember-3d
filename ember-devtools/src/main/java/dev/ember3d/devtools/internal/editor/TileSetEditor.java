package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.devtools.internal.editor.TileState.Fixed;
import dev.ember3d.devtools.internal.editor.TileState.Place;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.type.ImBoolean;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The open tile set (F3-110): its groups and pieces, and a test area in the scene that has every role. */
final class TileSetEditor {

    private static final String WINDOW = "Tile set###editorComponents";
    private static final float PICTURE = 34f;
    private static final float LABEL_WIDTH = 90f;
    private static final List<String> NAV = List.of("walk", "block", "ignore");
    private static final List<String> TURNS = List.of("0", "90", "180", "270", "any");
    /** Cells of which each role is somewhere. */
    private static final int COLUMNS = 3;   // of groups in the test area
    private static final String[] CELLS = {
        "#####.#..",
        "#####.#..",
        "##.##.#..",
        "#####...#",
        "#####....",
        ".........",
        "####....."};
    /** For each role of cells, the 3 x 3 cells around it. */
    private static final String[] CELL_PICTURES = {"#########", "######...", "##.##....", "########.", ".#..#..#.",
        ".#..#....", "....#...."};
    /** For each role of walls, the ways from the middle that have one: up, right, down, left. */
    private static final int[] WALL_PICTURES = {0b1010, 0b0010, 0b0110, 0b1110, 0b1111, 0b1010, 0b1010};

    private final TileSetDocument document;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final PrefabPanel texts;
    private final MaterialEditor.Changes changes;

    private World world;
    private int root = World.NONE;
    private TileView view;
    private boolean empty = true;   // the test area
    private boolean begins;
    private int shownRevision = -1;
    private int shownGeneration = -1;
    private List<String> problems = List.of();
    private String message;

    private final ImString guessFrom = new ImString(64);
    private final ImString newGroup = new ImString(64);
    private String newKind = "floor";
    private final float[] f1 = new float[1];
    private final float[] f3 = new float[3];
    private final int[] whole = new int[1];
    private final int[] two = new int[2];

    TileSetEditor(TileSetDocument document, Assets assets, PrefabLibrary prefabs, PrefabPanel texts,
            MaterialEditor.Changes changes) {
        this.document = document;
        this.assets = assets;
        this.prefabs = prefabs;
        this.texts = texts;
        this.changes = changes;
    }

    TileSetDocument document() {
        return document;
    }

    List<String> problems() {
        return problems;
    }

    // ---- The test area ----

    int show(World world) {
        this.world = world;
        root = world.create();
        world.setName(root, document.id());
        world.add(root, new Transform());
        follow();
        begins = false;   // the editor looks there anyway, or at where it was
        return root;
    }

    void extent(BoundingBox out) {
        TileMapEditor.extent(testArea(document.id(), document.content()), document.content(),
                new Matrix4(), out);
    }

    /** True once when the test area has its first tiles: the camera goes there. */
    boolean hasBegun() {
        boolean now = begins;
        begins = false;
        return now;
    }

    /** Makes the test area again when the set has changed; the last good one stays while it has problems. */
    void follow() {
        if (shownRevision == document.revision() && shownGeneration == assets.generation()) {
            return;
        }
        shownRevision = document.revision();
        shownGeneration = assets.generation();
        List<String> found = new ArrayList<>();
        TileState area = testArea(document.id(), document.content());
        begins |= empty && !area.chunks.isEmpty();
        empty = area.chunks.isEmpty();
        TileView next = TileView.of(world, assets, prefabs, "tiles.test", area,
                document.content(), root, found);
        problems = List.copyOf(found);
        if (next != null) {
            if (view != null) {
                view.release();
            }
            view = next;
        }
    }

    void leave() {
        if (view != null) {
            view.release();
            view = null;
        }
    }

    /** A tile map with every role of every group, the groups side by side. */
    static TileState testArea(String id, JsonValue set) {
        TileState all = TileState.empty(id);
        int column = 0;
        int startX = 0;
        int startZ = 0;
        int deepest = 0;
        for (JsonValue g : TileSetDocument.groups(set)) {
            String name = g.getString("name", null);
            if (name == null || TileSetDocument.pieces(g).isEmpty()) {
                continue;
            }
            TilePart part = TilePart.all(group(id, g, name));
            all = part.over(all, startX, startZ, 0);
            startX += part.width() + 2;
            deepest = Math.max(deepest, part.depth());
            if (++column % COLUMNS == 0) {
                startX = 0;
                startZ += deepest + 2;
                deepest = 0;
            }
        }
        return all;
    }

    private static TileState group(String id, JsonValue g, String name) {
        TileState.Painter out = TileState.empty(id).paint();
        if (TileSetDocument.isWall(g)) {
            walls(out, g, name);
        } else if (TileSetDocument.pieces(g).stream().allMatch(p -> p.getBoolean("opens", false))) {
            int x = 0;
            int most = 1;
            for (JsonValue p : TileSetDocument.pieces(g)) {
                int across = 1;
                List<Place> takes = TileStroke.footprint(p, new Place(TileState.CELLS, 0, 0, 0), 0);
                for (Place each : takes) {
                    across = Math.max(across, Math.abs(each.x()) + 1);
                    most = Math.max(most, Math.abs(each.z()) + 1);
                }
                Place at = new Place(TileState.CELLS, x, most, 0);
                out.set(at, name);
                if (p.has("name")) {
                    out.fix(at, new Fixed(p.getString("name"), 0));
                }
                x += across + 1;
            }
        } else {
            for (int row = 0; row < CELLS.length; row++) {
                for (int x = 0; x < CELLS[row].length(); x++) {
                    if (CELLS[row].charAt(x) == '#') {
                        out.set(new Place(TileState.CELLS, x, row, 0), name);
                    }
                }
            }
        }
        return out.done();
    }

    /** Two rooms beside each other, with a wall that crosses and one that ends; then a run for each named piece. */
    private static void walls(TileState.Painter out, JsonValue group, String name) {
        for (int x = 0; x < 6; x++) {
            for (int row = 0; row <= 4; row += 2) {
                out.set(new Place(TileState.WALLS_X, x, row, 0), name);
            }
        }
        for (int row = 0; row < 5; row++) {
            for (int x = 0; x <= 6; x += 3) {
                if (row < 4 || x == 3) {   // the middle one crosses, and ends outside
                    out.set(new Place(TileState.WALLS_Z, x, row, 0), name);
                }
            }
        }
        int x = 0;
        for (JsonValue p : TileSetDocument.pieces(group)) {
            String its = p.getString("name", null);
            if (its != null) {
                for (int i = 0; i < 3; i++) {
                    out.set(new Place(TileState.WALLS_X, x + i, 6, 0), name);
                }
                out.fix(new Place(TileState.WALLS_X, x + 1, 6, 0), new Fixed(its, 0));
                x += 4;
            }
        }
    }

    // ---- Guess from names ----

    /** Adds what the names and sizes of models say. @param text a part of their IDs; empty for all */
    void guess(String text) {
        String wanted = text.toLowerCase(Locale.ROOT);
        List<String> models = assets.ids().stream().filter(id -> "model".equals(assets.type(id))
                && assets.isLoaded(id) && !id.startsWith("editor.") && !id.startsWith("tiles/")
                && id.toLowerCase(Locale.ROOT).contains(wanted)).sorted().toList();
        TileSetGuess.Result found = TileSetGuess.of(models, this::box);
        if (found.used() == 0) {
            message = "None of " + models.size() + " models looks like a piece";
            return;
        }
        boolean empty = TileSetDocument.groups(document.content()).isEmpty();
        changes.change("guess" + document.revision(), "Guess from names", root -> {
            JsonValue out = TileSetDocument.withGuess(root, found.set());
            return !empty ? out : PrefabPanel.with(PrefabPanel.with(out, "cell",
                    new JsonValue(found.set().getDouble("cell"))), "storey",
                    new JsonValue(found.set().getDouble("storey")));
        });
        message = found.used() + " of " + models.size() + " models have a place; check their roles, and the test area.";
    }

    private BoundingBox box(String model) {
        try {
            float[] v = ModelGeometry.read(assets, model).vertices;
            BoundingBox out = new BoundingBox().inf();
            for (int i = 0; i + 2 < v.length; i += 3) {
                out.ext(v[i], v[i + 1], v[i + 2]);
            }
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- The panel ----

    void draw() {
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            for (String problem : problems) {
                Tones.PROBLEM.push();
                ImGui.textWrapped(problem);
                ImGui.popStyleColor();
            }
            if (message != null) {
                ImGui.textWrapped(message);
            }
            texts.beginTexts();
            ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
            head();
            List<JsonValue> groups = TileSetDocument.groups(document.content());
            for (int i = 0; i < groups.size(); i++) {
                ImGui.pushID(i);
                ImBoolean keep = new ImBoolean(true);
                String name = groups.get(i).getString("name", "");
                if (ImGui.collapsingHeader(name + " (" + TileSetDocument.kind(groups.get(i)) + ")###group", keep)) {
                    group(i, groups.get(i));
                }
                if (!keep.get()) {
                    int at = i;
                    changes.change("-group" + document.revision(), "Remove " + name,
                            root -> TileSetDocument.withoutGroup(root, at));
                }
                ImGui.popID();
            }
            ImGui.popItemWidth();
            texts.endTexts();
        }
        ImGui.end();
    }

    private void head() {
        JsonValue root = document.content();
        rootNumber("cell", TileSetDocument.cell(root), "the width of a cell and the length of a wall, in metres");
        rootNumber("storey", TileSetDocument.storey(root), "the height of a storey, in metres");
        String material = root.getString("material", "");
        String now = texts.pick("tileset material", "material", material, "material", null, () ->
                ImGui.setItemTooltip("for all pieces, which then are drawn at once; empty: the models' own"));
        if (now != null && !now.trim().equals(material)) {
            JsonValue value = now.isBlank() ? null : new JsonValue(now.trim());
            changes.change("material", "Change the material", r -> before(r, "material", value));
        }
        if (ImGui.button("Guess from names...")) {
            ImGui.openPopup("guess");
        }
        ImGui.setItemTooltip("Finds walls, floors, doors and stairs by names such as Wall_2x3, and by their sizes");
        ImGui.sameLine();
        if (ImGui.button("New group...")) {
            newGroup.set("");
            ImGui.openPopup("group");
        }
        if (ImGui.beginPopup("guess")) {
            ImGui.text("Models whose ID contains");
            ImGui.setNextItemWidth(200f);
            ImGui.inputTextWithHint("##from", "all models", guessFrom);
            if (ImGui.button("Guess")) {
                guess(guessFrom.get().trim());
                ImGui.closeCurrentPopup();
            }
            ImGui.endPopup();
        }
        if (ImGui.beginPopup("group")) {
            ImGui.setNextItemWidth(200f);
            ImGui.inputTextWithHint("##name", "name", newGroup);
            for (String kind : TileSetDocument.KINDS) {
                if (ImGui.radioButton(kind, kind.equals(newKind))) {
                    newKind = kind;
                }
                ImGui.sameLine();
            }
            ImGui.newLine();
            String name = newGroup.get().trim();
            boolean right = !name.isEmpty() && !TileSetDocument.names(root).contains(name);
            ImGui.beginDisabled(!right);
            if (ImGui.button("Add")) {
                changes.change("group" + document.revision(), "Add " + name,
                        r -> TileSetDocument.withNewGroup(r, name, newKind));
                ImGui.closeCurrentPopup();
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
        ImGui.separator();
    }

    /** With a value of the set itself, which stands before its groups. */
    private static JsonValue before(JsonValue root, String key, JsonValue value) {
        if (value == null || MapDocument.value(root, key) != null) {
            return PrefabPanel.with(root, key, value);
        }
        JsonValue groups = PrefabDocument.copy(MapDocument.value(root, "groups"));
        return PrefabPanel.with(PrefabPanel.with(PrefabPanel.with(root, "groups", null), key, value), "groups",
                groups);
    }

    private void rootNumber(String key, float now, String help) {
        f1[0] = now;
        if (ImGui.dragFloat(key, f1, 0.05f, 0.1f, 100f, "%.2f")) {
            JsonValue value = number(Math.max(0.1f, f1[0]));
            changes.change(key, "Change " + key, root -> before(root, key, value));
        }
        ImGui.setItemTooltip(help);
    }

    private static JsonValue number(float value) {
        return new JsonValue((double) MapDocument.rounded(value));
    }

    private void set(int group, String key, JsonValue value) {
        changes.change("group " + group + " " + key, "Change " + key,
                root -> TileSetDocument.withGroup(root, group, key, value));
    }

    private void set(int group, int piece, String key, JsonValue value) {
        changes.change("piece " + group + " " + piece + " " + key, "Change " + key,
                root -> TileSetDocument.withPiece(root, group, piece, key, value));
    }

    private void group(int at, JsonValue group) {
        String name = group.getString("name", "");
        String now = texts.text("group " + at, "name", name);
        if (now != null && !now.isBlank() && !now.trim().equals(name)) {
            set(at, "name", new JsonValue(now.trim()));
        }
        ImGui.setItemTooltip("Tile maps name their groups; one that is called otherwise is missing in them");
        String kind = word("kind", TileSetDocument.KINDS, TileSetDocument.kind(group));
        if (kind != null) {
            set(at, "kind", new JsonValue(kind));
        }
        String collider = word("collider", TileSetDocument.COLLIDERS, group.getString("collider", "box"));
        if (collider != null) {
            set(at, "collider", new JsonValue(collider));
        }
        ImGui.setItemTooltip("what is solid: a box over the whole place, the model's triangles, or nothing");
        String nav = word("nav", NAV, group.getString("nav", kindWalks(group) ? "walk" : "block"));
        if (nav != null) {
            set(at, "nav", new JsonValue(nav));
        }
        ImGui.setItemTooltip("what it is to those who find their way");
        boolean floor = kindWalks(group);
        String key = floor || TileSetDocument.isWall(group) ? "thickness" : "height";
        f1[0] = group.getFloat(key, key.equals("height") ? TileSetDocument.storey(document.content()) : 0.2f);
        if (ImGui.dragFloat(key, f1, 0.01f, 0.01f, 100f, "%.2f")) {
            set(at, key, number(Math.max(0.01f, f1[0])));
        }
        ImGui.setItemTooltip("of its box, in metres");
        List<JsonValue> pieces = TileSetDocument.pieces(group);
        for (int i = 0; i < pieces.size(); i++) {
            ImGui.pushID("piece" + i);
            piece(at, i, group, pieces.get(i));
            ImGui.popID();
        }
        if (ImGui.button("Add piece...")) {
            ImGui.openPopup("addPiece");
        }
        if (ImGui.beginPopup("addPiece")) {
            String model = texts.chooseAsset(texts.ids("model"));
            if (model != null) {
                String role = TileSetDocument.roles(group).get(0);
                changes.change("add" + document.revision(), "Add a piece",
                        root -> TileSetDocument.withNewPiece(root, at, role, model));
            }
            ImGui.endPopup();
        }
    }

    private static boolean kindWalks(JsonValue group) {
        return TileSetDocument.kind(group).equals("floor");
    }

    private void piece(int group, int at, JsonValue of, JsonValue piece) {
        String model = piece.getString("model", "");
        String role = TileSetDocument.role(of, piece);
        String name = piece.getString("name", "");
        ImGui.separator();
        picture(of, role);
        ImGui.sameLine();
        if (model.isEmpty() || texts.pictures == null || !ImGui.isRectVisible(PICTURE, PICTURE)
                || !texts.pictures.draw(model, PICTURE)) {
            ImGui.dummy(PICTURE, PICTURE);
        }
        ImGui.sameLine();
        boolean more = ImGui.treeNode("more", role + (name.isEmpty() ? "" : " \"" + name + "\"") + "\n"
                + MapDocument.stem(model));
        String now = word("role", TileSetDocument.roles(of), role);
        if (now != null) {
            set(group, at, "role", new JsonValue(now));
        }
        if (!more) {
            return;
        }
        String chosen = texts.pick("piece model " + group + " " + at, "model", model, "model", null, () -> { });
        if (chosen != null && !chosen.isBlank() && !chosen.trim().equals(model)) {
            set(group, at, "model", new JsonValue(chosen.trim()));
        }
        String called = texts.text("piece name " + group + " " + at, "name", name);
        if (called != null && !called.trim().equals(name)) {
            set(group, at, "name", called.isBlank() ? null : new JsonValue(called.trim()));
        }
        ImGui.setItemTooltip("A piece with a name can be set by hand; tile maps keep it by this name");
        whole[0] = Math.round(piece.getFloat("weight", 1f));
        if (ImGui.dragInt("weight", whole, 0.05f, 1, 1000)) {
            set(group, at, "weight", new JsonValue((long) Math.max(1, Math.min(1000, whole[0]))));
        }
        ImGui.setItemTooltip("Of several pieces with the same role, how often this one is taken");
        JsonValue turn = piece.get("turn");
        String turned = word("turn", TURNS, turn == null ? "0" : turn.isString() ? turn.asString()
                : Integer.toString(Math.floorMod(Math.round(turn.asFloat()), 360)));
        if (turned != null) {
            set(group, at, "turn", turned.equals("0") ? null : turned.equals("any") ? new JsonValue("any")
                    : new JsonValue(Long.parseLong(turned)));
        }
        ImGui.setItemTooltip("so that the model faces as its role's picture; any: by chance");
        JsonValue offset = piece.get("offset");
        for (int i = 0; i < 3; i++) {
            f3[i] = offset == null ? 0f : offset.getFloat(i);
        }
        if (ImGui.dragFloat3("offset", f3, 0.01f)) {
            boolean none = f3[0] == 0f && f3[1] == 0f && f3[2] == 0f;
            set(group, at, "offset", none ? null : PrefabPanel.array(MapDocument.rounded(f3[0]),
                    MapDocument.rounded(f3[1]), MapDocument.rounded(f3[2])));
        }
        ImGui.setItemTooltip("from the middle of its place, in metres, for models whose own middle is elsewhere");
        JsonValue size = piece.get("size");
        two[0] = size == null ? 1 : Math.round(size.getFloat(0));
        two[1] = size == null ? 1 : Math.round(size.getFloat(1));
        if (ImGui.dragInt2("size", two, 0.05f, 1, 16)) {
            JsonValue value = new JsonValue(JsonValue.ValueType.array);
            value.addChild(new JsonValue((long) Math.max(1, two[0])));
            value.addChild(new JsonValue((long) Math.max(1, two[1])));
            set(group, at, "size", two[0] <= 1 && two[1] <= 1 ? null : value);
        }
        ImGui.setItemTooltip("in cells, for stairs and other pieces that are larger than one");
        String standard = "as the group";
        List<String> colliders = new ArrayList<>(List.of(standard));
        colliders.addAll(TileSetDocument.COLLIDERS);
        String collider = word("collider", colliders, piece.getString("collider", standard));
        if (collider != null) {
            set(group, at, "collider", collider.equals(standard) ? null : new JsonValue(collider));
        }
        String prefab = piece.getString("prefab", "");
        String brought = texts.pick("piece prefab " + group + " " + at, "prefab", prefab, "prefab", null, () -> { });
        if (brought != null && !brought.trim().equals(prefab)) {
            set(group, at, "prefab", brought.isBlank() ? null : new JsonValue(brought.trim()));
        }
        boolean opens = piece.getBoolean("opens", false);
        if (kindWalks(of) && ImGui.checkbox("cuts the floor above", opens)) {
            set(group, at, "opens", opens ? null : new JsonValue(true));
        }
        if (ImGui.button("Remove piece")) {
            changes.change("-piece" + document.revision(), "Remove a piece",
                    root -> TileSetDocument.withoutPiece(root, group, at));
        }
        ImGui.treePop();
    }

    private static String word(String label, List<String> words, String now) {
        String out = null;
        if (ImGui.beginCombo(label, now)) {
            for (String each : words) {
                if (ImGui.selectable(each, each.equals(now)) && !each.equals(now)) {
                    out = each;
                }
            }
            ImGui.endCombo();
        }
        return out;
    }

    /** What a role means, seen from above with -Z at the top. */
    private static void picture(JsonValue group, String role) {
        ImDrawList out = ImGui.getWindowDrawList();
        float x = ImGui.getCursorScreenPosX();
        float y = ImGui.getCursorScreenPosY();
        int back = ImGui.getColorU32(0.2f, 0.22f, 0.26f, 1f);
        int plain = ImGui.getColorU32(0.45f, 0.5f, 0.58f, 1f);
        int its = ImGui.getColorU32(1f, 0.75f, 0.25f, 1f);
        out.addRectFilled(x, y, x + PICTURE, y + PICTURE, back);
        int index = TileSetDocument.roles(group).indexOf(role);
        float s = PICTURE / 3f;
        if (index >= 0 && TileSetDocument.isWall(group)) {
            float c = PICTURE / 2f;
            float w = PICTURE / 12f;
            int ways = WALL_PICTURES[index];
            boolean whole = index == 0 || index > 4;
            int colour = whole ? its : plain;
            out.addRectFilled(x + c - w, y + ((ways & 1) != 0 ? 0f : c), x + c + w, y + c,
                    (ways & 1) != 0 ? colour : 0);
            out.addRectFilled(x + c, y + c - w, x + ((ways & 2) != 0 ? PICTURE : c), y + c + w, colour);
            out.addRectFilled(x + c - w, y + c, x + c + w, y + ((ways & 4) != 0 ? PICTURE : c), colour);
            out.addRectFilled(x + ((ways & 8) != 0 ? 0f : c), y + c - w, x + c, y + c + w, colour);
            if (!whole) {
                out.addRectFilled(x + c - 2f * w, y + c - 2f * w, x + c + 2f * w, y + c + 2f * w, its);
            } else if (index > 4) {   // the hole of a door or window
                float half = index == 5 ? s * 0.6f : s * 0.35f;
                out.addRectFilled(x + c - half, y + c - w, x + c + half, y + c + w, back);
            }
        } else if (index >= 0) {
            for (int i = 0; i < 9; i++) {
                if (CELL_PICTURES[index].charAt(i) == '#') {
                    float px = x + i % 3 * s;
                    float py = y + i / 3 * s;
                    out.addRectFilled(px + 0.5f, py + 0.5f, px + s - 0.5f, py + s - 0.5f, i == 4 ? its : plain);
                }
            }
        }
        ImGui.dummy(PICTURE, PICTURE);
        ImGui.setItemTooltip(role);
    }
}
