package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.GameProject;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Renderer;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.scene3d.LevelNode;
import dev.ember3d.scene3d.RoomModuleException;
import dev.ember3d.scene3d.RoomModules;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The open map in the editor (F3-058): its view, what is selected, placing, and the Map, Object and Place panels. The
 * {@link Editor} owns undo, saving, the camera and the handles.
 */
final class MapEditor {

    /** Takes a change the panels or handles ask for; calls with the same key in a row are one change. */
    interface Changes {
        void change(String key, String label, UnaryOperator<MapDocument.State> change);
    }

    /** What the panels need of the editor beside changes. */
    interface Scene {
        /** Moves the camera to the selection. */
        void look();

        /** Runs an action when a text in use counts, so that it goes to the object it was typed for. */
        void settle(Runnable action);
    }

    private static final Color ALSO_SELECTED = new Color(1f, 0.75f, 0.2f, 1f);
    private static final Color CELLS = new Color(0.3f, 0.9f, 1f, 1f);
    private static final Color SOCKET = new Color(1f, 0.5f, 0.9f, 1f);
    private static final float LIFT = 0.05f;   // above the floor, metres
    private static final String NONE = "none";
    private static final int MAX_BOXES = 500;   // around selected objects
    private static final List<String> COLLIDERS = List.of("box", "circle");

    private final EngineContext context;
    private final Renderer renderer;
    private final PrefabLibrary previews;
    private final Schema schema;
    private final MapDocument document;
    private final Changes changes;
    private final PrefabPanel components;
    private final IntMap<String> shapeProblems;   // by entity, why its shape cannot be drawn (F3-062)
    private final float cell;        // the game's room cells in metres, 0 for none (F3-059)
    private final PlacePanel place;  // a hand-made place on generated ground (F3-090)
    private final HierarchyPanel hierarchy;
    private final Scene scene;
    private MapTree tree;   // of the document's state; see tree()
    private int mapDock;

    private World world;         // the editor's, while it is open
    private MapView view;
    private int shownRevision;
    private int checkedRevision;
    private List<String> problems = List.of();
    /** Why the environment cannot be shown, or null. */
    private String environmentProblem;

    /** Numbers of the selected objects; the last one is the main one, which has the handles and the panel. */
    private final List<Integer> selected = new ArrayList<>();

    /** What is being placed: its keys without name and position; null while nothing is. */
    private JsonValue placing;
    private String placingName;
    private int ghost = World.NONE;
    private final Vector3 at = new Vector3();
    private final float[] height = new float[1];

    private final ImString socketTag = new ImString("door", 64);
    private final float[] socketWidth = new float[1];
    private final ImInt whole = new ImInt();
    private final float[] f1 = new float[1];
    private final IntArray ids = new IntArray();
    private final Transform edge = new Transform();
    private final Vector3 out = new Vector3();

    private final ImString placeFilter = new ImString(64);
    private final ImString tag = new ImString("player", 64);
    private final float[] f3 = new float[3];
    private final BoundingBox box = new BoundingBox();
    private final Matrix4 matrix = new Matrix4();

    private String overOf;       // the prefab the schema below is for
    private int overGeneration;
    private JsonValue overData;
    private Schema over;

    MapEditor(EngineContext context, Renderer renderer, PrefabLibrary previews, Schema schema, MapDocument document,
            float cell, IntMap<String> shapeProblems, Changes changes, Scene scene, GameProject project) {
        this.shapeProblems = shapeProblems;
        this.place = new PlacePanel(context, project, document, changes);
        this.cell = cell;
        this.context = context;
        this.renderer = renderer;
        this.previews = previews;
        this.schema = schema;
        this.document = document;
        this.changes = changes;
        this.scene = scene;
        this.hierarchy = new HierarchyPanel(this, previews, changes);
        this.components = new PrefabPanel(context.assets(), schema, null, this::changeComponents);
    }

    /** The place's checks over its sample ground, as the Check button runs them (F3-090). */
    List<String> checkPlace() {
        return place.check();
    }

    MapDocument document() {
        return document;
    }

    /** Parents, children and places in the map as it is now (F3-104). */
    MapTree tree() {
        if (tree == null || tree.state() != document.state()) {
            tree = new MapTree(document.state());
        }
        return tree;
    }

    HierarchyPanel hierarchy() {
        return hierarchy;
    }

    boolean isBroken(int number) {
        return view.isBroken(number);
    }

