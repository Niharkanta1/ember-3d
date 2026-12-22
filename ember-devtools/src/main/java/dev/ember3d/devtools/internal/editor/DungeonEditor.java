package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.core.Log;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.DungeonBuild;
import dev.ember3d.kit.procgen.DungeonBuilder;
import dev.ember3d.kit.procgen.DungeonCheck;
import dev.ember3d.kit.procgen.DungeonEdit;
import dev.ember3d.kit.procgen.DungeonFile;
import dev.ember3d.kit.procgen.DungeonGenerator;
import dev.ember3d.kit.procgen.DungeonLayout;
import dev.ember3d.kit.procgen.DungeonRules;
import dev.ember3d.kit.procgen.ProcgenException;
import dev.ember3d.render.Model;
import dev.ember3d.scene3d.RoomGrid;
import dev.ember3d.scene3d.RoomModule;
import dev.ember3d.scene3d.RoomModules;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.type.ImBoolean;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * The open dungeon (F3-112): its rules and rooms in the panel, its plan, and the built dungeon in the scene.
 *
 * <p>A dungeon that is only thrown is kept as its seed, so it follows the rules at once. As soon as something is drawn
 * or pinned the file has the layout itself.
 */
final class DungeonEditor {

    private static final Log LOG = Log.get("editor");
    private static final String WINDOW = "Dungeon###editorComponents";
    private static final float LABEL_WIDTH = 110f;
    private static final List<String> PLACES = List.of("start", "far", "aside", "near", "any");
    private static final List<String> SPOTS = List.of("any", "wall", "middle");
    private static final int MOST_LINES = 12;

    private final DungeonDocument document;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final PrefabPanel texts;
    private final MaterialEditor.Changes changes;
    final DungeonPlanView plan = new DungeonPlanView(this);

    private World world;
    private int root = World.NONE;
    private int shownRevision = -1;
    private int shownGeneration = -1;
    private DungeonRules rules;             // null while they are wrong
    private DungeonGenerator generator;
    private DungeonLayout layout;           // the last good one
    private List<String> faults = List.of();        // of the rules or the layout
    private List<DungeonCheck.Problem> wrong = List.of();
    private DungeonCheck.Way way;
    private float cell = 2f;
    private float high = 3f;

    private DungeonBuild build;
    private DungeonLayout built;
    private int builtGeneration;
    private String notBuilt;
    private int shownStorey = -1;
    private boolean begins;

    DungeonPlanView.Tool tool = DungeonPlanView.Tool.SELECT;
    int storey;
    int room = -1;
    int stairs = -1;
    int turns;
    String module;
    boolean showWay = true;
    /** Why the last change could not be made; null for none. */
    String said;

    private final List<Long> tried = new ArrayList<>();
    private int triedAt = -1;
    private boolean askMap;
    private final int[] one = new int[1];
    private final int[] two = new int[2];
    private final float[] f1 = new float[1];
    private String newRole = "";

    DungeonEditor(DungeonDocument document, Assets assets, PrefabLibrary prefabs, PrefabPanel texts,
            MaterialEditor.Changes changes) {
        this.document = document;
        this.assets = assets;
        this.prefabs = prefabs;
        this.texts = texts;
        this.changes = changes;
    }

    DungeonDocument document() {
        return document;
    }

    /** The dungeon that is shown; null until the rules are right for the first time. */
    DungeonLayout layout() {
        return layout;
    }

    DungeonCheck.Way way() {
        return way;
    }

    float cell() {
        return cell;
    }

    float storeyHeight() {
        return high;
    }

    /** Everything that is wrong, the rules first. */
    List<String> problems() {
        List<String> out = new ArrayList<>(faults);
        wrong.forEach(p -> out.add(p.text()));
        if (notBuilt != null) {
            out.add(notBuilt);
        }
        return out;
    }

    /** What keeps it from being played; a room that cannot be reached does not. */
    List<String> stops() {
        List<String> out = new ArrayList<>(faults);
        if (notBuilt != null) {
            out.add(notBuilt);
        }
        return out;
    }

    boolean isWrong(int room) {
        return wrong.stream().anyMatch(p -> p.room() == room);
    }

    Set<Integer> kept() {
        return DungeonDocument.kept(document.content());
    }

    List<String> modules() {
        return rules == null ? List.of() : rules.modules();
    }

    /** How many cells the chosen room made by hand takes as it is turned now. */
    int[] moduleSize() {
        RoomModule its = module == null || generator == null ? null : generator.module(module);
        boolean across = (turns & 1) == 0;
        return its == null ? new int[] {1, 1} : new int[] {across ? its.width() : its.depth(),
            across ? its.depth() : its.width()};
    }

