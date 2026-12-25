package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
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
import dev.ember3d.devtools.internal.PrefabJson;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.travel.MapExit;
import dev.ember3d.kit.travel.MapExitSystem;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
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
        /** Asks for the name of a new tile map, which comes into this map. */
        void newTileMap();

        /** Moves the camera to the selection. */
        void look();

        /** Runs an action when a text in use counts, so that it goes to the object it was typed for. */
        void settle(Runnable action);

        /** Asks for a name and makes a prefab of the selection. */
        void makePrefab();

        /** Takes the picture of the selected reflection probe into a file (F3-154). */
        void takeProbe();

        /** Writes changes of the main object into its prefab: the keys of its {@code set} that fit. */
        void applyToPrefab(Predicate<String> keys);

        /** Opens another map with one of its objects selected; null for none. */
        void open(String map, String object);

        /** Opens another file (F3-124). */
        void openAsset(String id);
    }

    private static final String MAP = "Map###editorMap";
    private static final String OBJECT = "Object###editorObject";
    private static final String PLACE = "Place###editorPlace";
    private static final Color ALSO_SELECTED = new Color(1f, 0.75f, 0.2f, 1f);
    private static final Color CELLS = new Color(0.3f, 0.9f, 1f, 1f);
    private static final Color SOCKET = new Color(1f, 0.5f, 0.9f, 1f);
    private static final float LIFT = 0.05f;   // above the floor, metres
    /** From where the mouse's ray begins to what is placed, metres; without perspective it begins 1000 m behind. */
    private static final float FARTHEST = 3000f;
    private static final String NONE = "none";
    private static final String EXIT = "(exit to another map)";
    /** Objects that need no prefab (F3-124), with what they are made of. */
    private static final Map<String, String> MADE = new LinkedHashMap<>();
    /** Lights are put down so many metres above what was clicked. */
    private static final float LIGHT_HEIGHT = 2.5f;
    /** And probes, so that their box stands on it. */
    private static final float PROBE_HEIGHT = 1.5f;
    private static final float FOG_HEIGHT = 1f;

    static {
        MADE.put("(point light)", "\"set\": { \"PointLight.intensity\": 10, \"PointLight.range\": 8 }");
        MADE.put("(spot light)", "\"rotation\": [0, 90, 0], "
                + "\"set\": { \"SpotLight.intensity\": 25, \"SpotLight.range\": 10 }");
        MADE.put("(sun light)", "\"rotation\": [30, 50, 0], \"set\": { \"DirectionalLight.intensity\": 3 }");
        MADE.put("(environment area)", "\"set\": { \"EnvironmentArea.halfSize\": [5, 3, 5] }");
        MADE.put("(reflection probe)", "\"set\": { \"ReflectionProbe.size\": [6, 3, 6] }");
        MADE.put("(fog volume)", "\"set\": { \"FogVolume.size\": [6, 2, 6] }");
    }
    private static final String DRAWN = "(greybox: ";
    private static final String NEW_TILES = "(new tile map)";
    private static final Set<String> NOT_MADE_BY_WORDS = Set.of("Transform", "Model", "LevelNode", "SpawnPoint");
    private static final int MAX_BOXES = 500;   // around selected objects
    private static final List<String> COLLIDERS = List.of("box", "circle");

    private boolean mapInFront;     // else the hierarchy
    private boolean placeInFront;   // else the Object panel

    private final EngineContext context;
    private final Renderer renderer;
    private final PrefabLibrary previews;
    private final Schema schema;
    private final MapDocument document;
    private final Changes changes;
    private final PrefabPanel components;
    private final IntMap<String> shapeProblems;   // by entity, why its shape cannot be drawn (F3-062)
    private final float cell;        // the game's room cells in metres, 0 for none (F3-059)
    private boolean openSections;
    private final PlacePanel place;  // a hand-made place on generated ground (F3-090)
    private final HierarchyPanel hierarchy;
    private final Scene scene;
    private MapTree tree;   // of the document's state; see tree()
    private int mapDock;

    private World world;         // the editor's, while it is open
    private MapView view;
    private int shownRevision;
    private int checkedRevision;
    private int checkedGeneration;
    private List<String> problems = List.of();
    private List<String> warnings = List.of();   // of exits; the map can be played all the same (F3-126)
    private final Greybox greybox;   // F3-170
    private final ShapeEditor shapeEditor;
    private final ModelWriter models;
    private final Exits exits;
    private final ProbeTools probes;
    private final People people;
    private final Quests quests;
    private final DayPlans dayPlans;
    private boolean askForTarget;
    private LightCount lights;
    /** Why the environment cannot be shown, or null. */
    private String environmentProblem;

    /** Numbers of the selected objects; the last one is the main one, which has the handles and the panel. */
    private final List<Integer> selected = new ArrayList<>();

    /** What nothing shows of, and what cannot be clicked, in the editor only (F3-107). */
    private final Set<Integer> hidden = new LinkedHashSet<>();
    private final Set<Integer> locked = new LinkedHashSet<>();
    private final Consumer<ObjectMarks> keepMarks;
    private boolean marksChanged;
    private boolean askToAdd;

    /** What is being placed: its keys without name and position; null while nothing is. */
    private JsonValue placing;
    private String placingName;
    private float raised;           // metres above what is under the mouse
    private int ghost = World.NONE;
    private String dragged;         // the asset that is dragged into the view (F3-106)
    private SurfacePick surface;
    private Placer placer;          // of the ghost while things stop at each other (F3-169)
    private int placerRevision;
    private boolean hasRoom;        // the ghost has been where it fits
    private final Quaternion turn = new Quaternion();
    private List<Overlaps.Pair> overlaps = List.of();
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
    private final IntArray below = new IntArray();
    private final BoundingBox box = new BoundingBox();
    private final Matrix4 matrix = new Matrix4();

    /** What the panel shows of the selected objects (F3-107), the main one first; made again when they change. */
    private List<Shown> shown = List.of();
    private Object shownOf;
    private final Map<String, PrefabTree> trees = new HashMap<>();   // of the prefabs that objects are of
    private final Map<String, Schema> overs = new HashMap<>();       // with their values as defaults, by part
    private int treesOf;
    private final Function<String, JsonValue> changed;   // files open beside this one, see MapView
    private String part = "";    // the entity of the main object's prefab whose components show (F3-105)
    private int partOf = -1;

    MapEditor(EngineContext context, Renderer renderer, PrefabLibrary previews, Schema schema, MapDocument document,
            float cell, IntMap<String> shapeProblems, Changes changes, Scene scene, GameProject project,
            Consumer<ObjectMarks> keepMarks, Function<String, JsonValue> changed, GreyboxSettings settings,
            ModelWriter models) {
        this.changed = changed;
        this.keepMarks = keepMarks;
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
        this.probes = new ProbeTools(context.assets(), renderer);
        this.exits = new Exits(context.assets(), previews);
        this.people = new People(context.assets());
        this.quests = new Quests(context.assets(), exits);
        this.dayPlans = new DayPlans(context.assets(), quests);
        components.names = this::names;
        this.greybox = new Greybox(this, settings, components, changes, context, renderer);
        this.shapeEditor = new ShapeEditor(this, changes);
        this.models = models;
    }

    Greybox greybox() {
        return greybox;
    }

    ShapeEditor shapeEditor() {
        return shapeEditor;
    }

    /** Writes greybox shapes as a model of the project. */
    interface ModelWriter {
        /** Why a new model cannot have this name, or null. */
        String problem(String name);

        void write(List<Integer> shapes, String name, boolean keep);
    }

    String modelProblem(String name) {
        return models.problem(name);
    }

    void writeModel(List<Integer> shapes, String name, boolean keep) {
        models.write(shapes, name, keep);
    }

    /** What an asset takes up, seen from its origin; null when nothing of it can be seen. */
    BoundingBox boxOf(String asset) {
        String key = "model".equals(context.assets().type(asset)) ? "model" : "prefab";
        JsonValue json = new JsonValue(JsonValue.ValueType.object);
        json.addChild(key, new JsonValue(asset));
        int made = view.load(document.make("measured", json));
        if (made == World.NONE) {
            return null;
        }
        BoundingBox out = new BoundingBox().inf();
        IntArray all = new IntArray();
        all.add(made);
        for (int i = 0; i < all.size; i++) {   // grows
            if (renderer.picking().localBounds(world, all.get(i), box, matrix)) {
                out.ext(box.mul(matrix));
            }
            world.transforms().getChildren(all.get(i), all);
        }
        view.unload(made);
        return out.isValid() ? out : null;
    }

    /** The place's checks over its sample ground, as the Check button runs them (F3-090). */
    List<String> checkPlace() {
        return place.check();
    }

    void pictures(PrefabPanel.Pictures pictures) {
        components.pictures = pictures;
    }

    /** @param files null in a game's dev build */
    void files(OpenFiles files) {
        components.files = files;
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
        view = new MapView(world, new LevelLoader(context.assets(), previews), document, context.assets(), previews,
                changed);
        shownRevision = document.revision() - 1;
        checkedRevision = document.revision() - 1;
        place.enter(world);
        greybox.enter(world, view);
        shapeEditor.enter(world);
        follow();
    }

    /** The editor has closed or opens something else. */
    void leave() {
        stopPlacing();
        shapeEditor.close();
        greybox.leave();
        if (world != null) {
            probes.clear(world);
        }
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
        greybox.leave();
        view.clear();
        place.leave();
        place.enter(world);
        trees.clear();
        overs.clear();
        shownOf = null;
        hierarchy.assetsChanged();
        shownRevision = document.revision() - 1;
        checkedRevision = document.revision() - 1;
    }

    /** Shows the document as it is now. */
    void follow() {
        if (shownRevision != document.revision()) {
            shownRevision = document.revision();
            view.hide(isShownAll() ? Set.of() : tree().withBelow(hidden), previews.registry().drawnComponents());
            view.follow(tree());
            showEnvironment();
            selected.removeIf(number -> tree().item(number) == null);
        }
        shapeEditor.follow();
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
        if (checkedRevision != document.revision() || checkedGeneration != context.assets().generation()) {
            checkedRevision = document.revision();
            checkedGeneration = context.assets().generation();
            warnings = List.of();
            lights = LightCount.of(world, (e, out) -> renderer.picking().bounds(world, e, out));
            Set<String> all = new LinkedHashSet<>(view.problems(
                    whole -> {
                        List<String> found = exits.check(whole, document.id());
                        found.addAll(people.check(whole, document.id()));
                        found.addAll(quests.check(whole, document.id()));
                        found.addAll(dayPlans.check(whole, document.id()));
                        warnings = List.copyOf(found);
                    }));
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

    /** What may be wrong with exits (F3-126), people (F3-132, F3-136) and quests (F3-134); the map can be played. */
    List<String> warnings() {
        return warnings;
    }

    // ---- Exits (F3-126) ----

    /** What the fields of an exit or of somebody to talk to can say. */
    private List<String> names(PrefabDocument of, String component, String field) {
        if (component.equals(People.COMPONENT)) {
            return people.offers(field, of);
        }
        if (component.equals(DayPlans.COMPONENT)) {
            return field.equals("id") ? dayPlans.ids() : null;
        }
        if (!component.equals(Exits.COMPONENT)) {
            return null;
        }
        if (field.equals("map")) {
            return exits.maps();
        }
        JsonValue map = of.shown(component, "map");
        return map == null || !map.isString() ? List.of() : arrivals(map.asString()).stream().map(Exits.Arrival::tag)
                .distinct().toList();
    }

    /** Of the open map as it is now, of others as they are saved. */
    private List<Exits.Arrival> arrivals(String map) {
        if (!map.equals(document.id())) {
            return exits.arrivals(map);
        }
        return document.state().items().stream().filter(item -> item.kind().equals("spawn"))
                .map(item -> new Exits.Arrival(item.text("spawn"), item.name())).toList();
    }

    private MapExit mainExit() {
        int entity = mainEntity();
        return entity == World.NONE ? null : world.get(entity, MapExit.class);
    }

    /** Opens the map that the selected exit leads to, with the arrival selected. */
    void goToTarget() {
        MapExit exit = mainExit();
        if (exit == null) {
            return;
        }
        String tag = exit.arrival.isEmpty() ? MapExitSystem.PLAYER : exit.arrival;
        String object = arrivals(exit.map).stream().filter(a -> a.tag().equals(tag)).map(Exits.Arrival::object)
                .filter(Objects::nonNull).findFirst().orElse(null);
        scene.settle(() -> scene.open(exit.map, object));
    }

    private void exitSection() {
        MapExit exit = selected.size() == 1 ? mainExit() : null;
        if (exit == null) {
            return;
        }
        ImGui.beginDisabled(exit.map.isEmpty() || !Editor.isMap(context.assets(), exit.map));
        if (ImGui.button("Go to the target")) {
            goToTarget();
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("opens the map this exit leads to, with the arrival selected");
        ImGui.separator();
    }

    /** Asks where a new exit leads; then it can be put down. */
    private void exitPopup() {
        if (askForTarget) {
            askForTarget = false;
            ImGui.openPopup("exitTarget");
        }
        if (ImGui.beginPopup("exitTarget")) {
            ImGui.textDisabled("An exit to which map? Then click where");
            String chosen = components.choose(exits.maps());
            if (chosen != null) {
                placeExit(chosen);
            }
            ImGui.endPopup();
        }
    }

    void placeExit(String map) {
        startPlacing(exits.make(map, schema), "exit-" + MapDocument.stem(map));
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

    /** For the scripted checks: opens the sections of rooms and places; false when nothing belongs there. */
    boolean sectionsForCheck() {
        openSections = true;
        return MapRoom.of(document.state(), view.baseRoom()) != null || document.state().place() != null;
    }

    /** For the scripted checks: what the check of an open place says. */
    List<String> placeForCheck() {
        return place.check();
    }

    private void roomSection() {
        if (openSections) {
            ImGui.setNextItemOpen(true);
        }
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
        document.state().items().stream().map(MapDocument.Item::number).filter(this::canPick).forEach(selected::add);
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
        List<MapDocument.Item> items = new ArrayList<>(document.adopted(MapDocument.clipped(text), view.baseNames()));
        items.removeIf(item -> hasTerrain() && item.kind().equals(MapDocument.TERRAIN));   // one is all there can be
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
    List<MapDocument.Item> duplicateSelection() {
        if (selected.isEmpty()) {
            return List.of();
        }
        List<Integer> numbers = new ArrayList<>(tree().withBelow(selected));
        numbers.removeIf(n -> tree().item(n).kind().equals(MapDocument.TERRAIN));
        if (numbers.isEmpty()) {
            return List.of();
        }
        List<MapDocument.Item> copies = document.copies(numbers, view.baseNames());
        changes.change("duplicate", "Duplicate " + what(), state -> state.withAll(copies));
        selectAdded(copies);
        return copies;
    }

    // ---- Moving together (F3-107) ----

    /** Moved objects; a wall of a greybox room takes what meets it along (F3-170). @param along whether it may */
    MapDocument.State moved(MapDocument.State state, List<Integer> numbers, PoseChange change, boolean along) {
        MapDocument.State out = MapDocument.transformed(state, numbers, change);
        return along && greybox.keepsCorners() ? RoomCorners.follow(state, out, numbers) : out;
    }

    /** The selected objects that are not locked, without those below another of them. */
    List<Integer> movable() {
        return tree().topmost(selected.stream().filter(number -> !isLocked(number)).toList()).stream()
                .map(MapDocument.Item::number).toList();
    }

    /** Where the selection is before it is moved, or null when nothing can be. */
    SceneTools.Start start() {
        List<Integer> numbers = movable();
        if (numbers.isEmpty()) {
            return null;
        }
        Vector3 middle = new Vector3();
        Transform pose = new Transform();
        for (int number : numbers) {
            middle.add(tree().pose(tree().item(number), pose).position);
        }
        if (numbers.size() > 1) {
            middle.scl(1f / numbers.size());
        }
        MapDocument.Item main = isLocked(main().number()) ? tree().item(numbers.get(numbers.size() - 1)) : main();
        tree().pose(main, pose);
        return new SceneTools.Start(middle, new Quaternion(pose.rotation), new Vector3(pose.position));
    }

    int entity(int number) {
        return view.entity(number);
    }

    // ---- Hidden and locked objects (F3-107) ----

    /** Whether the object or something above it is hidden here. */
    boolean isHidden(int number) {
        return marked(hidden, number);
    }

    boolean isLocked(int number) {
        return marked(locked, number);
    }

    private boolean marked(Set<Integer> marks, int number) {
        if (marks.isEmpty()) {
            return false;
        }
        for (MapDocument.Item item = tree().item(number); item != null; item = tree().parent(item.number())) {
            if (marks.contains(item.number())) {
                return true;
            }
        }
        return false;
    }

    private boolean isShownAll() {
        return hidden.isEmpty();
    }

    /** Whether a click in the scene may take the object. */
    boolean canPick(int number) {
        return number >= 0 && !isHidden(number) && !isLocked(number);
    }

    void setHidden(Collection<Integer> numbers, boolean hide) {
        mark(hidden, numbers, hide);
    }

    void setLocked(Collection<Integer> numbers, boolean lock) {
        mark(locked, numbers, lock);
    }

    private void mark(Set<Integer> marks, Collection<Integer> numbers, boolean on) {
        if (on ? marks.addAll(numbers) : marks.removeAll(List.copyOf(numbers))) {
            marksChanged = true;
            shownRevision = document.revision() - 1;
        }
    }

    void hideSelection() {
        setHidden(selected, true);
        selected.clear();
    }

    void hideOthers() {
        MapTree tree = tree();
        Set<Integer> shown = tree.withBelow(selected);
        for (int number : selected) {
            for (MapDocument.Item p = tree.parent(number); p != null; p = tree.parent(p.number())) {
                shown.add(p.number());   // else the selection would be hidden with it
            }
        }
        setHidden(document.state().items().stream().map(MapDocument.Item::number).filter(n -> !shown.contains(n))
                .toList(), true);
    }

    void showAll() {
        setHidden(List.copyOf(hidden), false);
    }

    void lockSelection() {
        setLocked(selected, true);
    }

    void unlockAll() {
        setLocked(List.copyOf(locked), false);
    }

    /** Takes over what was hidden and locked when the map was last open. */
    void mark(ObjectMarks marks) {
        for (MapDocument.Item item : document.state().items()) {
            if (marks.hidden().contains(item.name())) {
                hidden.add(item.number());
            }
            if (marks.locked().contains(item.name())) {
                locked.add(item.number());
            }
        }
    }

    /** Hands the marks on when they are others, by the names that the objects have now. */
    private void keepMarks() {
        if (marksChanged) {
            marksChanged = false;
            keepMarks.accept(new ObjectMarks(names(hidden), names(locked)));
        }
    }

    private List<String> names(Set<Integer> numbers) {
        return numbers.stream().map(tree()::item).filter(Objects::nonNull).map(MapDocument.Item::name).toList();
    }

    // ---- Adding (F3-107) ----

    /** Opens the list of what can be added, at the pointer. */
    void askToAdd() {
        askToAdd = true;
    }

    private void addPopup() {
        if (askToAdd) {
            askToAdd = false;
            ImGui.openPopup("addObject");
        }
        if (ImGui.beginPopup("addObject")) {
            ImGui.textDisabled("Add, then click where");
            List<String> ids = new ArrayList<>(components.ids("prefab"));
            ids.addAll(components.ids("model"));
            ids.addAll(components.ids("effect"));
            ids.removeIf(id -> !context.assets().isLoaded(id));
            for (String id : context.assets().ids()) {
                if (TileView.isTileMap(context.assets(), id) || !hasTerrain() && isTerrain(context.assets(), id)) {
                    ids.add(id);
                }
            }
            ids.add(NEW_TILES);
            ids.add("(marker)");
            ids.addAll(MADE.keySet());
            for (ShapeTool.What what : ShapeTool.What.values()) {
                ids.add(DRAWN + what.word.toLowerCase(Locale.ROOT) + ")");
            }
            if (Exits.canBeMade(schema)) {
                ids.add(EXIT);
            }
            String chosen = components.chooseAsset(ids);
            if (chosen != null && chosen.equals("(marker)")) {
                startPlacing(null, null, "marker");
            } else if (MADE.containsKey(chosen)) {
                placeMade(chosen);
            } else if (chosen != null && chosen.startsWith(DRAWN)) {
                for (ShapeTool.What what : ShapeTool.What.values()) {
                    if (chosen.equals(DRAWN + what.word.toLowerCase(Locale.ROOT) + ")")) {
                        greybox.start(what);
                    }
                }
            } else if (EXIT.equals(chosen)) {
                askForTarget = true;
            } else if (NEW_TILES.equals(chosen)) {
                scene.newTileMap();
            } else if (chosen != null && TileView.isTileMap(context.assets(), chosen)) {
                startPlacing(MapDocument.TILES, chosen, MapDocument.stem(chosen));
            } else if (chosen != null && isTerrain(context.assets(), chosen)) {
                addTerrain(chosen);
            } else if (chosen != null) {
                startPlacing(chosen);
            }
            ImGui.endPopup();
        }
        exitPopup();
    }

    // ---- Prefabs (F3-105) ----

    /** The map with the selection as a prefab that is still to be written. */
    PrefabMaker.Made madePrefab(String id) {
        MapDocument.Item group = document.make(
                MapDocument.freeName(document.state(), view.baseNames(), MapDocument.stem(id)),
                new JsonValue(JsonValue.ValueType.object));
        return PrefabMaker.make(document.state(), selection(), id, previews.version(), group, this::componentsOf,
                name -> schema.component(name) != null);
    }

    /** What an object that is no prefab consists of; what its level words make is taken from its entity. */
    private JsonValue componentsOf(MapDocument.Item item) {
        JsonValue out = MapDocument.value(MapDocument.components(item, null), "components");
        if (item.kind().equals("model")) {
            JsonValue model = MapDocument.value(out, "Model");
            JsonValue with = PrefabPanel.with(
                    model == null ? new JsonValue(JsonValue.ValueType.object) : model, "asset", new JsonValue(item.text("model")));
            out = PrefabPanel.with(out, "Model", with);
        }
        boolean words = !item.text("collider").isEmpty()
                || previews.registry().levelWords().stream().anyMatch(word -> !item.text(word).isEmpty());
        if (words && world.isAlive(view.entity(item.number()))) {
            JsonValue all = new JsonReader().parse(
                    PrefabJson.of(world, view.entity(item.number()), previews.registry())).get("components");
            for (JsonValue c = all.child; c != null; c = c.next) {
                if (!NOT_MADE_BY_WORDS.contains(c.name)) {
                    out = PrefabPanel.with(out, c.name, PrefabDocument.copy(c));
                }
            }
        }
        return out;
    }

    /** Whether an asset is the settings of a terrain (F3-113). */
    static boolean isTerrain(Assets assets, String id) {
        return "json".equals(assets.type(id)) && assets.isLoaded(id)
                && assets.get(id, JsonValue.class).isObject() && assets.get(id, JsonValue.class).has("data")
                && assets.get(id, JsonValue.class).has("layers");
    }

    /** The map's terrain, or null. */
    MapDocument.Item terrain() {
        return tree().state().items().stream().filter(i -> i.kind().equals(MapDocument.TERRAIN)).findFirst()
                .orElse(null);
    }

    private boolean hasTerrain() {
        return terrain() != null;
    }

    /** A map's terrain comes to its middle; it is not placed with the mouse. */
    void addTerrain(String id) {
        JsonValue keys = new JsonValue(JsonValue.ValueType.object);
        keys.addChild(MapDocument.TERRAIN, new JsonValue(id));
        MapDocument.Item made = document.make(MapDocument.freeName(document.state(), view.baseNames(), "terrain"),
                keys);
        changes.change("terrain", "Add the terrain", state -> state.with(made));
    }

    /** An object without a look, for what the program adds (F3-117). */
    void addMarker(String name, Vector3 at, JsonValue properties) {
        JsonValue keys = new JsonValue(JsonValue.ValueType.object);
        JsonValue position = new JsonValue(JsonValue.ValueType.array);
        for (float each : new float[] {at.x, at.y, at.z}) {
            position.addChild(new JsonValue(Math.round(each * 1000f) / 1000f));
        }
        keys.addChild("position", position);
        keys.addChild("properties", properties);
        MapDocument.Item made = document.make(MapDocument.freeName(document.state(), view.baseNames(), name), keys);
        changes.change("marker", "Add " + name, state -> state.with(made));
        selectAdded(List.of(made));
    }

    void setProperties(int number, String label, JsonValue properties) {
        changes.change("properties" + number, label, state -> state.with(state.item(number).with("properties",
                properties)));
    }

    private boolean hasTerrainSelected() {
        return selected.stream().anyMatch(n -> tree().item(n) != null
                && tree().item(n).kind().equals(MapDocument.TERRAIN));
    }

    private boolean hasTilesSelected() {
        return selected.stream().anyMatch(n -> tree().item(n) != null
                && tree().item(n).kind().equals(MapDocument.TILES));
    }

    /** The tile map that is selected last, or null. */
    MapDocument.Item tiles() {
        MapDocument.Item main = main();
        return main != null && main.kind().equals(MapDocument.TILES) ? main : null;
    }

    boolean hasPrefabSelected() {
        return selected.stream().anyMatch(n -> tree().item(n) != null && tree().item(n).kind().equals("prefab"));
    }

    /** Whether the main object changes values of its prefab. */
    boolean hasOverrides() {
        MapDocument.Item main = main();
        return main != null && main.kind().equals("prefab") && MapDocument.value(main.json(), "set") != null;
    }

    /** Takes the prefabs of the selected objects apart. */
    void unpackSelection() {
        List<Integer> numbers = selection().stream().filter(n -> tree().item(n).kind().equals("prefab"))
                .filter(n -> !view.isBroken(n)).toList();
        if (numbers.isEmpty()) {
            return;
        }
        Set<String> taken = new HashSet<>(view.baseNames());
        List<MapDocument.Item> made = new ArrayList<>();   // once, so that a repeated change has the same numbers
        MapDocument.State now = document.state();
        for (int number : numbers) {
            PrefabTree prefab = new PrefabTree(previews.data(now.item(number).text("prefab")), previews::data);
            now = PrefabMaker.unpacked(now, number, prefab, schema, wanted -> {
                String name = MapDocument.freeName(document.state(), taken, wanted);
                taken.add(name);
                made.add(document.make(name, new JsonValue(JsonValue.ValueType.object)));
                return made.get(made.size() - 1);
            });
        }
        MapDocument.State after = now;
        changes.change("unpack", "Unpack " + what(), state -> after);
        hierarchy.open(numbers);
    }

    /** The selected objects are as their prefabs again. */
    void takeBackOverrides() {
        List<Integer> numbers = selection();
        changes.change("takeBack", "Take back the changes of " + what(), state -> {
            MapDocument.State out = state;
            for (int number : numbers) {
                if (out.item(number).kind().equals("prefab")) {
                    out = out.with(out.item(number).with("set", null));
                }
            }
            return out;
        });
    }

    /** The selection for a label: a name, or how many. */
    String what() {
        return selected.size() == 1 ? main().name() : selected.size() + " objects";
    }

    // ---- Placing ----

    boolean isPlacing() {
        return placing != null || greybox.isOn();
    }

    /** Begins to place a light or an area (F3-124), one of {@link #MADE}. */
    void placeMade(String what) {
        startPlacing(new JsonReader().parse("{ " + MADE.get(what) + " }"),
                what.substring(1, what.length() - 1).replace(' ', '-'));
        raised = what.endsWith("light)") ? LIGHT_HEIGHT : what.endsWith("probe)") ? PROBE_HEIGHT
                : what.endsWith("volume)") ? FOG_HEIGHT : 0f;
    }

    World world() {
        return world;
    }

    /** An effect comes as an object with an EffectSource (F3-122), a model of a semirealistic game as a fixed one. */
    void startPlacing(String asset) {
        String type = context.assets().type(asset);
        if ("effect".equals(type)) {
            startPlacing(new JsonReader().parse("{ \"set\": { \"EffectSource.effect\": "
                    + PrefabFiles.quoted(asset) + " } }"), MapDocument.stem(asset));
        } else if ("model".equals(type) && renderer.qualityTier() == QualityTier.SEMIREALISTIC) {
            startPlacing(new JsonReader().parse("{ \"model\": " + PrefabFiles.quoted(asset)
                    + ", \"set\": { \"Model.fixed\": true } }"), MapDocument.stem(asset));   // is joined (F3-159)
        } else {
            startPlacing("model".equals(type) ? "model" : "prefab", asset, MapDocument.stem(asset));
        }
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
        raised = 0f;
        placingName = name;
        ghost = view.load(document.make("placing", placing));
        if (ghost == World.NONE) {
            ghost = world.create();
            world.add(ghost, new Transform());
        }
        selected.clear();
    }

    void stopPlacing() {
        greybox.stop();
        if (ghost != World.NONE) {
            view.unload(ghost);
            ghost = World.NONE;
        }
        placing = null;
        placer = null;
        turn.idt();
    }

    /**
     * Moves what is being placed so that it lies against what is under the mouse (F3-169).
     *
     * @return false when it is nothing that can stop at others
     */
    private boolean rest(Ray ray, Placer.Options options) {
        if (placing == null || options == null || MapRoom.isSocket(document.make("placing", placing))) {
            return false;
        }
        Transform t = world.get(ghost, Transform.class);
        if (placer == null || placerRevision != document.revision()) {   // also after each that was put down
            if (surface == null) {
                surface = new SurfacePick(world, context.assets(), renderer.picking());
            }
            t.rotation.idt();
            placerRevision = document.revision();
            placer = new Placer(shapeOf(List.of(ghost), t.position), surface.contacts(this::isNotGhost), t.position,
                    t.rotation, false);
            hasRoom = false;
        }
        if (!placer.hasShape()) {
            return false;
        }
        SurfacePick.Hit hit = surface.nearest(ray, this::isNotGhost);
        Vector3 point = hit != null ? hit.point() : new Vector3();
        if (hit == null) {
            float distance = (height[0] - ray.origin.y) / ray.direction.y;
            if (!(distance > 0f && distance < FARTHEST)) {
                return true;   // nothing is under the mouse
            }
            ray.getEndPoint(point, distance);
        }
        Placer.Result result = placer.rest(point, hit != null ? hit.normal() : Vector3.Y, options);
        hasRoom |= result.fits();
        at.set(hasRoom ? result.at() : point);
        turn.set(result.turn());
        t.rotation.set(turn);
        t.teleport(at);
        return true;
    }

    /** The boxes of one object in the world, without those of the objects below it. */
    SolidShape ownShape(int number) {
        return shapeOf(List.of(entity(number)), Vector3.Zero, e -> number(e) == number);
    }

    /** The boxes of entities and what is below them, seen from a place. */
    SolidShape shapeOf(List<Integer> entities, Vector3 from) {
        return shapeOf(entities, from, e -> true);
    }

    private SolidShape shapeOf(List<Integer> entities, Vector3 from, IntPredicate counts) {
        IntArray all = new IntArray();
        for (int entity : entities) {
            if (!all.contains(entity)) {
                all.add(entity);
            }
        }
        for (int i = 0; i < all.size; i++) {   // grows
            below.clear();
            world.transforms().getChildren(all.get(i), below);
            for (int c = 0; c < below.size; c++) {
                if (!all.contains(below.get(c)) && counts.test(below.get(c)) && !probes.isBall(below.get(c))) {
                    all.add(below.get(c));
                }
            }
        }
        return SolidShape.of(world, all, from, renderer.picking(), previews.registry());
    }

    /** Whether moved things stop at an entity's model. */
    boolean isSolid(int entity) {
        return isNotGhost(entity);
    }

    /** What stands in something else, for the panel. */
    void overlaps(List<Overlaps.Pair> pairs) {
        overlaps = pairs;
    }

    /**
     * Moves what is being placed under the mouse. {@code step} is the grid in metres, 0 for none.
     *
     * @param options how it stops at others, or null when it does not
     */
    void movePlacing(Ray ray, float step, Placer.Options options) {
        if (rest(ray, options)) {
            return;
        }
        if (placing == null || Math.abs(ray.direction.y) < 1e-4f) {
            return;
        }
        float distance = (height[0] - ray.origin.y) / ray.direction.y;
        if (distance <= 0f || distance > FARTHEST) {
            return;   // the plane is not under the mouse
        }
        at.set(ray.direction).scl(distance).add(ray.origin);
        at.y = height[0] + raised;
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

    // ---- Dragging an asset into the view (F3-106) ----

    boolean isMaterial(String id) {
        return "material".equals(context.assets().type(id));
    }

    /** An object of a model that was written of greybox shapes, still without a place. */
    MapDocument.Item madeModel(String id) {
        JsonValue json = new JsonValue(JsonValue.ValueType.object);
        json.addChild("model", new JsonValue(id));
        return document.make(MapDocument.freeName(document.state(), view.baseNames(), MapDocument.stem(id)), json);
    }

    /** Whether an asset can be put into a map. */
    boolean canPlace(String id) {
        Assets assets = context.assets();
        return assets.contains(id) && assets.isLoaded(id)
                && ("model".equals(assets.type(id)) || "effect".equals(assets.type(id)) || Editor.isPrefab(assets, id));
    }

    /**
     * Shows a prefab or model where it would be put down: on the surface under the mouse, or on the plane of the Place
     * panel where there is none.
     */
    void drag(String id, Ray ray, float step, Placer.Options options) {
        if (!id.equals(dragged) || placing == null) {
            startPlacing(id);
            dragged = id;
            surface = new SurfacePick(world, context.assets(), renderer.picking());
        }
        if (rest(ray, options)) {
            return;
        }
        if (!surface.find(ray, this::isNotGhost, at)) {
            movePlacing(ray, step, null);
            return;
        }
        if (step > 0f) {
            float x = Math.round(at.x / step) * step;
            float z = Math.round(at.z / step) * step;
            Vector3 beside = new Vector3();
            Ray down = new Ray(new Vector3(x, at.y + 1f, z), new Vector3(0f, -1f, 0f));
            at.set(x, surface.find(down, this::isNotGhost, beside) ? beside.y : at.y, z);
        }
        world.get(ghost, Transform.class).teleport(at);
    }

    private boolean isNotGhost(int entity) {
        for (int e = entity; e != World.NONE; e = world.has(e, Transform.class) ? world.transforms().getParent(e)
                : World.NONE) {
            if (e == ghost || probes.isBall(e)) {
                return false;
            }
        }
        return true;
    }

    /** The mouse was let go: the asset stays there, if {@code down}. */
    void endDrag(boolean down) {
        if (dragged == null) {
            return;
        }
        dragged = null;
        surface = null;
        if (down && placing != null) {
            place();
        }
        stopPlacing();
    }

    /** Puts one down; placing goes on. */
    void place() {
        if (placer != null && placer.hasShape() && !hasRoom) {
            Log.get("editor").info("There is no room for " + placingName + " here");
            return;
        }
        String name = MapDocument.freeName(document.state(), view.baseNames(), placingName);
        MapDocument.Item item = document.make(name, placing).withNumbers("position", at.x, at.y, at.z);
        if (!turn.isIdentity()) {
            item = item.withNumbers("rotation", turn.getYaw(), turn.getPitch(), turn.getRoll());
        }
        MapDocument.Item made = item;
        changes.change("place " + item.number(), "Place " + name, state -> state.with(made));
        select(made.number(), false);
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
        greybox.shapes(context.debug());
        shapeEditor.shapes(context.debug(), renderer.camera().position);
        if (placer != null) {
            placer.draw(context.debug());
        }
        place.shapes();
        probes.follow(world, placing != null || selected.size() != 1 ? World.NONE : mainEntity());
        int main = mainEntity();
        IntArray entities = selectedEntities();
        for (int i = 0; i < Math.min(entities.size, MAX_BOXES); i++) {
            int entity = entities.get(i) == main ? World.NONE : entities.get(i);
            box(entity);
            below.clear();
            world.transforms().getChildren(entities.get(i), below);
            for (int c = 0; c < below.size; c++) {   // grows: the entities of a prefab (F3-105)
                box(below.get(c));
                world.transforms().getChildren(below.get(c), below);
            }
        }
    }

    private void box(int entity) {
        if (entity != World.NONE && renderer.picking().localBounds(world, entity, box, matrix)) {
            context.debug().box(box, matrix, ALSO_SELECTED);
        }
    }

    // ---- Panels ----

    /** @param object whether the panel of the selected object shows */
    void draw(boolean object) {
        components.beginTexts();
        keepMarks();
        if (hierarchy.hasPlace()) {
            hierarchy.draw(0);
            mapPanel();
        } else {   // a layout from before there was one: beside the Map panel
            mapPanel();
            hierarchy.draw(mapDock);
        }
        addPopup();
        if (object) {
            objectPanel();
        }
        greybox.draw();
        components.endTexts();
        placePanel();
    }

    private void mapPanel() {
        ImGui.setNextWindowPos(10f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(300f, 320f, ImGuiCond.FirstUseEver);
        mapInFront = ImGui.begin(MAP);
        if (mapInFront) {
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
            String shownNow = environment();
            if (shownNow != null) {
                if (ImGui.smallButton("Edit##environment")) {
                    scene.openAsset(shownNow);
                }
                ImGui.setItemTooltip("Sky, sun, fog and post effects, with this map in their light");
                ImGui.sameLine();
            }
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
            lights();
            if (!problems.isEmpty() && ImGui.collapsingHeader(problems.size() + " problem(s)###mapProblems",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                for (String problem : problems) {
                    ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
                    ImGui.textWrapped(problem);
                    ImGui.popStyleColor();
                }
            }
            if (!warnings.isEmpty() && ImGui.collapsingHeader(warnings.size() + " warning(s)###mapWarnings",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                for (String warning : warnings) {
                    ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.8f, 0.3f, 1f);
                    ImGui.textWrapped(warning);
                    ImGui.popStyleColor();
                }
            }
            if (!overlaps.isEmpty() && ImGui.collapsingHeader(overlaps.size() + " overlap(s)###mapOverlaps",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                for (Overlaps.Pair pair : overlaps) {
                    if (ImGui.selectable(pair.text() + "##" + pair.a() + "," + pair.b())) {
                        choose(pair.numbers());
                    }
                }
            }
            roomSection();
            if (openSections) {
                ImGui.setNextItemOpen(true);
                openSections = false;
            }
            place.section();
            mapDock = ImGui.getWindowDockID();
        }
        ImGui.end();
    }

    /** How many lights there are, and whether an object has more than are drawn on it (F3-124, F3-156). */
    private void lights() {
        if (lights == null || !lights.any()) {
            return;
        }
        ImGui.textDisabled("Lights: " + lights.allPoints() + " point, " + lights.allSpots() + " spot, "
                + lights.suns() + " sun");
        if (renderer.has(RenderFeature.MANY_LIGHTS)) {
            int most = renderer.mostLampsLastFrame();
            String text = "  most on one part of the picture: " + most;
            if (most > LightCount.MANY) {
                ImGui.textColored(1f, 0.8f, 0.3f, 1f, text + "; shorter ranges make it faster");
            } else {
                ImGui.textDisabled(text);
            }
            return;
        }
        mostLit(lights.points(), LightCount.MOST_POINTS, "point", lights.pointsOn());
        mostLit(lights.spots(), LightCount.MOST_SPOTS, "spot", lights.spotsOn());
    }

    private void mostLit(int count, int most, String kind, int entity) {
        if (count == 0) {
            return;
        }
        MapDocument.Item item = tree().item(number(entity));
        String text = "  most on one object: " + count + " " + kind + " (" + (item == null ? "the base"
                : item.name()) + ")";
        if (count > most) {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, text + "; only the " + most + " strongest light it");
        } else {
            ImGui.textDisabled(text);
        }
    }

    LightCount lightCount() {
        return lights;
    }

    /** What an object is, for a list. */
    static String asset(MapDocument.Item item) {
        String kind = item.kind();
        return kind.equals("marker") ? kind : kind.equals("spawn") ? "spawn " + item.text(kind) : item.text(kind);
    }

    private void objectPanel() {
        ImGui.setNextWindowPos(10f, 450f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 260f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(OBJECT)) {
            MapDocument.Item item = main();
            if (item == null) {
                ImGui.textDisabled("Click an object, or several with Shift");
            } else {
                boolean several = selected.size() > 1;
                ImGui.pushID(several ? -1 : item.number());
                ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 80f));
                if (several) {
                    ImGui.textDisabled(selected.size() + " objects; a change is made to all,");
                    ImGui.textDisabled(PrefabPanel.DIFFERS + " is where they differ");
                } else {
                    name(item);
                    kind(item);
                    parent(item);
                }
                numbers("position", 0.05f);
                boolean land = hasTerrainSelected();
                if (!land) {
                    numbers("rotation", 0.5f);
                }
                boolean tiles = hasTilesSelected();
                if (!tiles && !land) {
                    numbers("scale", 0.02f);
                }
                if (!tiles && !land && selection().stream().noneMatch(n -> tree().item(n).kind().equals("prefab"))) {
                    if (!item.kind().equals(MapDocument.SHAPE)) {   // it has "solid" above
                        word("collider", COLLIDERS);
                    }
                    for (String key : previews.registry().levelWords()) {   // "body" in a game with physics (F3-062)
                        word(key, previews.registry().levelWord(key).values());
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
                exitSection();
                if (!several) {
                    probeSection();
                }
                if (tiles) {
                    ImGui.beginDisabled(several);
                    if (ImGui.button("Edit tiles")) {
                        scene.openAsset(item.text(MapDocument.TILES));
                    }
                    ImGui.endDisabled();
                    ImGui.setItemTooltip("Tab in the scene");
                } else if (land) {
                    ImGui.beginDisabled(several);
                    if (ImGui.button("Edit terrain")) {
                        scene.openAsset(item.text(MapDocument.TERRAIN));
                    }
                    ImGui.endDisabled();
                    ImGui.setItemTooltip("Tab in the scene");
                } else {
                    prefabButtons(item);
                    overrides(item);
                }
                if (!several && !tiles && !land) {
                    ImGui.separator();
                    properties(item);
                }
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
            marksChanged = !hidden.isEmpty() || !locked.isEmpty();   // they are kept by name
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
                if (each.number() != item.number() && !each.kind().equals(MapDocument.TILES)
                        && !each.kind().equals(MapDocument.TERRAIN)
                        && !tree().isBelow(each.number(), item.number())) {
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
        if (kind.equals(MapDocument.TILES)) {
            ImGui.text("tile map " + item.text(kind));
            return;
        }
        if (kind.equals(MapDocument.TERRAIN)) {
            ImGui.text("terrain " + item.text(kind));
            return;
        }
        if (kind.equals(MapDocument.SHAPE)) {
            greybox.measures(item);
            return;
        }
        String text = components.text("kind", kind.equals("spawn") ? "spawn tag" : kind, item.text(kind));
        if (!kind.equals("spawn")) {
            ImGui.sameLine();
            if (ImGui.smallButton("...")) {
                ImGui.openPopup("asset");
            }
            if (ImGui.beginPopup("asset")) {
                String chosen = components.chooseAsset(components.ids(kind));
                text = chosen == null ? text : chosen;
                ImGui.endPopup();
            }
        }
        if (text != null && !text.isBlank()) {
            set(item, kind, "Change " + item.name(), new JsonValue(text.trim()));
        }
    }

    /** The pose of all selected objects; an axis is changed on its own where there are several. */
    private void numbers(String key, float speed) {
        System.arraycopy(main().numbers(key), 0, f3, 0, 3);
        List<Integer> numbers = List.copyOf(selected);
        boolean[] differ = new boolean[3];
        for (int number : numbers) {
            float[] own = tree().item(number).numbers(key);
            for (int i = 0; i < 3; i++) {
                differ[i] |= own[i] != f3[i];
            }
        }
        int part = numbers.size() == 1 ? ImGui.dragFloat3(key, f3, speed) ? 3 : -1
                : PrefabPanel.parts(key, f3, differ, speed, Schema.Help.NONE);
        if (key.equals("rotation")) {
            ImGui.setItemTooltip("yaw, pitch, roll in degrees");
        }
        if (part < 0) {
            return;
        }
        float[] to = f3.clone();
        changes.change(key + numbers, "Change " + what(), state -> {
            List<MapDocument.Item> out = new ArrayList<>();
            for (int number : numbers) {
                float[] own = part == 3 ? to : state.item(number).numbers(key).clone();
                if (part < 3) {
                    own[part] = to[part];
                }
                out.add(state.item(number).withNumbers(key, own[0], own[1], own[2]));
            }
            return state.withAll(out);
        });
    }

    void moveTo(float x, float y, float z) {
        int number = main().number();
        changes.change("move " + number, "Move " + what(), state -> state.withAll(
                List.of(state.item(number).withNumbers("position", x, y, z))));
    }

    /** A property with fixed values, or none. */
    private void word(String key, List<String> values) {
        String now = main().text(key);
        boolean differs = selected.stream().anyMatch(number -> !tree().item(number).text(key).equals(now));
        if (ImGui.beginCombo(key, differs ? PrefabPanel.DIFFERS : now.isEmpty() ? NONE : now)) {
            if (ImGui.selectable(NONE, !differs && now.isEmpty())) {
                setAll(key, null);
            }
            for (String each : values) {
                if (ImGui.selectable(each, !differs && each.equals(now))) {
                    setAll(key, new JsonValue(each));
                }
            }
            ImGui.endCombo();
        }
    }

    private void setAll(String key, JsonValue value) {
        List<Integer> numbers = List.copyOf(selected);
        changes.change(key + numbers, "Change " + what(), state -> state.withAll(
                numbers.stream().map(number -> state.item(number).with(key, value)).toList()));
    }

    private void set(MapDocument.Item item, String key, String label, JsonValue value) {
        changes.change(key + item.number(), label, state -> state.with(state.item(item.number()).with(key, value)));
    }

    // ---- Overrides ----

    /** The picture of a reflection probe, and the ball to look at (F3-154). */
    private void probeSection() {
        if (!ProbeTools.isProbe(world, mainEntity())) {
            return;
        }
        boolean flat = renderer.qualityTier() == QualityTier.LOW_POLY;
        ImGui.beginDisabled(flat);
        if (ImGui.button("Take its picture")) {
            scene.takeProbe();
        }
        ImGui.setItemTooltip("into a file, which the game reads instead of taking one while it loads the map;\n"
                + "take it again after the room was changed");
        ImGui.sameLine();
        if (ImGui.checkbox("Chrome ball", probes.showsBall)) {
            showChrome(!probes.showsBall);
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("shows in the middle of the box what things in it reflect");
        if (flat) {
            ImGui.textDisabled("SEMIREALISTIC only: this game does not use it");
        }
        ImGui.separator();
    }

    void showChrome(boolean on) {
        probes.showsBall = on;
    }

    /** The picture of the selected probe as a file, or null. */
    byte[] probePicture() {
        return probes.picture(world, mainEntity());
    }

    private void prefabButtons(MapDocument.Item item) {
        if (ImGui.button("Make prefab...")) {
            scene.makePrefab();
        }
        ImGui.setItemTooltip("a prefab of the selected objects and what is below them");
        if (!item.kind().equals("prefab")) {
            return;
        }
        ImGui.sameLine();
        if (ImGui.button("Unpack")) {
            unpackSelection();
        }
        ImGui.setItemTooltip("takes the prefab apart into objects of this map");
        ImGui.beginDisabled(!hasOverrides());
        if (ImGui.button("Apply all")) {
            scene.applyToPrefab(key -> true);
        }
        ImGui.setItemTooltip("writes what is changed here into the prefab, for all that use it;\n"
                + "right click a value to apply only that");
        ImGui.sameLine();
        if (ImGui.button("Take back all")) {
            takeBackOverrides();
        }
        ImGui.setItemTooltip("this object is as its prefab again");
        ImGui.endDisabled();
    }

    private void overrides(MapDocument.Item item) {
        if (!loadShown()) {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, "The prefab cannot be read");
            return;
        }
        boolean prefab = item.kind().equals("prefab");
        if (prefab && samePrefab() && trees.get(item.text("prefab")).nodes().size() > 1) {
            String chosen = PrefabPanel.lines(trees.get(item.text("prefab")).nodes(),
                    selected.size() > 1 ? item.text("prefab") : item.name(), part, null);
            if (chosen != null) {
                scene.settle(() -> part = chosen);
            }
            ImGui.separator();
        }
        String path = shown.get(0).path();
        components.applying = !prefab || selected.size() > 1 ? null : (component, field) -> {
            String key = (path.isEmpty() ? "" : path + ".") + component + "." + field;
            scene.applyToPrefab(key::equals);
        };
        List<String> free = new ArrayList<>();
        if (shown.stream().allMatch(each -> each.own() == null)) {
            for (String name : schema.names()) {
                if (MapDocument.firstField(schema.component(name)) != null && !name.equals("Transform")
                        && !name.equals("LevelNode") && !name.equals("SpawnPoint")) {
                    free.add(name);
                }
            }
        }
        ImGui.pushID(path);
        components.others = shown.stream().skip(1).map(Shown::document).toList();
        components.components(shown.get(0).document(), shown.get(0).schema(), free);
        ImGui.popID();
    }

    /**
     * One selected object as the panel shows it.
     *
     * @param path the entity of its prefab, empty for the object itself
     * @param own that entity's components in the prefab, or null for an object that is no prefab
     * @param schema with the prefab's values as defaults
     */
    record Shown(int number, String path, JsonValue own, Schema schema, PrefabDocument document) {

        static Shown of(MapDocument.Item item, String path, JsonValue own, Schema schema) {
            return new Shown(item.number(), path, own, schema, new PrefabDocument(item.name(), MapDocument.components(
                    MapDocument.value(item.json(), "set"), path, own), schema));
        }
    }

    /** The state with one change made to each of the objects, by its own defaults. */
    static MapDocument.State changed(MapDocument.State state, List<Shown> objects, PrefabPanel.Change change,
            Schema schema) {
        List<MapDocument.Item> out = new ArrayList<>();
        for (Shown each : objects) {
            MapDocument.Item before = state.item(each.number());
            JsonValue set = MapDocument.value(before.json(), "set");
            out.add(before.with("set", MapDocument.withComponents(set, each.path(), change.apply(each.document(),
                    MapDocument.components(set, each.path(), each.own())), each.own() != null, schema)));
        }
        return state.withAll(out);
    }

    /** Sets a value of all selected objects. */
    void setValue(String component, String field, JsonValue value) {
        loadShown();
        changeComponents(component + "." + field, "Change " + component + "." + field, shown.get(0).document(),
                (document, root) -> document.withValue(root, component, field, value));
    }

    private void changeComponents(String key, String label, PrefabDocument of, PrefabPanel.Change change) {
        List<Shown> objects = shown;
        String what = selected.size() > 1 ? what() : PrefabTree.join(main().name(), objects.get(0).path());
        changes.change("set " + selection() + objects.get(0).path() + key, label + " of " + what,
                state -> changed(state, objects, change, schema));
    }

    /** Gives the selected object what a component of it was in the played game (F3-108). */
    String take(GameValue value) {
        String label = "Take " + value.component() + " of " + main().name() + " from the game";
        if (value.pose() != null) {
            Transform now = new Transform();
            tree().pose(main(), now);
            Pose from = Pose.of(now);
            List<Integer> numbers = List.copyOf(selected);
            changes.change("take", label, state -> MapDocument.transformed(state, numbers, from, value.pose()));
            return null;
        }
        part = "";
        if (!loadShown()) {
            return "The prefab of " + main().name() + " cannot be read";
        }
        List<Shown> objects = shown;
        changes.change("take", label, state -> changed(state, objects,
                (of, root) -> of.withValues(root, value.component(), value.values()), schema));
        return null;
    }

    /** The panels in front of the others on their side when they were last drawn. */
    List<String> inFront() {
        return List.of(mapInFront ? MAP : HierarchyPanel.WINDOW, placeInFront ? PLACE : OBJECT);
    }

    private boolean samePrefab() {
        String prefab = main().text("prefab");
        return selected.stream().allMatch(number -> tree().item(number).text("prefab").equals(prefab));
    }

    /** Reads the prefabs whose values are the defaults now; false when one cannot be read. */
    private boolean loadShown() {
        int generation = context.assets().generation();
        if (treesOf != generation) {
            treesOf = generation;
            trees.clear();
            overs.clear();
            shownOf = null;
        }
        int main = main().number();
        if (partOf != main) {
            part = "";
            partOf = main;
        }
        Object now = List.of(document.revision(), List.copyOf(selected), part);
        if (now.equals(shownOf)) {
            return !shown.isEmpty();
        }
        shownOf = now;
        shown = List.of();
        String path = samePrefab() ? part : "";
        List<Shown> out = new ArrayList<>();
        for (int i = selected.size() - 1; i >= 0; i--) {
            MapDocument.Item item = tree().item(selected.get(i));
            if (!item.kind().equals("prefab")) {
                out.add(Shown.of(item, "", null, schema));
                continue;
            }
            String prefab = item.text("prefab");
            PrefabTree tree = trees.computeIfAbsent(prefab, this::treeOf);
            if (tree == null) {
                return false;
            }
            if (tree.node(path) == null) {
                path = "";
                part = "";
            }
            JsonValue own = tree.node(path).components;
            out.add(Shown.of(item, path, own,
                    overs.computeIfAbsent(prefab + "|" + path, key -> schema.over(PrefabTree.form(own)))));
        }
        shown = out;
        return true;
    }

    private PrefabTree treeOf(String prefab) {
        try {
            return new PrefabTree(previews.data(prefab), previews::data);
        } catch (RuntimeException e) {
            return null;
        }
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
        placeInFront = ImGui.begin(PLACE);
        if (placeInFront) {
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
            if (Exits.canBeMade(schema)) {
                if (ImGui.button("Exit...")) {
                    askForTarget = true;
                }
                ImGui.setItemTooltip("a zone that leads the player to another map");
            }
            ImGui.inputTextWithHint("##placeFilter", "filter", placeFilter);
            String wanted = placeFilter.get().trim().toLowerCase(Locale.ROOT);
            if (ImGui.beginChild("placeList")) {
                for (String kind : new String[] {"prefab", "model", "effect"}) {
                    for (String id : components.ids(kind)) {
                        if (id.toLowerCase(Locale.ROOT).contains(wanted)) {
                            ImGui.beginDisabled(!context.assets().isLoaded(id));
                            boolean now = placing != null && (id.equals(placing.getString(kind, null))
                                    || placing.has("set") && id.equals(placing.get("set").getString(
                                    "EffectSource.effect", null)));
                            if (ImGui.selectable(id, now)) {
                                startPlacing(id);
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