    Collection<String> baseNames() {
        return view.baseNames();
    }

    /** The environment the map is shown in, its own or the base's, or null. */
    String environment() {
        return document.state().environment() == null ? view.baseEnvironment() : document.state().environment();
    }

    void look() {
        scene.look();
    }

    /** The editor has opened: shows the map in its world. */
    void enter(World world) {
        this.world = world;
        view = new MapView(world, new LevelLoader(context.assets(), previews), document);
        shownRevision = document.revision() - 1;
        checkedRevision = document.revision() - 1;
        place.enter(world);
        follow();
    }

    /** The editor has closed or opens something else. */
    void leave() {
        stopPlacing();
        place.leave();
        if (view != null) {
            view.clear();
        }
        view = null;
        world = null;
    }

    /** Makes everything again: the base or a prefab was changed on disk. */
    void assetsChanged() {
        stopPlacing();
        view.clear();
        place.leave();
        place.enter(world);
        overOf = null;
        hierarchy.assetsChanged();
        shownRevision = document.revision() - 1;
        checkedRevision = document.revision() - 1;
    }

    /** Shows the document as it is now. */
    void follow() {
        if (shownRevision != document.revision()) {
            shownRevision = document.revision();
            view.follow(tree());
            showEnvironment();
            selected.removeIf(number -> tree().item(number) == null);
        }
        place.follow();
    }

    /** Shows the world in the map's environment or its base's (F3-072); one that cannot be shown is a problem. */
    private void showEnvironment() {
        String id = environment();
        environmentProblem = null;
        try {
            renderer.environment().show(id);
        } catch (RuntimeException e) {
            environmentProblem = e.getMessage();
            renderer.environment().show(null);
        }
    }

    /** Asks the game's loader about the whole map, when it has changed since. */
    void check() {
        if (checkedRevision != document.revision()) {
            checkedRevision = document.revision();
            Set<String> all = new LinkedHashSet<>(view.problems());
            all.addAll(roomProblems());
            all.addAll(place.problems());
            if (environmentProblem != null && document.state().environment() != null
                    && context.assets().contains(document.state().environment())) {   // the loader names an unknown one
                all.add(environmentProblem);
            }
            problems = List.copyOf(all);
        }
    }

    List<String> problems() {
        return problems;
    }

    // ---- Rooms (F3-059) ----

    /** What the game's room reader says about a map that is a room, or has sockets. */
    private List<String> roomProblems() {
        if (cell <= 0f || MapRoom.of(document.state(), view.baseRoom()) == null
                && document.state().items().stream().noneMatch(MapRoom::isSocket)) {
            return List.of();
        }
        try {
            new RoomModules(context.assets(), cell).read(document.id(), document.json());
            return List.of();
        } catch (RoomModuleException e) {
            return e.problems();
        }
    }

    /** The state after a change, with the sockets it concerns on the edges of the room's cells. */
    MapDocument.State snapped(MapDocument.State before, MapDocument.State after) {
        return MapRoom.snapped(before, after, view.baseRoom(), cell);
    }