    String title(DungeonLayout.Room r) {
        return "Room " + r.index() + ", " + (r.name() == null ? r.role() : r.name() + " (" + r.role() + ")");
    }

    // ---- What is shown ----

    int show(World world) {
        this.world = world;
        root = world.create();
        world.setName(root, document.id());
        world.add(root, new Transform());
        follow();
        begins = false;
        return root;
    }

    /** True once when there is something to see for the first time. */
    boolean hasBegun() {
        boolean now = begins;
        begins = false;
        return now;
    }

    /** Reads the file again when it has changed. The last good dungeon stays while something is wrong. */
    void follow() {
        if (shownRevision == document.revision() && shownGeneration == assets.generation()) {
            return;
        }
        shownRevision = document.revision();
        shownGeneration = assets.generation();
        JsonValue file = document.content();
        try {
            rules = null;
            rules = DungeonRules.parse(file, document.id());
            JsonValue set = TileView.isTileSet(assets, rules.tiles().set())
                    ? assets.get(rules.tiles().set(), JsonValue.class) : null;
            cell = set == null ? 2f : TileSetDocument.cell(set);
            high = set == null ? 3f : TileSetDocument.storey(set);
            generator = new DungeonGenerator(rules, new RoomModules(assets, cell));
            begins |= layout == null;
            layout = file.has(DungeonDocument.LAYOUT) ? DungeonFile.read(generator, file.get(DungeonDocument.LAYOUT))
                    : generator.generate(seed());
            faults = List.of();
            wrong = DungeonCheck.check(layout);
            way = DungeonCheck.way(layout);
        } catch (ProcgenException e) {
            faults = e.problems().isEmpty() ? List.of(e.getMessage()) : e.problems();
        } catch (RuntimeException e) {   // a room made by hand that cannot be read
            LOG.debug("The dungeon cannot be shown: " + e);
            faults = List.of(String.valueOf(e.getMessage()));
        }
        if (layout != null) {
            storey = Math.min(storey, layout.storeys() - 1);
            room = room < layout.rooms().size() ? room : -1;
            stairs = stairs < layout.stairs().size() ? stairs : -1;
        }
        if (module != null && !modules().contains(module)) {
            module = null;
        }
    }

    /** Builds the dungeon in the scene when it has changed. @param now also while the mouse is held */
    void build(boolean now) {
        if (layout == null || built == layout && builtGeneration == assets.generation()
                || !now && ImGui.isMouseDown(0)) {
            return;
        }
        built = layout;
        builtGeneration = assets.generation();
        DungeonBuild next = null;
        try {
            next = new DungeonBuilder(assets, prefabs).begin(world, layout, null);
            next.step(Long.MAX_VALUE);
            notBuilt = null;
        } catch (RuntimeException e) {
            LOG.debug("The dungeon cannot be built: " + e);
            notBuilt = e instanceof ProcgenException p && !p.problems().isEmpty() ? String.join("\n", p.problems())
                    : e.getMessage();
            return;
        }
        if (build != null) {
            build.unload();
        }
        build = next;
        shownStorey = -1;
        hide();
    }

    /** Hides the storeys above the one in the plan. */
    void hide() {
        if (build == null || shownStorey == storey) {
            return;
        }
        shownStorey = storey;
        IntArray its = new IntArray();
        for (int s = 0; s < built.storeys(); s++) {
            its.clear();
            build.entities(s, its);
            for (int i = 0; i < its.size; i++) {
                show(its.get(i), s <= storey);
            }
        }
    }

    private void show(int entity, boolean visible) {
        Model model = world.get(entity, Model.class);
        if (model != null) {
            model.visible = visible;
        }
        IntArray below = new IntArray();
        world.transforms().getChildren(entity, below);
        for (int i = 0; i < below.size; i++) {
            show(below.get(i), visible);
        }
    }

    void extent(BoundingBox out) {
        out.inf();
        if (layout != null) {
            for (DungeonLayout.Room r : layout.rooms()) {
                out.ext(new Vector3(r.x() * cell, r.storey() * high, r.z() * cell));
                out.ext(new Vector3((r.x() + r.width()) * cell, (r.storey() + 1) * high, (r.z() + r.depth()) * cell));
            }
        }
        if (!out.isValid()) {
            out.ext(new Vector3());
            out.ext(new Vector3(20f, high, 20f));
        }
    }

    void leave() {
        if (build != null) {
            build.unload();
            build = null;
            built = null;
        }
    }

    // ---- Seeds ----

    long seed() {
        JsonValue its = document.content().get(DungeonDocument.EDITOR);
        return its == null ? 1L : its.getLong("seed", 1L);
    }