    private void roomSection() {
        if (!ImGui.collapsingHeader("Room for the world generator###mapRoom")) {
            return;
        }
        if (cell <= 0f) {
            ImGui.textDisabled("This game has no rooms: set EditorOptions.roomCell");
            return;
        }
        MapRoom room = MapRoom.of(document.state(), view.baseRoom());
        if (room == null) {
            if (ImGui.button("Make this a room")) {
                setRoom("make", "Make this a room", MapRoom.NEW);
            }
            return;
        }
        if (room.number() < 0) {
            ImGui.textDisabled("From the base, until you change it here");
        }
        ImGui.pushID("room");
        ImGui.pushItemWidth(150f);
        String role = components.text("room role", "role", room.role());
        if (role != null && !role.isBlank()) {
            setRoom("role", "Change the room", new MapRoom(-1, role.trim(), room.width(), room.depth(), room.weight(),
                    room.tags()));
        }
        whole.set(room.width());
        if (ImGui.inputInt("width", whole)) {
            setRoom("width", "Change the room", new MapRoom(-1, room.role(), cells(whole.get()), room.depth(),
                    room.weight(), room.tags()));
        }
        ImGui.setItemTooltip("cells of " + cell + " m along X; cell 0 has the origin in its middle");
        whole.set(room.depth());
        if (ImGui.inputInt("depth", whole)) {
            setRoom("depth", "Change the room", new MapRoom(-1, room.role(), room.width(), cells(whole.get()),
                    room.weight(), room.tags()));
        }
        ImGui.setItemTooltip("cells of " + cell + " m along Z");
        f1[0] = room.weight();
        if (ImGui.dragFloat("weight", f1, 0.01f, 0.001f, 100f)) {
            setRoom("weight", "Change the room", new MapRoom(-1, room.role(), room.width(), room.depth(),
                    Math.max(0.001f, f1[0]), room.tags()));
        }
        ImGui.setItemTooltip("how often the generator takes it among the rooms of its role");
        String tags = components.text("room tags", "tags", room.tags());
        if (tags != null) {
            setRoom("tags", "Change the room", new MapRoom(-1, room.role(), room.width(), room.depth(), room.weight(),
                    tags.trim()));
        }
        ImGui.popItemWidth();
        ImGui.setNextItemWidth(70f);
        ImGui.inputText("##socketTag", socketTag);
        ImGui.sameLine();
        ImGui.setNextItemWidth(60f);
        ImGui.dragFloat("m wide", socketWidth, 0.05f, 0f, cell);
        ImGui.sameLine();
        String tag = socketTag.get().trim();
        ImGui.beginDisabled(tag.isEmpty() || !room.hasSize());
        if (ImGui.button("Door socket")) {
            JsonValue keys = new JsonValue(JsonValue.ValueType.object);
            keys.addChild("properties", MapRoom.socket(tag, socketWidth[0]));
            startPlacing(keys, tag);
        }
        ImGui.endDisabled();
        ImGui.popID();
    }

    private static int cells(int wanted) {
        return Math.max(1, Math.min(RoomModules.MAX_CELLS, wanted));
    }

    /** Writes the settings to the map's room object, which is made when there is none. */
    private void setRoom(String key, String label, MapRoom room) {
        JsonValue base = view.baseRoom();
        JsonValue keys = new JsonValue(JsonValue.ValueType.object);
        keys.addChild("properties", room.properties(null));
        MapDocument.Item made = document.make(MapDocument.freeName(document.state(), view.baseNames(), "room"), keys);
        changes.change("room " + key, label, state -> {
            MapRoom now = MapRoom.of(state, base);
            MapDocument.Item item = now == null || now.number() < 0 ? null : state.item(now.number());
            return state.with(item == null ? made
                    : item.with("properties", room.properties(MapDocument.value(item.json(), "properties"))));
        });
    }

    /** Grows the box by the room's cells, for looking at the whole room. */
    void extendByRoom(BoundingBox all) {
        MapRoom room = cell <= 0f ? null : MapRoom.of(document.state(), view.baseRoom());
        if (room != null && room.hasSize()) {
            all.ext(-cell / 2f, 0f, -cell / 2f);
            all.ext((room.width() - 0.5f) * cell, 0f, (room.depth() - 0.5f) * cell);
        }
    }

    /** The room's cells on the floor, and an arrow out of the room with the opening for each socket. */
    private void roomShapes() {
        MapRoom room = cell <= 0f ? null : MapRoom.of(document.state(), view.baseRoom());
        DebugOverlay debug = context.debug();
        if (room != null && room.hasSize()) {
            float x0 = -cell / 2f;
            float x1 = x0 + room.width() * cell;
            float z1 = x0 + room.depth() * cell;
            for (int i = 0; i <= room.width(); i++) {
                debug.line(x0 + i * cell, LIFT, x0, x0 + i * cell, LIFT, z1, CELLS);
            }
            for (int j = 0; j <= room.depth(); j++) {
                debug.line(x0, LIFT, x0 + j * cell, x1, LIFT, x0 + j * cell, CELLS);
            }
        }
        ids.clear();
        world.entities(ids);
        for (int i = 0; i < ids.size; i++) {
            LevelNode node = world.get(ids.get(i), LevelNode.class);
            if (node != null && node.properties.contains("\"socket\"")) {
                JsonValue width = MapDocument.value(new JsonReader().parse(node.properties), "width");
                socketShape(debug, world.get(ids.get(i), Transform.class),
                        width != null && width.isNumber() ? width.asFloat() : 0f);
            }
        }
    }

    private void socketShape(DebugOverlay debug, Transform t, float opening) {
        Vector3 p = t.position;
        out.set(0f, 0f, 1f);
        t.rotation.transform(out);
        float y = p.y + LIFT;
        float side = opening > 0f ? opening / 2f : 0.5f;
        debug.line(p.x - out.z * side, y, p.z + out.x * side, p.x + out.z * side, y, p.z - out.x * side, SOCKET);
        float x = p.x + out.x * 1.5f;
        float z = p.z + out.z * 1.5f;
        debug.line(p.x, y, p.z, x, y, z, SOCKET);
        debug.line(x, y, z, x - (out.x - out.z) * 0.4f, y, z - (out.z + out.x) * 0.4f, SOCKET);
        debug.line(x, y, z, x - (out.x + out.z) * 0.4f, y, z - (out.z - out.x) * 0.4f, SOCKET);
    }

    // ---- Selection ----

    MapDocument.Item main() {
        return selected.isEmpty() ? null : tree().item(selected.get(selected.size() - 1));
    }

    /** The main object's entity, or {@link World#NONE}. */
    int mainEntity() {
        MapDocument.Item main = main();
        return main == null ? World.NONE : view.entity(main.number());
    }

    int number(int entity) {
        return entity == World.NONE ? -1 : view.number(entity);
    }

    List<Integer> selection() {
        return List.copyOf(selected);
    }

    /** Selects one object, or with {@code also} adds or removes it; -1 clears the selection. */
    void select(int number, boolean also) {
        if (!also) {
            selected.clear();
        }
        if (number >= 0 && !selected.remove((Integer) number)) {
            selected.add(number);
        }
    }

    /** Selects these objects; the last one is the main one. */
    void choose(List<Integer> numbers) {
        Runnable action = () -> {
            stopPlacing();
            selected.clear();
            selected.addAll(numbers);
        };
        if (ImGui.getIO().getWantTextInput()) {
            scene.settle(action);
        } else {
            action.run();
        }
    }

    boolean isSelected(int number) {
        return selected.contains(number);
    }

    void selectAll() {
        selected.clear();
        document.state().items().forEach(item -> selected.add(item.number()));
    }

    /** Deletes the selection and what is below it. */
    void deleteSelection() {
        if (!selected.isEmpty()) {
            Set<Integer> gone = tree().withBelow(selected);
            String below = gone.size() == selected.size() ? "" : " and " + (gone.size() - selected.size()) + " below";
            changes.change("delete", "Delete " + what() + below, state -> state.without(gone));
        }
    }

    /** Puts the selection into a new group and selects that. */
    void groupSelection() {
        if (!selected.isEmpty()) {
            List<Integer> inside = selection();
            JsonValue none = new JsonValue(JsonValue.ValueType.object);
            MapDocument.Item group = document.make(
                    MapDocument.freeName(document.state(), view.baseNames(), "group"), none);
            changes.change("group", "Group " + what(), state -> new MapTree(state).grouped(inside, group));
            hierarchy.open(List.of(group.number()));
            select(group.number(), false);
        }
    }

    /** Makes the main object the parent of the other selected ones, which stay where they are. */
    void parentSelection() {
        if (selected.size() > 1) {
            List<Integer> children = List.copyOf(selected.subList(0, selected.size() - 1));
            MapDocument.Item parent = main();
            changes.change("parent", "Set the parent to " + parent.name(),
                    state -> new MapTree(state).reparented(children, parent.number()));
            hierarchy.open(List.of(parent.number()));
        }
    }

    /** Takes the selected objects out of their parents; they stay where they are. */
    void freeSelection() {
        List<Integer> children = selection();
        changes.change("free", "Clear the parent of " + what(), state -> new MapTree(state).freed(children));
    }

    /** The selection and what is below it as text for the clipboard, or null when nothing is selected. */
    String copied() {
        return selected.isEmpty() ? null : MapDocument.clip(document.state(), selected);
    }

    /** Adds the objects of a copied text, where they were, and selects them; false when it has none. */
    boolean paste(String text) {
        List<MapDocument.Item> items = document.adopted(MapDocument.clipped(text), view.baseNames());
        if (items.isEmpty()) {
            return false;
        }
        changes.change("paste", "Paste " + (items.size() == 1 ? items.get(0).name() : items.size() + " objects"),
                state -> state.withAll(items));
        selectAdded(items);
        return true;
    }

    /** Selects those of new objects that are not below another new one. */
    private void selectAdded(List<MapDocument.Item> items) {
        stopPlacing();
        selected.clear();
        tree().topmost(items.stream().map(MapDocument.Item::number).toList())
                .forEach(item -> selected.add(item.number()));
    }