    /** Throws the dungeon again; rooms that are pinned stay. */
    void generate(long seed) {
        said = null;
        if (rules == null) {
            said = "Put the rules right first";
            return;
        }
        if (tried.isEmpty()) {
            tried.add(seed());
            triedAt = 0;
        }
        if (tried.get(triedAt) != seed) {
            while (tried.size() > triedAt + 1) {
                tried.remove(tried.size() - 1);
            }
            tried.add(seed);
            triedAt++;
        }
        throwAgain(seed);
    }

    private void throwAgain(long seed) {
        Set<Integer> kept = kept();
        if (kept.isEmpty()) {
            changes.change("generate" + document.revision(), "Dungeon " + seed, root -> DungeonDocument.with(
                    DungeonDocument.with(root, null, DungeonDocument.LAYOUT), new JsonValue(seed),
                    DungeonDocument.EDITOR, "seed"));
        } else {
            try {
                DungeonLayout next = generator.generate(seed, layout, kept);
                Set<Integer> now = new TreeSet<>();
                for (int i = 0; i < kept.size(); i++) {
                    now.add(i);   // those that stay are the first ones
                }
                room = kept.contains(room) ? new ArrayList<>(kept).indexOf(room) : -1;
                store("Dungeon " + seed, next, now, seed);
            } catch (ProcgenException e) {
                said = String.join("\n", e.problems().isEmpty() ? List.of(e.getMessage()) : e.problems());
            }
        }
        follow();
    }

    /** Back and forward through the seeds that were tried. */
    void tried(int by) {
        if (triedAt + by >= 0 && triedAt + by < tried.size()) {
            triedAt += by;
            throwAgain(tried.get(triedAt));
        }
    }

    private void store(String label, DungeonLayout next, Collection<Integer> kept, long seed) {
        JsonValue text = new JsonReader().parse(DungeonFile.text(next, ""));
        JsonValue keep = new JsonValue(JsonValue.ValueType.array);
        kept.forEach(i -> keep.addChild(new JsonValue((long) i)));
        changes.change("layout" + document.revision(), label, root -> {
            JsonValue out = DungeonDocument.with(root, text, DungeonDocument.LAYOUT);
            out = DungeonDocument.with(out, kept.isEmpty() ? null : keep, DungeonDocument.EDITOR, "keep");
            return DungeonDocument.with(out, new JsonValue(seed), DungeonDocument.EDITOR, "seed");
        });
    }

    // ---- By hand ----

    /** Changes the layout; what cannot be done is said and changes nothing. */
    boolean edit(String label, Consumer<DungeonEdit> how) {
        return edit(label, how, kept());
    }

    private boolean edit(String label, Consumer<DungeonEdit> how, Collection<Integer> kept) {
        said = null;
        if (rules == null || !faults.isEmpty()) {
            said = "Put the rules right first";
            return false;
        }
        try {
            DungeonEdit edit = new DungeonEdit(rules, layout);
            how.accept(edit);
            store(label, edit.done(), kept, seed());
        } catch (IllegalArgumentException e) {
            said = e.getMessage();
            return false;
        }
        follow();
        return true;
    }

    /** Begins with nothing but rock. */
    void clear() {
        said = null;
        if (rules != null) {
            room = -1;
            stairs = -1;
            storey = 0;
            store("Draw by hand", new DungeonEdit(rules).done(), Set.of(), seed());
            follow();
        }
    }

    void pin(int room) {
        Set<Integer> kept = kept();
        boolean on = kept.add(room);
        if (!on) {
            kept.remove(room);
        }
        edit((on ? "Pin room " : "Unpin room ") + room, e -> { }, kept);
    }

    void removeSelected() {
        if (room >= 0) {
            int gone = room;
            Set<Integer> kept = new TreeSet<>();
            for (int each : kept()) {
                if (each != gone) {
                    kept.add(each > gone ? each - 1 : each);
                }
            }
            if (edit("Remove room " + gone, e -> e.removeRoom(gone), kept)) {
                room = -1;
            }
        } else if (stairs >= 0) {
            int gone = stairs;
            if (edit("Remove stairs", e -> e.removeStairs(gone))) {
                stairs = -1;
            }
        }
    }

    /** The side of the cell a place is in that is nearest to it. */
    static int nearestSide(float x, float z) {
        float fx = x - (float) Math.floor(x);
        float fz = z - (float) Math.floor(z);
        float least = Math.min(Math.min(fx, 1f - fx), Math.min(fz, 1f - fz));
        return least == fx ? RoomGrid.MINUS_X : least == 1f - fx ? RoomGrid.PLUS_X
                : least == fz ? RoomGrid.MINUS_Z : RoomGrid.PLUS_Z;
    }