    /** Copies the selection and what is below it in place, and selects the copies. */
    void duplicateSelection() {
        if (selected.isEmpty()) {
            return;
        }
        List<MapDocument.Item> copies = document.copies(tree().withBelow(selected), view.baseNames());
        changes.change("duplicate", "Duplicate " + what(), state -> state.withAll(copies));
        selectAdded(copies);
    }

    /** The selection for a label: a name, or how many. */
    String what() {
        return selected.size() == 1 ? main().name() : selected.size() + " objects";
    }

    // ---- Placing ----

    boolean isPlacing() {
        return placing != null;
    }

    private void startPlacing(String key, String value, String name) {
        JsonValue keys = new JsonValue(JsonValue.ValueType.object);
        if (key != null) {
            keys.addChild(key, new JsonValue(value));
        }
        startPlacing(keys, name);
    }

    private void startPlacing(JsonValue keys, String name) {
        stopPlacing();
        placing = keys;
        placingName = name;
        ghost = view.load(document.make("placing", placing));
        if (ghost == World.NONE) {
            ghost = world.create();
            world.add(ghost, new Transform());
        }
        selected.clear();
    }

    void stopPlacing() {
        if (ghost != World.NONE) {
            world.destroy(ghost);
            ghost = World.NONE;
        }
        placing = null;
    }

    /** Moves what is being placed under the mouse. {@code step} is the grid in metres, 0 for none. */
    void movePlacing(Ray ray, float step) {
        if (placing == null || Math.abs(ray.direction.y) < 1e-4f) {
            return;
        }
        float distance = (height[0] - ray.origin.y) / ray.direction.y;
        if (distance <= 0f || distance > 1000f) {
            return;   // the plane is not under the mouse
        }
        at.set(ray.direction).scl(distance).add(ray.origin);
        at.y = height[0];
        if (step > 0f) {
            at.x = Math.round(at.x / step) * step;
            at.z = Math.round(at.z / step) * step;
        }
        MapDocument.Item item = document.make("placing", placing).withNumbers("position", at.x, at.y, at.z);
        MapRoom room = MapRoom.of(document.state(), view.baseRoom());
        Transform t = world.get(ghost, Transform.class);
        if (MapRoom.isSocket(item) && room != null && room.hasSize()) {
            room.onEdge(item, cell).pose(edge);
            t.rotation.set(edge.rotation);
            t.teleport(edge.position);
        } else {
            t.teleport(at);
        }
    }

    /** Puts one down; placing goes on. */
    void place() {
        String name = MapDocument.freeName(document.state(), view.baseNames(), placingName);
        MapDocument.Item item = document.make(name, placing).withNumbers("position", at.x, at.y, at.z);
        changes.change("place " + item.number(), "Place " + name, state -> state.with(item));
        select(item.number(), false);
    }

    // ---- The world ----

    /** The entities of the selection and of what is below it. */
    IntArray selectedEntities() {
        IntArray out = new IntArray();
        for (int number : tree().withBelow(selected)) {
            int entity = view.entity(number);
            if (entity != World.NONE) {
                out.add(entity);
            }
        }
        return out;
    }

    /** Boxes around what is selected and what is below it, and the room; the dev tools draw the main one's. */
    void shapes() {
        roomShapes();
        place.shapes();
        int main = mainEntity();
        IntArray entities = selectedEntities();
        for (int i = 0; i < Math.min(entities.size, MAX_BOXES); i++) {
            int entity = entities.get(i) == main ? World.NONE : entities.get(i);
            if (entity != World.NONE && renderer.picking().localBounds(world, entity, box, matrix)) {
                context.debug().box(box, matrix, ALSO_SELECTED);
            }
        }
    }

    // ---- Panels ----

    void draw() {
        components.beginTexts();
        if (hierarchy.hasPlace()) {
            hierarchy.draw(0);
            mapPanel();
        } else {   // a layout from before there was one: beside the Map panel
            mapPanel();
            hierarchy.draw(mapDock);
        }
        objectPanel();
        components.endTexts();
        placePanel();
    }

    private void mapPanel() {
        ImGui.setNextWindowPos(10f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(300f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Map###editorMap")) {
            MapDocument.State state = document.state();
            ImGui.text("Base: " + (state.base() == null ? "none" : state.base()));
            ImGui.sameLine();
            if (ImGui.smallButton("Change")) {
                ImGui.openPopup("base");
            }
            if (ImGui.beginPopup("base")) {
                List<String> ids = new ArrayList<>(List.of("(none)"));
                ids.addAll(bases(context.assets()));
                String chosen = components.choose(ids);
                if (chosen != null) {
                    String base = chosen.equals("(none)") ? null : chosen;
                    changes.change("base", "Change the base", s -> s.withBase(base));
                }
                ImGui.endPopup();
            }
            ImGui.text("Environment: " + (state.environment() != null ? state.environment()
                    : view.baseEnvironment() != null ? view.baseEnvironment() + " (the base's)" : "none"));
            ImGui.sameLine();
            if (ImGui.smallButton("Change##environment")) {
                ImGui.openPopup("environment");
            }
            if (ImGui.beginPopup("environment")) {
                List<String> ids = new ArrayList<>(List.of("(none)"));
                for (String id : context.assets().ids()) {
                    if ("environment".equals(context.assets().type(id)) && context.assets().isLoaded(id)) {
                        ids.add(id);
                    }
                }
                String chosen = components.choose(ids);
                if (chosen != null) {
                    String environment = chosen.equals("(none)") ? null : chosen;
                    changes.change("environment", "Change the environment", s -> s.withEnvironment(environment));
                }
                ImGui.endPopup();
            }
            if (!problems.isEmpty() && ImGui.collapsingHeader(problems.size() + " problem(s)###mapProblems",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                for (String problem : problems) {
                    ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
                    ImGui.textWrapped(problem);
                    ImGui.popStyleColor();
                }
            }
            roomSection();
            place.section();
            mapDock = ImGui.getWindowDockID();
        }
        ImGui.end();
    }

    /** What an object is, for a list. */
    static String asset(MapDocument.Item item) {
        String kind = item.kind();
        return kind.equals("marker") ? kind : kind.equals("spawn") ? "spawn " + item.text(kind) : item.text(kind);
    }

    private void objectPanel() {
        ImGui.setNextWindowPos(10f, 450f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 260f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Object###editorObject")) {
            MapDocument.Item item = main();
            if (item == null) {
                ImGui.textDisabled("Click an object, or several with Shift");
            } else {
                if (selected.size() > 1) {
                    ImGui.textDisabled(selected.size() + " selected; this is the last one:");
                }
                ImGui.pushID(item.number());
                ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 80f));
                name(item);
                kind(item);
                parent(item);
                numbers(item, "position", 0.05f);
                numbers(item, "rotation", 0.5f);
                numbers(item, "scale", 0.02f);
                if (!item.kind().equals("prefab")) {
                    word(item, "collider", COLLIDERS);
                    for (String key : previews.registry().levelWords()) {   // "body" in a game with physics (F3-062)
                        word(item, key, previews.registry().levelWord(key).values());
                    }
                }
                ImGui.popItemWidth();
                String problem = shapeProblems.get(view.entity(item.number()));
                if (problem != null) {
                    ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
                    ImGui.textWrapped(problem);
                    ImGui.popStyleColor();
                }
                ImGui.separator();
                overrides(item);
                ImGui.separator();
                properties(item);
                ImGui.popID();
            }
        }
        ImGui.end();
    }

    private void name(MapDocument.Item item) {
        String text = components.text("name", "name", item.name());
        String name = text == null ? "" : text.trim();
        if (!name.isEmpty() && !name.equals(item.name())) {
            boolean taken = view.baseNames().contains(name)
                    || document.state().items().stream().anyMatch(other -> other.name().equals(name));
            String free = taken ? MapDocument.freeName(document.state(), view.baseNames(), name) : name;
            changes.change("name" + item.number(), "Rename " + item.name(),
                    state -> new MapTree(state).renamed(item.number(), free));
        }
    }