    /** What the mouse did in the plan, from where it was pressed to where it was let go, counted in cells. */
    void act(DungeonPlanView.Tool tool, float fromX, float fromZ, float toX, float toZ, boolean ctrl) {
        if (layout == null) {
            return;
        }
        int x0 = (int) Math.floor(fromX);
        int z0 = (int) Math.floor(fromZ);
        int x1 = (int) Math.floor(toX);
        int z1 = (int) Math.floor(toZ);
        int at = nodeAt(x0, z0);
        switch (tool) {
            case SELECT -> select(at, x1 - x0, z1 - z0);
            case ROOM -> addRoom(x0, z0, x1, z1);
            case CELLS -> cells(at, x0, z0, x1, z1, !ctrl);
            case CORRIDOR -> {
                int to = nodeAt(x1, z1);
                if (at == NOTHING || to == NOTHING) {
                    said = "A corridor goes from a room or stairs to another";
                } else {
                    edit("Dig a corridor", e -> e.join(at, to));
                }
            }
            case DOOR -> {
                int side = nearestSide(toX, toZ);
                boolean there = inside(x1, z1) && layout.edge(x1, z1, side, storey) == DungeonLayout.Edge.DOOR;
                edit(there ? "Remove a door" : "Add a door", e -> e.setDoor(x1, z1, side, storey, !there));
            }
            case STAIRS -> {
                if (edit("Add stairs", e -> e.addStairs(storey, x1, z1, turns))) {
                    stairs = layout.stairs().size() - 1;
                    room = -1;
                }
            }
        }
    }

    private static final int NOTHING = Integer.MIN_VALUE;

    private boolean inside(int x, int z) {
        return x >= 0 && z >= 0 && x < layout.width() && z < layout.depth();
    }

    /** A room's index, -1 - that of stairs, or {@link #NOTHING}. */
    private int nodeAt(int x, int z) {
        if (!inside(x, z)) {
            return NOTHING;
        }
        int cell = layout.at(x, z, storey);
        return cell < 0 ? cell : layout.roomAt(x, z, storey) >= 0 ? layout.roomAt(x, z, storey) : NOTHING;
    }

    private void select(int at, int byX, int byZ) {
        room = at >= 0 ? at : -1;
        stairs = at < 0 && at != NOTHING ? -1 - at : -1;
        if (room >= 0 && (byX != 0 || byZ != 0)) {
            int its = room;
            edit("Move room " + its, e -> e.moveRoom(its, byX, byZ));
        }
    }

    private void addRoom(int x0, int z0, int x1, int z1) {
        String start = rules == null ? "" : rules.roles().stream()
                .filter(r -> r.place() == DungeonRules.Place.START).findFirst().orElseThrow().role();
        RoomModule its = module == null || generator == null ? null : generator.module(module);
        boolean done = edit("Add a room", e -> {
            if (its != null) {
                e.addModule(storey, x1, z1, turns, its);
            } else {
                e.addRoom(storey, Math.min(x0, x1), Math.min(z0, z1), Math.abs(x1 - x0) + 1, Math.abs(z1 - z0) + 1,
                        layout.start() < 0 ? start : rules.fill());
            }
        });
        if (done) {
            room = layout.rooms().size() - 1;
            stairs = -1;
        }
    }