    /** The object the pose below is relative to (F3-104). */
    private void parent(MapDocument.Item item) {
        MapDocument.Item now = tree().parent(item.number());
        ImGui.text("parent: " + (now != null ? now.name() : item.parent().isEmpty() ? NONE
                : item.parent() + " (cannot be used)"));
        ImGui.sameLine();
        if (ImGui.smallButton("Change##parent")) {
            ImGui.openPopup("parent");
        }
        if (ImGui.beginPopup("parent")) {
            List<String> names = new ArrayList<>(List.of("(none)"));
            for (MapDocument.Item each : tree().state().items()) {
                if (each.number() != item.number() && !tree().isBelow(each.number(), item.number())) {
                    names.add(each.name());
                }
            }
            String chosen = components.choose(names);
            if (chosen != null) {
                int above = chosen.equals("(none)") ? -1 : tree().state().items().stream()
                        .filter(each -> each.name().equals(chosen)).findFirst().orElseThrow().number();
                changes.change("parent" + item.number(), "Set the parent of " + item.name(),
                        state -> new MapTree(state).reparented(List.of(item.number()), above));
            }
            ImGui.endPopup();
        }
        if (now != null) {
            JsonValue attached = MapDocument.value(item.json(), "attached");
            boolean on = attached != null && attached.isBoolean() && attached.asBoolean();
            if (ImGui.checkbox("attached", on)) {
                set(item, "attached", "Change " + item.name(), on ? null : new JsonValue(true));
            }
            ImGui.setItemTooltip("in the game it rides along when " + now.name()
                    + " moves;\nwithout it the parent only keeps order here");
            ImGui.textDisabled("relative to " + now.name() + ":");
        }
    }

    private void kind(MapDocument.Item item) {
        String kind = item.kind();
        if (kind.equals("marker")) {
            ImGui.textDisabled("a marker");
            return;
        }
        String text = components.text("kind", kind.equals("spawn") ? "spawn tag" : kind, item.text(kind));
        if (!kind.equals("spawn")) {
            ImGui.sameLine();
            if (ImGui.smallButton("...")) {
                ImGui.openPopup("asset");
            }
            if (ImGui.beginPopup("asset")) {
                String chosen = components.choose(components.ids(kind));
                text = chosen == null ? text : chosen;
                ImGui.endPopup();
            }
        }
        if (text != null && !text.isBlank()) {
            set(item, kind, "Change " + item.name(), new JsonValue(text.trim()));
        }
    }

    private void numbers(MapDocument.Item item, String key, float speed) {
        System.arraycopy(item.numbers(key), 0, f3, 0, 3);
        if (ImGui.dragFloat3(key, f3, speed)) {
            float x = f3[0];
            float y = f3[1];
            float z = f3[2];
            changes.change(key + item.number(), "Change " + item.name(),
                    state -> state.with(state.item(item.number()).withNumbers(key, x, y, z)));
        }
        if (key.equals("rotation")) {
            ImGui.setItemTooltip("yaw, pitch, roll in degrees");
        }
    }

    /** A property with fixed values, or none. */
    private void word(MapDocument.Item item, String key, List<String> values) {
        String now = item.text(key);
        if (ImGui.beginCombo(key, now.isEmpty() ? NONE : now)) {
            if (ImGui.selectable(NONE, now.isEmpty())) {
                set(item, key, "Change " + item.name(), null);
            }
            for (String each : values) {
                if (ImGui.selectable(each, each.equals(now))) {
                    set(item, key, "Change " + item.name(), new JsonValue(each));
                }
            }
            ImGui.endCombo();
        }
    }

    private void set(MapDocument.Item item, String key, String label, JsonValue value) {
        changes.change(key + item.number(), label, state -> state.with(state.item(item.number()).with(key, value)));
    }

    // ---- Overrides ----

    private void overrides(MapDocument.Item item) {
        boolean prefab = item.kind().equals("prefab");
        if (prefab && !loadOver(item.text("prefab"))) {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, "The prefab cannot be read");
            return;
        }
        Schema shown = prefab ? over : schema;
        List<String> free = new ArrayList<>();
        if (!prefab) {
            for (String name : schema.names()) {
                if (MapDocument.firstField(schema.component(name)) != null && !name.equals("Transform")
                        && !name.equals("LevelNode") && !name.equals("SpawnPoint")) {
                    free.add(name);
                }
            }
        }
        components.components(new PrefabDocument(item.name(),
                MapDocument.components(item, prefab ? overData : null), shown), shown, free);
    }

    private void changeComponents(String key, String label, UnaryOperator<JsonValue> change) {
        MapDocument.Item item = main();
        boolean prefab = item.kind().equals("prefab");
        JsonValue own = prefab ? overData : null;
        changes.change("set " + item.number() + key, label + " of " + item.name(), state -> {
            MapDocument.Item before = state.item(item.number());
            return state.with(MapDocument.withComponents(before, change.apply(MapDocument.components(before, own)),
                    prefab, schema));
        });
    }

    /** Reads the prefab whose values are the defaults now; false when there is none. */
    private boolean loadOver(String prefab) {
        if (!prefab.equals(overOf) || overGeneration != context.assets().generation()) {
            overOf = prefab;
            overGeneration = context.assets().generation();
            try {
                overData = previews.data(prefab);
                over = schema.over(overData);
            } catch (RuntimeException e) {
                over = null;
            }
        }
        return over != null;
    }

    // ---- The game's own properties ----

    private void properties(MapDocument.Item item) {
        ImGui.text("Properties for the game");
        JsonValue now = MapDocument.value(item.json(), "properties");
        JsonValue entries = now != null && now.isObject() ? now : new JsonValue(JsonValue.ValueType.object);
        ImGui.pushID("properties");
        for (JsonValue v = entries.child; v != null; v = v.next) {
            String key = v.name;
            ImGui.pushID(key);
            String text = null;
            ImGui.setNextItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 130f));
            if (v.isObject() || v.isArray()) {
                ImGui.textDisabled(key + ": " + PrefabFiles.inline(v));
            } else {
                text = components.text("property " + key, key, v.isString() ? v.asString() : PrefabFiles.inline(v));
                ImGui.setItemTooltip("text, a number, true or false");
            }
            ImGui.sameLine();
            boolean remove = ImGui.smallButton("x");
            if (remove || text != null) {
                property(item, entries, key, remove ? null : plain(text));
            }
            ImGui.popID();
        }
        components.newEntry("properties", "property", key -> MapDocument.value(entries, key) == null,
                key -> property(item, entries, key, new JsonValue("")));
        ImGui.popID();
    }

    private void property(MapDocument.Item item, JsonValue entries, String key, JsonValue value) {
        JsonValue after = PrefabPanel.with(entries, key, value);
        set(item, "properties", "Change " + item.name(), after.child == null ? null : after);
    }

    /** Typed text as a number or a switch where it is one. */
    static JsonValue plain(String text) {
        String t = text.trim();
        JsonValue parsed = t.matches("-?[0-9.]+([eE]-?[0-9]+)?|true|false")
                ? PrefabPanel.parsed(t, v -> v.isNumber() || v.isBoolean()) : null;
        return parsed != null ? parsed : new JsonValue(text);
    }

    // ---- The Place panel ----

    private void placePanel() {
        ImGui.setNextWindowPos(ImGui.getIO().getDisplaySizeX() - 290f, 450f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(280f, 260f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Place###editorPlace")) {
            if (placing != null) {
                ImGui.textColored(0.4f, 1f, 0.6f, 1f, "Click in the map; Esc stops");
            } else {
                ImGui.textDisabled("Choose what to place");
            }
            ImGui.setNextItemWidth(80f);
            ImGui.dragFloat("height, m", height, 0.05f);
            ImGui.setNextItemWidth(80f);
            ImGui.inputText("##tag", tag);
            ImGui.sameLine();
            String wantedTag = tag.get().trim();
            ImGui.beginDisabled(wantedTag.isEmpty());
            if (ImGui.button("Spawn point")) {
                startPlacing("spawn", wantedTag, wantedTag);
            }
            ImGui.endDisabled();
            ImGui.sameLine();
            if (ImGui.button("Marker")) {
                startPlacing(null, null, "marker");
            }
            ImGui.inputTextWithHint("##placeFilter", "filter", placeFilter);
            String wanted = placeFilter.get().trim().toLowerCase(Locale.ROOT);
            if (ImGui.beginChild("placeList")) {
                for (String kind : new String[] {"prefab", "model"}) {
                    for (String id : components.ids(kind)) {
                        if (id.toLowerCase(Locale.ROOT).contains(wanted)) {
                            ImGui.beginDisabled(!context.assets().isLoaded(id));
                            boolean now = placing != null && id.equals(placing.getString(kind, null));
                            if (ImGui.selectable(id, now)) {
                                startPlacing(kind, id, MapDocument.stem(id));
                            }
                            ImGui.endDisabled();
                        }
                    }
                }
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    /** Models a base can be, levels and rooms first. */
    static List<String> bases(Assets assets) {
        List<String> first = new ArrayList<>();
        Collection<String> rest = new ArrayList<>();
        for (String id : assets.ids()) {
            if ("model".equals(assets.type(id)) && assets.isLoaded(id)) {
                (id.startsWith("level.") || id.startsWith("room.") ? first : rest).add(id);
            }
        }
        first.addAll(rest);
        return first;
    }
}