    /** Adds the cells of a box to a room, from it outwards, or takes them. */
    private void cells(int at, int x0, int z0, int x1, int z1, boolean of) {
        if (at < 0) {
            said = "Begin in a room";
            return;
        }
        List<int[]> left = new ArrayList<>();
        for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) {
            for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) {
                if (inside(x, z) && (layout.roomAt(x, z, storey) == at) != of) {
                    left.add(new int[] {x, z});
                }
            }
        }
        room = at;
        edit(of ? "Add cells" : "Take cells", e -> {
            IllegalArgumentException last = null;
            int before = left.size();
            for (int had = -1; had != left.size() && !left.isEmpty();) {
                had = left.size();
                for (int i = left.size() - 1; i >= 0; i--) {
                    try {
                        e.setCell(at, left.get(i)[0], left.get(i)[1], of);
                        left.remove(i);
                    } catch (IllegalArgumentException each) {   // perhaps after others
                        last = each;
                    }
                }
            }
            if (left.size() == before && last != null) {
                throw last;
            }
            e.dig(storey);
        });
    }

    // ---- The panel ----

    /** Draws the panel and the plan. @return true when it is to be turned into a map */
    boolean draw(boolean panel) {
        askMap = false;
        plan.draw();
        hide();
        if (!panel) {
            return false;
        }
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            texts.beginTexts();
            ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
            seeds();
            state();
            if (layout != null && room >= 0) {
                roomPart(layout.room(room));
            }
            if (ImGui.collapsingHeader("Rules")) {
                rulesPart();
            }
            if (ImGui.collapsingHeader("Roles")) {
                rolesPart();
            }
            if (ImGui.collapsingHeader("Contents")) {
                contentsPart();
            }
            if (ImGui.collapsingHeader("Tiles and prefabs")) {
                tilesPart();
            }
            ImGui.popItemWidth();
            texts.endTexts();
        }
        ImGui.end();
        return askMap;
    }

    private void seeds() {
        String typed = texts.text("dungeon seed", "seed", Long.toString(seed()));
        if (typed != null && typed.trim().matches("-?[0-9]{1,18}")) {
            generate(Long.parseLong(typed.trim()));
        }
        if (ImGui.button("Generate")) {
            generate(seed());
        }
        ImGui.setItemTooltip("Throws the dungeon of this seed; pinned rooms stay, what else was drawn goes");
        ImGui.sameLine();
        if (ImGui.button("Next seed")) {
            generate(seed() + 1);
        }
        ImGui.sameLine();
        ImGui.beginDisabled(triedAt <= 0);
        if (ImGui.button("<")) {
            tried(-1);
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("the seed before");
        ImGui.sameLine();
        ImGui.beginDisabled(triedAt + 1 >= tried.size());
        if (ImGui.button(">")) {
            tried(1);
        }
        ImGui.endDisabled();
        if (ImGui.button("Draw by hand")) {
            clear();
        }
        ImGui.setItemTooltip("Takes all rooms away, to draw them in the plan");
        ImGui.sameLine();
        ImGui.beginDisabled(layout == null || !faults.isEmpty());
        askMap = ImGui.button("Turn into a map...");
        ImGui.endDisabled();
        ImGui.setItemTooltip("Writes a tile map and a map with everything in it, to go on by hand");
    }

    private void state() {
        for (String each : faults) {
            red(each);
        }
        if (notBuilt != null) {
            red(notBuilt);
        }
        if (said != null) {
            red(said);
        }
        if (layout == null) {
            return;
        }
        int lines = 0;
        for (DungeonCheck.Problem p : wrong) {
            if (++lines > MOST_LINES) {
                ImGui.textDisabled("and " + (wrong.size() - MOST_LINES) + " more");
                break;
            }
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.5f, 0.4f, 1f);
            if (ImGui.selectable(p.text() + "##problem" + lines, p.room() >= 0 && p.room() == room)) {
                look(p.room());
            }
            ImGui.popStyleColor();
        }
        if (wrong.isEmpty() && faults.isEmpty()) {
            ImGui.textDisabled(layout.rooms().size() + " rooms, all can be reached");
        }
        ImBoolean on = new ImBoolean(showWay);
        if (ImGui.checkbox("##way", on)) {
            showWay = on.get();
        }
        ImGui.setItemTooltip("Shows in the plan the way from the start past the keys to the end");
        ImGui.sameLine();
        ImGui.textWrapped(DungeonPlanView.text(way, cell));
    }

    /** Chooses a room and shows its storey. */
    void look(int room) {
        if (room >= 0 && room < layout.rooms().size()) {
            this.room = room;
            stairs = -1;
            storey = layout.room(room).storey();
        }
    }

    private static void red(String text) {
        ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
        ImGui.textWrapped(text);
        ImGui.popStyleColor();
    }

    private List<String> roleNames() {
        Set<String> out = new LinkedHashSet<>();
        out.add(document.content().getString("fill", "normal"));
        for (JsonValue v : DungeonDocument.list(document.content(), "roles")) {
            out.add(v.getString("role", ""));
        }
        return new ArrayList<>(out);
    }

    private void roomPart(DungeonLayout.Room r) {
        ImGui.separatorText("Room " + r.index() + ": " + r.width() + " x " + r.depth() + " cells, storey "
                + r.storey());
        int its = r.index();
        String name = texts.text("dungeon room name " + its, "name", r.name() == null ? "" : r.name());
        if (name != null && !name.trim().equals(r.name() == null ? "" : r.name())) {
            edit("Name room " + its, e -> e.setName(its, name.trim()));
        }
        String role = word("role", roleNames(), r.role());
        if (role != null) {
            edit("Role of room " + its, e -> e.setRole(its, role));
        }
        String lock = texts.text("dungeon room lock " + its, "lock", r.lock() == null ? "" : r.lock());
        if (lock != null && !lock.trim().equals(r.lock() == null ? "" : r.lock())) {
            edit("Lock room " + its, e -> e.setLock(its, lock.trim()));
        }
        ImGui.setItemTooltip("The tag of the key that opens all doors of this room; empty: none");
        ImBoolean pinned = new ImBoolean(kept().contains(its));
        if (ImGui.checkbox("pinned", pinned)) {
            pin(its);
        }
        ImGui.setItemTooltip("Stays with its shape, role and contents when the dungeon is thrown again");
        Set<String> tags = new TreeSet<>();
        layout.rooms().forEach(each -> {
            if (each.lock() != null) {
                tags.add(each.lock());
            }
        });
        for (String tag : tags) {
            boolean here = layout.keys().stream().anyMatch(k -> k.room() == its && k.tag().equals(tag));
            if (!here && ImGui.button("Put " + tag + " here")) {
                edit("Move " + tag, e -> e.setKey(its, tag));
            } else if (here) {
                ImGui.text(tag + " is here");
            }
        }
        if (!tags.isEmpty()) {
            if (ImGui.button("Throw the keys")) {
                edit("Throw the keys", e -> e.throwKeys(System.nanoTime()));
            }
            ImGui.setItemTooltip("Puts a key for every lock where it is reached without it");
        }
        long things = layout.contents().stream().filter(c -> c.room() == its).count();
        ImGui.text(things + " things");
        ImGui.sameLine();
        if (ImGui.button("Throw again")) {
            edit("Contents of room " + its, e -> e.throwContents(its, System.nanoTime()));
        }
        ImGui.setItemTooltip("Fills this room by the table of its role");
        for (int i = 0; i < layout.corridors().size(); i++) {
            DungeonLayout.Corridor c = layout.corridors().get(i);
            if (c.from() != its && c.to() != its) {
                continue;
            }
            int other = c.from() == its ? c.to() : c.from();
            int which = i;
            ImGui.text("Corridor to " + (other >= 0 ? "room " + other : "stairs " + (-1 - other)));
            ImGui.sameLine();
            if (ImGui.smallButton("Remove##corridor" + i)) {
                edit("Remove a corridor", e -> e.removeCorridor(which));
                break;
            }
        }
        if (ImGui.button("Remove room")) {
            removeSelected();
        }
    }

    // ---- The rules ----

    private void set(String label, JsonValue value, Object... path) {
        changes.change("rule " + List.of(path), "Change " + label, root -> DungeonDocument.with(root, value, path));
    }

    private static JsonValue whole(int value) {
        return new JsonValue((long) value);
    }

    private static JsonValue pair(int a, int b) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        out.addChild(whole(a));
        out.addChild(whole(b));
        return out;
    }

    private void number(String label, int now, int least, int most, String help, Object... path) {
        one[0] = now;
        if (ImGui.sliderInt(label, one, least, most)) {
            set(label, whole(Math.max(least, Math.min(most, one[0]))), path);
        }
        ImGui.setItemTooltip(help);
    }

    private void range(String label, JsonValue now, int standardA, int standardB, int least, int most, String help,
            Object... path) {
        two[0] = now == null ? standardA : now.isArray() ? now.getInt(0) : now.asInt();
        two[1] = now == null ? standardB : now.isArray() ? now.getInt(1) : now.asInt();
        int a = two[0];
        if (ImGui.sliderInt2(label, two, least, most)) {
            boolean first = two[0] != a;   // the other one gives way
            int low = first ? two[0] : Math.min(two[0], two[1]);
            int high = first ? Math.max(two[0], two[1]) : two[1];
            set(label, low == high ? whole(low) : pair(low, high), path);
        }
        ImGui.setItemTooltip(help);
    }

    private void share(String label, double now, String help, Object... path) {
        f1[0] = (float) now;
        if (ImGui.sliderFloat(label, f1, 0f, 1f, "%.2f")) {
            set(label, new JsonValue(Math.round(Math.max(0f, Math.min(1f, f1[0])) * 100f) / 100.0), path);
        }
        ImGui.setItemTooltip(help);
    }

    private void rulesPart() {
        JsonValue file = document.content();
        JsonValue size = file.get("size");
        two[0] = size == null || size.size < 2 ? 32 : size.getInt(0);
        two[1] = size == null || size.size < 2 ? 32 : size.getInt(1);
        if (ImGui.sliderInt2("size", two, 8, 128)) {
            set("size", pair(Math.max(8, Math.min(256, two[0])), Math.max(8, Math.min(256, two[1]))), "size");
        }
        ImGui.setItemTooltip("in cells, width and depth");
        number("storeys", file.getInt("storeys", 1), 1, DungeonRules.MAX_STOREYS, "one above the other", "storeys");
        range("rooms", file.get("rooms"), 6, 9, 1, 100, "how many, at least and at most", "rooms");
        range("room size", file.get("roomSize"), 4, 8, DungeonRules.MIN_ROOM, 32, "in cells, each way", "roomSize");
        number("corridor", file.getInt("corridor", 2), 1, DungeonRules.MAX_CORRIDOR, "how wide, in cells", "corridor");
        number("border", file.getInt("border", file.getInt("corridor", 2)), 1, 12,
                "cells between rooms, at least as many as a corridor is wide", "border");
        share("loops", file.getDouble("loops", 0.15), "how many of the other corridors are dug too: more ways round",
                "loops");
        JsonValue up = file.get("stairs");
        if (file.getInt("storeys", 1) > 1) {
            range("stairs", up == null ? null : up.get("count"), 1, 1, 1, 8, "between two storeys", "stairs", "count");
            number("stairs length", up == null ? 2 : up.getInt("length", 2), 1, 8,
                    "in cells; as long as the piece of the tile set", "stairs", "length");
        }
        ImGui.text("Rooms made by hand");
        List<JsonValue> modules = DungeonDocument.list(file, "modules");
        for (int i = 0; i < modules.size(); i++) {
            ImGui.bulletText(modules.get(i).asString());
            ImGui.sameLine();
            if (ImGui.smallButton("Remove##module" + i)) {
                remove("a room made by hand", "modules", i);
                return;
            }
        }
        String added = add("Add a room...", "map");
        if (added != null) {
            set("rooms made by hand", new JsonValue(added), "modules", modules.size());
        }
        if (!modules.isEmpty()) {
            share("their share", file.getDouble("moduleShare", 0.25), "of the rooms without a role", "moduleShare");
        }
    }

    private void remove(String what, Object... path) {
        changes.change("remove" + document.revision(), "Remove " + what,
                root -> DungeonDocument.with(root, null, path));
    }

    /** A button with a list of assets; what was chosen, or null. @param kind map: every map, as rooms are maps */
    private String add(String label, String kind) {
        if (ImGui.button(label)) {
            ImGui.openPopup(label);
        }
        String chosen = null;
        if (ImGui.beginPopup(label)) {
            chosen = kind.equals("map") ? texts.chooseAsset(assets.ids().stream()
                    .filter(id -> Editor.isMap(assets, id)).sorted().toList()) : texts.chooseAsset(texts.ids(kind));
            ImGui.endPopup();
        }
        return chosen;
    }

    private void rolesPart() {
        List<JsonValue> roles = DungeonDocument.list(document.content(), "roles");
        for (int i = 0; i < roles.size(); i++) {
            JsonValue r = roles.get(i);
            String name = r.getString("role", "");
            ImGui.pushID("role" + i);
            boolean open = ImGui.treeNode("role", name);
            if (open) {
                String now = texts.text("dungeon role " + i, "name", name);
                if (now != null && !now.isBlank() && !now.trim().equals(name)) {
                    set("a role's name", new JsonValue(now.trim()), "roles", i, "role");
                }
                String place = word("place", PLACES, r.getString("place", "any"));
                if (place != null) {
                    set("place", new JsonValue(place), "roles", i, "place");
                }
                ImGui.setItemTooltip("far: as far from the start as there is one; aside: where only one way leads");
                boolean start = "start".equals(r.getString("place", "any"));
                if (!start) {
                    range("count", r.get("count"), 1, 1, 0, 20, "how many rooms", "roles", i, "count");
                }
                range("size", r.get("size"), 4, 8, DungeonRules.MIN_ROOM, 32, "in cells, each way", "roles", i,
                        "size");
                if (document.content().getInt("storeys", 1) > 1) {
                    one[0] = r.getInt("storey", -1);
                    if (ImGui.sliderInt("storey", one, -1, document.content().getInt("storeys", 1) - 1)) {
                        set("storey", one[0] < 0 ? null : whole(one[0]), "roles", i, "storey");
                    }
                    ImGui.setItemTooltip("-1: any");
                }
                if (!start) {
                    String lock = texts.text("dungeon role lock " + i, "lock", r.getString("lock", ""));
                    if (lock != null && !lock.trim().equals(r.getString("lock", ""))) {
                        set("lock", lock.isBlank() ? null : new JsonValue(lock.trim()), "roles", i, "lock");
                    }
                    ImGui.setItemTooltip("The tag of the key that opens its doors; the key comes somewhere before");
                    if (ImGui.button("Remove role")) {
                        remove(name, "roles", i);
                    }
                }
                ImGui.treePop();
            }
            ImGui.popID();
        }
        String typed = texts.text("dungeon new role", "new role", newRole);
        newRole = typed == null ? newRole : typed.trim();
        ImGui.beginDisabled(newRole.isEmpty() || roleNames().contains(newRole));
        if (ImGui.button("Add role")) {
            JsonValue role = new JsonValue(JsonValue.ValueType.object);
            role.addChild("role", new JsonValue(newRole));
            set("the roles", role, "roles", roles.size());
            newRole = "";
        }
        ImGui.endDisabled();
    }

    private void contentsPart() {
        JsonValue all = document.content().get("contents");
        for (String role : roleNames()) {
            List<JsonValue> its = all == null ? List.of() : DungeonDocument.list(all, role);
            if (!ImGui.treeNode("contents " + role, role + " (" + its.size() + ")")) {
                continue;
            }
            for (int i = 0; i < its.size(); i++) {
                ImGui.pushID(i);
                content(role, i, its.get(i));
                ImGui.popID();
            }
            String added = add("Add a prefab...", "prefab");
            if (added != null) {
                JsonValue entry = new JsonValue(JsonValue.ValueType.object);
                entry.addChild("prefab", new JsonValue(added));
                set("the contents", entry, "contents", role, its.size());
            }
            ImGui.sameLine();
            if (ImGui.button("Add loot")) {
                JsonValue entry = new JsonValue(JsonValue.ValueType.object);
                entry.addChild("loot", new JsonValue("loot.table"));
                set("the contents", entry, "contents", role, its.size());
            }
            ImGui.treePop();
        }
        if (document.content().has(DungeonDocument.LAYOUT) && ImGui.button("Throw all contents again")) {
            edit("Throw all contents", e -> e.throwContents(-1, System.nanoTime()));
        }
    }

    private void content(String role, int i, JsonValue c) {
        String key = "dungeon content " + role + " " + i;
        JsonValue prefab = c.get("prefab");
        if (prefab != null && prefab.isArray()) {
            ImGui.textWrapped("one of " + String.join(", ", prefab.asStringArray()));
        } else if (prefab != null) {
            String chosen = texts.pick(key, "prefab", prefab.asString(), "prefab", null, () -> { });
            if (chosen != null && !chosen.isBlank() && !chosen.trim().equals(prefab.asString())) {
                set("a prefab", new JsonValue(chosen.trim()), "contents", role, i, "prefab");
            }
        } else {
            String loot = texts.text(key, "loot", c.getString("loot", ""));
            if (loot != null && !loot.isBlank() && !loot.trim().equals(c.getString("loot", ""))) {
                set("loot", new JsonValue(loot.trim()), "contents", role, i, "loot");
            }
        }
        range("count", c.get("count"), 1, 1, 0, 20, "how many in a room", "contents", role, i, "count");
        share("chance", c.getDouble("chance", 1.0), "that they are there at all", "contents", role, i, "chance");
        String at = word("at", SPOTS, c.getString("at", "any"));
        if (at != null) {
            set("the place", new JsonValue(at), "contents", role, i, "at");
        }
        if (ImGui.button("Remove")) {
            remove("contents", "contents", role, i);
        }
        ImGui.separator();
    }

    private void tilesPart() {
        JsonValue file = document.content();
        String set = file.get("tiles").getString("set", "");
        List<String> sets = assets.ids().stream().filter(id -> TileView.isTileSet(assets, id)).sorted().toList();
        String chosen = word("tile set", sets, set);
        if (chosen != null) {
            set("the tile set", new JsonValue(chosen), "tiles", "set");
        }
        for (String part : List.of("floor", "corridor", "wall", "stairs")) {
            name(file.get("tiles"), part, "the group of the tile set for it", "tiles", part);
        }
        for (String part : List.of("door", "locked", "stairsPiece")) {
            name(file.get("tiles"), part, "the name of the piece", "tiles", part);
        }
        JsonValue its = file.get("prefabs");
        for (String part : List.of("door", "locked", "key")) {
            String now = its == null ? "" : its.getString(part, "");
            String text = texts.pick("dungeon prefab " + part, part + " prefab", now, "prefab", null, () -> { });
            if (text != null && !text.trim().equals(now)) {
                set("a prefab", text.isBlank() ? null : new JsonValue(text.trim()), "prefabs", part);
            }
        }
    }

    private void name(JsonValue of, String part, String help, Object... path) {
        String now = of.getString(part, "");
        String text = texts.text("dungeon tiles " + part, part, now);
        if (text != null && !text.trim().equals(now)) {
            set(part, text.isBlank() ? null : new JsonValue(text.trim()), path);
        }
        ImGui.setItemTooltip(help + "; empty: as its name says");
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
}
