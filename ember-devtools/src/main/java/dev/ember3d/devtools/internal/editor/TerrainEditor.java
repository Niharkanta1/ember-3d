package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.devtools.internal.editor.TerrainStamp.Join;
import dev.ember3d.devtools.internal.editor.TerrainStamp.Kind;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.LevelLoader;
import dev.ember3d.terrain.Terrain;
import dev.ember3d.terrain.TerrainData;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/** The open terrain (F3-114): its brushes in the scene and the Terrain panel. It is shown in the map it belongs to. */
final class TerrainEditor {

    static final String STAMPS = "terrain/stamps/";
    private static final String WINDOW = "Terrain###editorComponents";
    private static final float LEAST = 0.5f;
    private static final float MOST = 200f;
    private static final int ROUND = 64;
    private static final int NET = 24;
    private static final Color PAINT = new Color(0.4f, 1f, 0.6f, 1f);
    private static final Color INSIDE = new Color(0.3f, 0.65f, 0.45f, 1f);
    private static final Color DOWN = new Color(1f, 0.55f, 0.35f, 1f);
    private static final Color CHOSEN = new Color(1f, 0.8f, 0.3f, 1f);

    enum Tool {
        RAISE("Raise", "R: heaps ground up; Ctrl digs"),
        SMOOTH("Smooth", "S: evens bumps out; Shift does it with every brush"),
        LEVEL("Level", "L: brings the ground to the height of the first click, or to a height that you set"),
        ROUGH("Roughen", "U: adds bumps; Ctrl takes them away"),
        ERASE("Erase", "E: back to the height that the terrain began with"),
        RAMP("Ramp", "P: drag from one place to another: an even way between them, as wide as the brush"),
        STAMP("Stamp", "M: puts a mountain, crater or another shape down with a click"),
        RAIN("Rain", "W: a click lets it rain on the brush's place: slopes get gullies, valleys fill"),
        HOLE("Hole", "O: opens the ground, for cellars and caves; Ctrl closes it"),
        PAINT("Paint", "B: paints a layer; Ctrl takes it away, Shift lets layers run into each other"),
        PATH("Path", "T: each click goes on with a path; points can be dragged, X removes one, Escape ends it"),
        WATER("Water", "K: a click into a hollow makes a lake; a click on water chooses it"),
        GRASS("Grass", "G: plants the ticked kinds of grass; Ctrl takes them away"),
        TREES("Trees", "Y: plants the ticked kinds of trees; Ctrl takes them away"),
        OBJECTS("Objects", "J: puts the ticked prefabs into the map, a group for each stroke; Ctrl takes them away");

        final String title;
        final String help;

        Tool(String title, String help) {
            this.title = title;
            this.help = help;
        }

        /** What it plants, or null. */
        TerrainPlanting.What plants() {
            return ordinal() < GRASS.ordinal() ? null : TerrainPlanting.What.values()[ordinal() - GRASS.ordinal()];
        }
    }

    /** Where an entity of the map is; false when it shows nothing. */
    interface Bounds {
        boolean of(int entity, BoundingBox out);
    }

    interface Changes {
        void change(String key, String label, UnaryOperator<TerrainState> change);
    }

    /** The map around it. @param json what it says with changes that are not saved, or null */
    record Host(String map, JsonValue json) {
    }

    private final TerrainDocument document;
    private final Assets assets;
    private final PrefabLibrary prefabs;
    private final Path assetsDir;
    private final OpenFiles files;
    private final Changes changes;
    private final PrefabPanel texts;
    private final Bounds bounds;
    private Host host;

    private Lands.Place place;           // of the host, when this is the ground of a land's pieces (F3-184)
    private Lands.Around neighbours;
    private World world;
    private final IntArray around = new IntArray();   // the map's entities
    private Terrain terrain;
    private TerrainState shown;
    private int shownGeneration = -1;
    private final Vector3 position = new Vector3();
    private final Vector3 corner = new Vector3();
    private List<String> problems = List.of();
    private String message;

    private Tool tool = Tool.RAISE;
    private float radius = 10f;
    private float strength = 8f;
    private float hard = 0.2f;
    private boolean square;
    private boolean toHeight;
    private float height;
    private int seed = 1;
    private Kind kind = Kind.MOUNTAIN;
    private float stampSize = 80f;
    private float stampHeight = 40f;
    private float turn;
    private float rough = 0.6f;
    private Join join = Join.ADD;
    private String pictureName;
    private HeightPicture picture;
    private List<String> pictures;
    private int rounds = 4;
    private float rain = 0.5f;
    private boolean keepOnGround = true;
    private boolean lines;
    private float lineMetres = 5f;
    private boolean steep;
    private float steepFrom = 45f;

    private Vector3 hit;              // metres from the corner; y is the height; null when the pointer is elsewhere
    private int strokes;
    private boolean held;
    private HeightField field;        // of the stroke that is being made
    private TerrainState holes;
    private LayerPaint paint;
    private LayerRules rules;
    private float near;               // metres in which the mouse means a point
    private final TerrainLayers layers;
    private final TerrainLines paths;
    private final TerrainPlanting planting;
    private float grassMetres = 90f;
    private Vector3 from;             // where it began
    private final Vector3 last = new Vector3();
    private boolean down;
    private int adjusting;            // 1 its size, 2 its strength
    private float adjustX;
    private float adjustFrom;

    private Erosion erosion;
    private TerrainState erosionStart;
    private volatile TerrainState eroded;
    private volatile boolean erosionStopped;
    private Thread erosionThread;

    private final float[] f1 = new float[1];
    private final int[] i1 = new int[1];
    private final float[] range = new float[2];
    private Size newSize;

    TerrainEditor(TerrainDocument document, Assets assets, PrefabLibrary prefabs, Host host, OpenFiles files,
            Path assetsDir, PrefabPanel texts, Bounds bounds, Changes changes) {
        this.document = document;
        this.assets = assets;
        this.prefabs = prefabs;
        this.files = files;
        this.assetsDir = assetsDir;
        this.changes = changes;
        this.host = host != null ? host : hostOf(assets, document.id());
        height = TerrainDocument.first(document.content());
        this.texts = texts;
        this.bounds = bounds;
        planting = new TerrainPlanting(this, texts);
        layers = new TerrainLayers(this, texts, files);
        paths = new TerrainLines(this, texts);
    }

    /** The ground of a land's pieces, round the host. */
    void of(Lands.Place place) {
        this.place = place;
    }

    /** Whether other pieces, which are not open, have the same layers and plants. */
    boolean isPart() {
        return document instanceof LandDocument its && !its.isWhole();
    }

    // ---- For the panels of layers, paths and water ----

    TerrainState state() {
        return document.content();
    }

    /**
     * Changes the ground without its paths, and lays them over it again.
     *
     * @param key the same for all changes of one step
     */
    void edit(String key, String label, UnaryOperator<TerrainState> change) {
        changes.change(key, label, start -> TerrainPath.over(change.apply(start.under())).sharing(start));
    }

    /** Changes settings that have nothing to do with the ground. */
    void editSettings(String key, String label, UnaryOperator<JsonValue> change) {
        changes.change(key, label, start -> start.withSettings(change.apply(start.settings)));
    }

    void editPlants(String key, String label, UnaryOperator<PlantState> change) {
        changes.change(key, label, start -> start.withPlants(change.apply(start.plants)));
    }

    /** Metres round the camera in which grass is shown. */
    float grassMetres() {
        return grassMetres;
    }

    /** Under the mouse, from the corner; or null. */
    Vector3 under() {
        return hit;
    }

    String key() {
        return "sculpt " + strokes;
    }

    void nextStep() {
        strokes++;
    }

    void say(String text) {
        message = text;
    }

    TerrainLayers layers() {
        return layers;
    }

    TerrainLines paths() {
        return paths;
    }

    /** Whether there is water at a sample. */
    boolean isWet(int x, int z) {
        return terrain != null && waterOf(x * terrain.spacing(), z * terrain.spacing()) >= 0;
    }

    /** The water at a place from the corner, or -1. */
    int waterOf(float x, float z) {
        return terrain == null ? -1 : terrain.waterOf(corner.x + x, corner.z + z);
    }

    String waterProblem(int water) {
        return terrain == null || water >= terrain.waters() ? null : terrain.waterProblem(water);
    }

    /** A small cross; as {@link #overGround} from the terrain's middle. */
    void dot(DebugOverlay debug, float x, float z, Color colour) {
        TerrainState s = document.content();
        float lx = x + s.sizeX() / 2f;
        float lz = z + s.sizeZ() / 2f;
        float y = corner.y + s.ground(lx, lz) + 0.15f;
        float r = Math.max(0.3f, near * 0.5f);
        debug.line(corner.x + lx - r, y, corner.z + lz - r, corner.x + lx + r, y, corner.z + lz + r, colour);
        debug.line(corner.x + lx - r, y, corner.z + lz + r, corner.x + lx + r, y, corner.z + lz - r, colour);
        debug.line(corner.x + lx, y - 0.15f, corner.z + lz, corner.x + lx, y + 2f * r, corner.z + lz, colour);
    }

    void overGround(DebugOverlay debug, float ax, float az, float bx, float bz, Color colour) {
        TerrainState s = document.content();
        float hx = s.sizeX() / 2f;
        float hz = s.sizeZ() / 2f;
        debug.line(corner.x + ax + hx, corner.y + s.ground(ax + hx, az + hz) + 0.15f, corner.z + az + hz,
                corner.x + bx + hx, corner.y + s.ground(bx + hx, bz + hz) + 0.15f, corner.z + bz + hz, colour);
    }

    /** The first map that has it. */
    private static Host hostOf(Assets assets, String id) {
        return assets.ids().stream().filter(m -> Editor.isMap(assets, m) && assets.isLoaded(m)).sorted()
                .filter(m -> id.equals(idIn(assets.get(m, JsonValue.class)))).findFirst()
                .map(m -> new Host(m, null)).orElse(null);
    }

    /** The terrain that a map names, or null. */
    static String idIn(JsonValue map) {
        JsonValue its = map.get(MapDocument.TERRAIN);
        return its == null || !its.isObject() ? null : its.getString("map", null);
    }

    TerrainDocument document() {
        return document;
    }

    Host host() {
        return host;
    }

    String environment() {
        return host == null ? null : hostJson().getString("environment", null);
    }

    private JsonValue hostJson() {
        return host.json != null ? host.json : assets.get(host.map, JsonValue.class);
    }

    // ---- The map's objects as plants (F3-116) ----

    PlantGround plantGround() {
        List<float[]> buildings = new ArrayList<>();
        BoundingBox box = new BoundingBox();
        TerrainState s = document.content();
        for (int i = 0; i < around.size; i++) {
            int entity = around.get(i);
            if (!world.isAlive(entity) || !bounds.of(entity, box)) {
                continue;
            }
            float x = box.getCenterX() - corner.x;
            float z = box.getCenterZ() - corner.z;
            float y = corner.y + s.ground(x, z);
            if (box.min.y < y + 2.5f && box.max.y > y + 0.15f) {   // no roofs and no floors as flat as the ground
                buildings.add(new float[] {box.min.x - corner.x, box.min.z - corner.z, box.max.x - corner.x,
                    box.max.z - corner.z});
            }
        }
        return new PlantGround(s, this::isWet, buildings);
    }

    private MapDocument mapDocument() {
        return host != null && files.document(host.map()) instanceof MapDocument its ? its : null;
    }

    /** All prefabs of the map with their place. */
    List<TerrainPlanting.Placed> objects() {
        MapDocument map = mapDocument();
        List<TerrainPlanting.Placed> out = new ArrayList<>();
        if (map == null) {
            message = host == null ? "The terrain needs a map for objects: open it from there with Tab"
                    : "Open " + host.map() + " first: objects are put into it";
            return out;
        }
        List<JsonValue> says = TerrainPlanting.list(document.content().settings, TerrainPlanting.What.OBJECTS);
        for (MapDocument.Item item : map.state().items()) {
            if (item.kind().equals("prefab")) {
                String prefab = item.text("prefab");
                float spacing = says.stream().filter(v -> prefab.equals(v.getString("prefab", "")))
                        .map(v -> v.getFloat("spacing", 3f)).findFirst().orElse(1f);
                float[] p = place(map.state(), item);
                out.add(new TerrainPlanting.Placed(prefab, p[0] - corner.x, p[2] - corner.z, spacing, item.number(),
                        null));
            }
        }
        return out;
    }

    int objectCount() {
        return around.size == 0 || mapDocument() == null ? 0 : mapDocument().state().items().size();
    }

    /** Where an object is; groups count, as far as they are only moved. */
    private static float[] place(MapDocument.State map, MapDocument.Item item) {
        float[] out = item.numbers("position");
        String parent = item.parent();
        for (int i = 0; i < 16 && !parent.isEmpty(); i++) {
            String name = parent;
            MapDocument.Item its = map.items().stream().filter(o -> o.name().equals(name)).findFirst().orElse(null);
            if (its == null) {
                break;
            }
            float[] p = its.numbers("position");
            for (int k = 0; k < 3; k++) {
                out[k] += p[k];
            }
            parent = its.parent();
        }
        return out;
    }

    /** Shows objects that are not in the map yet. */
    void preview(List<TerrainPlanting.Placed> placed) {
        JsonValue json = MapDocument.empty(null);
        for (TerrainPlanting.Placed p : placed) {
            JsonValue its = PrefabDocument.copy(p.json());
            its.addChild("name", new JsonValue("new-" + around.size + "-" + json.get("objects").size));
            float[] at = its.get("position").asFloatArray();
            its.remove("position");
            its.addChild("position", PrefabPanel.array(at[0] + corner.x, at[1] + corner.y, at[2] + corner.z));
            json.get("objects").addChild(its);
        }
        try {
            around.addAll(new LevelLoader(assets, prefabs).setStrict(false).loadData(world, "new objects", json)
                    .entities());
        } catch (RuntimeException e) {
            message = "The objects cannot be shown: " + e.getMessage();
        }
    }

    /** Puts a stroke's objects into the map, as a group, or takes some out; one step here and in the map. */
    void finishObjects(List<TerrainPlanting.Placed> placed, Set<Integer> removed) {
        MapDocument map = mapDocument();
        if (map != null && place != null) {
            float half = place.land().pieceSize() / 2f;
            int all = placed.size();
            placed = placed.stream().filter(p -> {
                float[] at = p.json().get("position").asFloatArray();
                return Math.abs(at[0] + corner.x) <= half && Math.abs(at[2] + corner.z) <= half;
            }).toList();
            if (placed.size() < all) {
                message = "Objects go into " + host.map + " only; open a neighbour from the Land panel for its own";
            }
        }
        if (map == null || placed.isEmpty() && removed.isEmpty()) {
            if (map != null && place != null) {
                surround();   // without what was shown
            }
            return;
        }
        MapDocument.State before = map.state();
        MapDocument.State after = removed.isEmpty() ? before : withoutObjects(before, removed);
        if (!placed.isEmpty()) {
            Set<String> used = new HashSet<>();
            before.items().forEach(item -> used.add(item.name()));
            String group = MapDocument.freeName(used, "painted");
            used.add(group);
            float[] at = placed.get(0).json().get("position").asFloatArray();
            JsonValue its = new JsonValue(JsonValue.ValueType.object);
            its.addChild("position", PrefabPanel.array(at[0] + corner.x, at[1] + corner.y, at[2] + corner.z));
            List<MapDocument.Item> made = new ArrayList<>();
            made.add(rounded(map.make(group, its)));
            float[] from = made.get(0).numbers("position");
            for (TerrainPlanting.Placed p : placed) {
                String name = MapDocument.freeName(used, MapDocument.stem(p.prefab()));
                used.add(name);
                float[] to = p.json().get("position").asFloatArray();
                JsonValue json = PrefabDocument.copy(p.json());
                json.remove("position");
                json.addChild("position", PrefabPanel.array(to[0] + corner.x - from[0], to[1] + corner.y - from[1],
                        to[2] + corner.z - from[2]));
                json.addChild("parent", new JsonValue(group));
                made.add(rounded(map.make(name, json)));
            }
            after = after.withAll(made);
        }
        String label = placed.isEmpty() ? "Take objects away" : "Put " + placed.size() + " objects";
        Map<EditHistory, Edit> parts = new LinkedHashMap<>();
        parts.put(document.history, document.edit(document.content(), document.content(), label));
        parts.put(map.history, map.edit(before, after, label));
        EditHistory.runTogether(parts);
        changedAround();
    }

    /** With its numbers as every other change writes them. */
    private static MapDocument.Item rounded(MapDocument.Item item) {
        MapDocument.Item out = item;
        for (String key : List.of("position", "rotation", "scale")) {
            float[] v = item.numbers(key);
            out = out.withNumbers(key, v[0], v[1], v[2]);
        }
        return out;
    }

    /** Groups that were made by painting and are empty now go too. */
    private static MapDocument.State withoutObjects(MapDocument.State map, Set<Integer> removed) {
        Set<String> groups = new HashSet<>();
        for (MapDocument.Item item : map.items()) {
            if (removed.contains(item.number()) && item.parent().startsWith("painted")) {
                groups.add(item.parent());
            }
        }
        MapDocument.State out = map.without(removed);
        out.items().forEach(item -> groups.remove(item.parent()));
        return out.without(out.items().stream().filter(item -> groups.contains(item.name()))
                .map(MapDocument.Item::number).toList());
    }

    // ---- Showing ----

    /** Makes the map around it and the terrain. */
    int show(World world) {
        this.world = world;
        position.setZero();
        surround();
        int root = world.create();
        world.setName(root, document.id());
        Transform t = world.add(root, new Transform());
        t.position.set(position);
        t.skipInterpolation();
        shownGeneration = -1;
        follow();
        return root;
    }

    private void surround() {
        for (int i = 0; i < around.size; i++) {
            if (world.isAlive(around.get(i))) {
                world.destroy(around.get(i));
            }
        }
        around.clear();
        if (host == null) {
            return;
        }
        try {
            JsonValue json = PrefabDocument.copy(hostJson());
            JsonValue own = json.get(MapDocument.TERRAIN);
            if (own != null) {
                JsonValue p = own.get("position");
                position.set(p == null ? 0f : p.getFloat(0), p == null ? 0f : p.getFloat(1),
                        p == null ? 0f : p.getFloat(2));
                own.remove();
            }
            around.addAll(new LevelLoader(assets, prefabs).setStrict(false).loadData(world, host.map, json)
                    .entities());
            if (place != null && document instanceof LandDocument its) {
                LandDocument.Piece here = its.ofMap(host.map);
                position.add(its.offsetX(here), 0f, its.offsetZ(here));
                IntArray open = new IntArray();
                its.pieces().forEach(p -> open.add(p.x(), p.z()));
                neighbours = neighbours != null ? neighbours : new Lands.Around(world, assets, prefabs,
                        files::changed);
                around.addAll(neighbours.show(place, false, open));
            }
        } catch (RuntimeException e) {
            message = host.map + " cannot be shown: " + e.getMessage();
            host = null;
        }
    }

    /** The map around it was changed: its objects stay on the ground. */
    void changedAround() {
        if (host != null) {
            host = new Host(host.map, files.changed(host.map));
            surround();
        }
    }

    /** Shows the ground as it is now; once a frame. */
    void follow() {
        rainFollows();
        TerrainState state = document.content();
        if (terrain == null || shownGeneration != assets.generation() || !state.isLike(shown)) {
            shownGeneration = assets.generation();
            release();
            problems = new ArrayList<>();
            terrain = Terrain.read(assets, document.id(), document.shown(state), state.data(),
                    state.plants.data(), position, problems);
            shown = state;
            if (terrain == null) {
                return;
            }
            terrain.place(world, null, (entity, name) -> world.setName(entity, "ground " + name));
            terrain.origin(corner);
        } else if (shown != state) {
            state.different(shown, (x0, z0, x1, z1) -> {
                state.write(terrain.data(), x0, z0, x1, z1);
                terrain.changed(x0, z0, x1, z1, false);
            });
            if (state.settings != shown.settings) {
                problems = new ArrayList<>();
                terrain.settings(document.shown(state), problems);
            }
            if (state.plants != shown.plants && state.plants.isLike(shown.plants)) {
                float[] box = {Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
                state.plants.different(shown.plants, (x0, z0, x1, z1) -> {
                    box[0] = Math.min(box[0], x0);
                    box[1] = Math.min(box[1], z0);
                    box[2] = Math.max(box[2], x1);
                    box[3] = Math.max(box[3], z1);
                });
                terrain.changePlants(state.plants.data(), box[0] + corner.x + 0.01f, box[1] + corner.z + 0.01f,
                        box[2] + corner.x - 0.01f, box[3] + corner.z - 0.01f);
            }
            shown = state;
        }
        terrain.guides(lines ? lineMetres : 0f, steep ? steepFrom : 0f);
        terrain.update(Long.MAX_VALUE);
    }

    private void release() {
        if (terrain != null) {
            terrain.release();
            terrain = null;
        }
    }

    void leave() {
        stopRain();
        release();
        if (neighbours != null) {
            neighbours.clear();
        }
        for (int i = 0; i < around.size; i++) {
            if (world.isAlive(around.get(i))) {
                world.destroy(around.get(i));
            }
        }
        around.clear();
    }

    List<String> problems() {
        return problems;
    }

    /** All of it, in the world. */
    void extent(BoundingBox out) {
        TerrainState s = document.content();
        float low = Float.MAX_VALUE;
        float high = -Float.MAX_VALUE;
        for (int z = 0; z <= s.cellsZ; z += 8) {
            for (int x = 0; x <= s.cellsX; x += 8) {
                low = Math.min(low, s.height(x, z));
                high = Math.max(high, s.height(x, z));
            }
        }
        out.set(new Vector3(corner).add(0f, low, 0f), new Vector3(corner).add(s.sizeX(), high, s.sizeZ()));
    }

    // ---- What keys and buttons do ----

    Tool tool() {
        return tool;
    }

    void tool(Tool tool) {
        stop();
        if (tool != this.tool) {
            paths.leave();
        }
        this.tool = tool;
        message = null;
    }

    boolean isHeld() {
        return held || adjusting != 0 || paths.isMoving() || planting.isWorking();
    }

    /** Escape: takes back what is going on, or lets go of what is chosen. */
    void escape() {
        if (isHeld()) {
            stop();
        } else {
            paths.leave();
        }
    }

    boolean canEscape() {
        return isHeld() || paths.isChosen();
    }

    /** Ends what is going on, and takes it back. */
    void stop() {
        if (adjusting != 0) {
            adjusted(adjustFrom);
            adjusting = 0;
        }
        if (held) {
            changes.change(key(), "Sculpt", start -> start);
            end();
        }
        if (planting.isWorking()) {
            boolean objects = tool == Tool.OBJECTS;
            planting.stop();
            if (objects) {
                surround();   // without what was shown
            } else {
                changes.change(key(), "Plant", start -> start);
            }
        }
        if (paths.isMoving()) {
            changes.change(key(), "Change a path", start -> start);
            paths.leave();
        }
    }

    private void end() {
        held = false;
        field = null;
        holes = null;
        paint = null;
        rules = null;
        from = null;
    }

    /** From now on the mouse makes the brush larger and smaller, or stronger, until a click. */
    void adjust(boolean itsStrength) {
        stop();
        adjusting = itsStrength ? 2 : 1;
        adjustX = ImGui.getMousePosX();
        adjustFrom = adjusting == 2 ? strength() : size();
    }

    private void adjusted(float value) {
        if (adjusting == 2) {
            strength(value);
        } else {
            size(value);
        }
    }

    private float size() {
        return tool == Tool.STAMP ? stampSize : radius * 2f;
    }

    void size(float metres) {
        if (tool == Tool.STAMP) {
            stampSize = Math.max(2f, Math.min(1000f, metres));
        } else {
            radius = Math.max(LEAST, Math.min(MOST, metres / 2f));
        }
    }

    private float strength() {
        return tool == Tool.STAMP ? stampHeight : strength;
    }

    void strength(float value) {
        if (tool == Tool.STAMP) {
            stampHeight = Math.max(-1000f, Math.min(1000f, value));
        } else {
            strength = Math.max(0.1f, Math.min(100f, value));
        }
    }

    void turnStamp(float degrees) {
        turn = (turn + degrees + 360f) % 360f;
    }

    /** For the scripted checks: the stamp as the panel sets it. */
    void stamp(Kind kind, float size, float height, int seed, float rough, Join join) {
        tool(Tool.STAMP);
        this.kind = kind;
        stampSize = size;
        stampHeight = height;
        this.seed = seed;
        this.rough = rough;
        this.join = join;
    }

    /** For the scripted checks. */
    float check(String what, float... v) {
        switch (what) {
            case "tool" -> tool(Tool.values()[(int) v[0]]);
            case "brush" -> {
                size(v[0]);
                strength(v[1]);
                hard = v[2];
            }
            case "stamp" -> stamp(Kind.values()[(int) v[0]], v[1], v[2], (int) v[3], v[4], Join.ADD);
            case "guides" -> {
                lines = v[0] > 0f;
                lineMetres = v[0] > 0f ? v[0] : lineMetres;
                steep = v[1] > 0f;
                steepFrom = v[1] > 0f ? v[1] : steepFrom;
            }
            case "rain" -> rainOn(0f, 0f, Float.POSITIVE_INFINITY);
            case "layer" -> {
                tool(Tool.PAINT);
                layers.chosen = (int) v[0];
                layers.byRules = v[0] < 0f;
            }
            case "fill" -> layers.fill();
            case "fillTime" -> {
                long start = System.nanoTime();
                layers.rules().fill();
                return (System.nanoTime() - start) / 1e6f;
            }
            case "rule" -> layers.nearWater((int) v[0], v[1]);
            case "water" -> paths.height((int) v[0], v[1]);
            case "wet" -> {
                Vector3 p = at(v[0], v[1]).sub(corner);
                return waterOf(p.x, p.z);
            }
            case "weight" -> {
                TerrainState s = document.content();
                return s.weight(Math.round(v[0] / s.spacing) + s.cellsX / 2, Math.round(v[1] / s.spacing)
                        + s.cellsZ / 2, (int) v[2]) / 255f;
            }
            case "plants" -> planting.set(v[0], v[1], v[2] > 0f, (int) v[3]);
            case "plant" -> planting.fill(TerrainPlanting.What.values()[(int) v[0]]);
            case "clear" -> planting.clear();
            case "trees" -> {
                return document.content().plants.trees();
            }
            case "objects" -> {
                return objectCount();
            }
            case "tufts" -> {
                return terrain.plants().tufts();
            }
            case "raining" -> {
                return isRaining() ? 1f : 0f;
            }
            case "height" -> {
                return at(v[0], v[1]).y;
            }
            default -> throw new IllegalArgumentException(what);
        }
        return 0f;
    }

    HeightBrush brush() {
        return new HeightBrush(radius, hard, square);
    }

    private TerrainStamp stamp() {
        return kind == Kind.PICTURE && picture == null ? null
                : new TerrainStamp(kind, stampSize, stampHeight, turn, seed, rough, join, picture);
    }

    // ---- The pointer ----

    /**
     * Once per frame.
     *
     * @param ray under the pointer, or null when it is not in the scene
     * @param free whether a press there is for this
     * @return whether it has the pointer
     */
    boolean pointer(Ray ray, boolean free, boolean ctrl, boolean shift) {
        if (adjusting != 0) {
            float by = ImGui.getMousePosX() - adjustX;
            adjusted(Math.abs(adjustFrom) < 0.5f ? adjustFrom + by * 0.05f
                    : adjustFrom * (float) Math.exp(by * 0.005f));
            if (ImGui.isMouseClicked(0)) {
                adjusting = 0;
            }
            return true;
        }
        hit = ray == null || terrain == null ? null : meet(ray);
        near = hit == null ? near : 0.015f * new Vector3(hit).add(corner).dst(ray.origin);
        boolean pressed = free && ImGui.isMouseClicked(0);
        return act(hit, pressed, ImGui.isMouseDown(0), ctrl, shift, Math.min(0.05f, Gdx.graphics.getDeltaTime()))
                || free;
    }

    /** Where a ray meets the ground, from the corner; over a hole, at the height of the last place. */
    private Vector3 meet(Ray ray) {
        Vector3 out = new Vector3();
        if (terrain.raycast(ray.origin, ray.direction, 4000f, out)) {
            return out.sub(corner);
        }
        if (tool == Tool.HOLE && ray.direction.y < -0.01f) {
            float y = hit != null ? hit.y : TerrainDocument.first(document.content());
            ray.getEndPoint(out, (corner.y + y - ray.origin.y) / ray.direction.y).sub(corner);
            TerrainState s = document.content();
            if (out.x >= 0f && out.z >= 0f && out.x <= s.sizeX() && out.z <= s.sizeZ()) {
                return out;
            }
        }
        return null;
    }

    /** What {@link #pointer} does with the place it found; for tests and the scripted checks too. */
    boolean act(Vector3 at, boolean pressed, boolean down, boolean ctrl, boolean shift, float seconds) {
        if (erosion != null) {
            return false;   // the ground is being worked on
        }
        if (tool == Tool.PATH) {
            paths.path(at, pressed, down, near);
            return pressed || paths.isMoving();
        }
        if (tool == Tool.WATER) {
            paths.water(at, pressed, near);
            return pressed;
        }
        if (tool.plants() != null) {
            return plant(at, pressed, down, ctrl, seconds);
        }
        if (pressed && at != null && !held) {
            strokes++;
            message = null;
            if (tool == Tool.STAMP) {
                putStamp(at, ctrl);
                return true;
            }
            if (tool == Tool.RAIN) {
                rainOn(at.x, at.z, radius);
                return true;
            }
            held = true;
            this.down = ctrl;
            from = new Vector3(at);
            last.set(at);
            field = new HeightField(document.content().under());
            holes = field.start;
            if (tool == Tool.PAINT) {
                paint = new LayerPaint(field.start);
                rules = layers.byRules ? layers.rules() : null;
            }
        }
        if (!held) {
            return false;
        }
        if (at != null) {
            work(at, shift, seconds);
        }
        if (!down) {
            end();
        }
        return true;
    }

    private boolean plant(Vector3 at, boolean pressed, boolean down, boolean ctrl, float seconds) {
        if (pressed && at != null && !planting.isWorking()) {
            strokes++;
            message = null;
            this.down = ctrl;
            last.set(at);
            planting.begin(tool.plants(), ctrl);
            planting.one(at.x, at.z);
        }
        if (!planting.isWorking()) {
            return false;
        }
        if (at != null && !(planting.isSingle() && tool == Tool.TREES && !this.down)) {
            float way = (float) Math.hypot(at.x - last.x, at.z - last.z);
            int dabs = Math.min(32, 1 + (int) (way / (radius * 0.4f)));
            float part = 1f - (float) Math.exp(-strength * seconds / dabs);
            for (int i = 1; i <= dabs; i++) {
                float t = (float) i / dabs;
                planting.dab(brush(), last.x + (at.x - last.x) * t, last.z + (at.z - last.z) * t, part);
            }
            planting.show();
            last.set(at);
        }
        if (!down) {
            planting.end(true);
        }
        return true;
    }

    TerrainPlanting planting() {
        return planting;
    }

    private void work(Vector3 at, boolean smooth, float seconds) {
        HeightBrush brush = brush();
        if (tool == Tool.RAMP) {
            Vector3 a = from;
            Vector3 b = new Vector3(at);
            edit(key(), "Make a ramp", start -> {
                HeightField of = new HeightField(start);
                brush.ramp(of, a.x, a.z, start.ground(a.x, a.z), b.x, b.z, start.ground(b.x, b.z));
                return of.done();
            });
            return;
        }
        float way = (float) Math.sqrt((at.x - last.x) * (at.x - last.x) + (at.z - last.z) * (at.z - last.z));
        int dabs = Math.min(64, 1 + (int) (way / (radius * 0.25f)));   // no gaps when the mouse is fast
        for (int i = 1; i <= dabs; i++) {
            float t = (float) i / dabs;
            dab(brush, last.x + (at.x - last.x) * t, last.z + (at.z - last.z) * t, smooth, seconds / dabs);
        }
        last.set(at);
        TerrainState now = tool == Tool.HOLE ? holes : tool == Tool.PAINT ? paint.done() : field.done();
        edit(key(), tool == Tool.PAINT ? tool.title : smooth ? "Smooth" : tool == Tool.RAISE && down ? "Lower"
                : tool == Tool.HOLE && down ? "Close the ground" : tool.title, start -> now);
    }

    private void dab(HeightBrush brush, float x, float z, boolean smooth, float seconds) {
        float part = 1f - (float) Math.exp(-strength * seconds);
        if (tool == Tool.PAINT) {
            if (smooth) {
                paint.smooth(brush, x, z, part);
            } else if (rules != null) {
                paint.byRules(brush, x, z, rules, part, layers.noise);
            } else if (down) {
                paint.takeAway(brush, x, z, layers.chosen, part, layers.noise);
            } else {
                paint.paint(brush, x, z, layers.chosen, part, layers.noise);
            }
            return;
        }
        if (smooth && tool != Tool.HOLE || tool == Tool.SMOOTH) {
            int times = 1 + Math.min(5, (int) (radius / field.start.spacing / 8f));   // wide brushes even wide bumps
            for (int i = 0; i < times; i++) {
                brush.smooth(field, x, z, part);
            }
            return;
        }
        switch (tool) {
            case RAISE -> brush.raise(field, x, z, (down ? -strength : strength) * seconds);
            case LEVEL -> brush.level(field, x, z, toHeight ? height : from.y, part);
            case ROUGH -> brush.roughen(field, x, z, (down ? -strength : strength) * seconds, seed);
            case ERASE -> brush.level(field, x, z, TerrainDocument.first(field.start), part);
            case HOLE -> holes = brush.hole(holes, x, z, !down);
            default -> { }
        }
    }

    private void putStamp(Vector3 at, boolean upsideDown) {
        TerrainStamp stamp = stamp();
        if (stamp == null) {
            message = "Choose a picture first";
            return;
        }
        TerrainStamp its = upsideDown ? new TerrainStamp(kind, stampSize, -stampHeight, turn, seed, rough,
                join == Join.HIGHER ? Join.LOWER : join == Join.LOWER ? Join.HIGHER : join, picture) : stamp;
        float x = at.x;
        float z = at.z;
        edit(key(), "Stamp: " + name(kind), start -> its.apply(start, x, z));
        strokes++;
    }

    // ---- Rain ----

    /** Lets it rain on a circle; infinite for everything. */
    void rainOn(float x, float z, float radius) {
        if (erosion != null) {
            return;
        }
        TerrainState start = document.content();
        Erosion work = new Erosion(start.under(), x, z, radius, rounds, rain, seed);
        erosionStart = start;
        eroded = null;
        erosionStopped = false;
        erosion = work;
        erosionThread = new Thread(() -> {
            eroded = work.run(() -> erosionStopped);
            erosionStopped = eroded == null;
        }, "ember-editor-rain");
        erosionThread.setDaemon(true);
        erosionThread.start();
    }

    boolean isRaining() {
        return erosion != null;
    }

    private void rainFollows() {
        if (erosion == null || erosionThread.isAlive()) {
            return;
        }
        erosion = null;
        TerrainState after = eroded;
        eroded = null;
        if (after == null) {
            message = "The rain was stopped; nothing is changed";
        } else if (document.content() != erosionStart) {
            message = "The ground was changed while it rained; let it rain again";
        } else {
            strokes++;
            edit(key(), "Rain", start -> after);
            strokes++;
        }
        erosionStart = null;
    }

    private void stopRain() {
        erosionStopped = true;
        if (erosionThread != null) {
            try {
                erosionThread.join(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        erosion = null;
    }

    // ---- Objects on the ground ----

    /** The map with its objects as high above the ground as before; null when none of them has moved. */
    MapDocument.State moved(MapDocument.State map, TerrainState before) {
        TerrainState after = document.content();
        if (!keepOnGround || !after.isLike(before)) {
            return null;
        }
        List<MapDocument.Item> moved = new ArrayList<>();
        Map<String, Float> rises = new HashMap<>();
        for (MapDocument.Item item : map.items()) {
            if (item.kind().equals(MapDocument.TERRAIN) || item.kind().equals(MapDocument.TILES)
                    || !item.parent().isEmpty() && !item.parent().startsWith("painted")) {
                continue;
            }
            float[] p = place(map, item);   // each of a painted group for itself
            float x = p[0] - corner.x;
            float z = p[2] - corner.z;
            if (x < 0f || z < 0f || x > after.sizeX() || z > after.sizeZ()) {
                continue;
            }
            float was = before.ground(x, z);
            float above = p[1] - corner.y - was;
            float by = after.ground(x, z) - was;
            if (above > -1f && above < 3f && Math.abs(by) > 0.001f) {
                rises.put(item.name(), by);
            }
        }
        for (MapDocument.Item item : map.items()) {
            float by = rises.getOrDefault(item.name(), 0f) - rises.getOrDefault(item.parent(), 0f);
            if (Math.abs(by) > 0.001f) {
                float[] p = item.numbers("position");
                moved.add(item.withNumbers("position", p[0], p[1] + by, p[2]));
            }
        }
        return moved.isEmpty() ? null : map.withAll(moved);
    }

    // ---- Lines in the scene ----

    String hint() {
        if (adjusting != 0) {
            return "Move the mouse sideways: " + (adjusting == 1 ? "size" : "strength") + "; a click keeps it, Escape "
                    + "takes it back";
        }
        return erosion != null ? "It rains; the ground can be changed again afterwards"
                : tool.help.substring(tool.help.indexOf(": ") + 2) + (tool == Tool.PATH || tool == Tool.WATER ? ""
                        : ". F size, Shift + F strength")
                + (tool == Tool.STAMP ? ", Q and Shift + Q turn it" : "") + "; Tab goes back to the map";
    }

    void shapes(DebugOverlay debug) {
        if (terrain == null) {
            return;
        }
        if (tool == Tool.PATH || tool == Tool.WATER) {
            paths.shapes(debug, tool == Tool.PATH);
            return;
        }
        if (hit == null) {
            return;
        }
        TerrainState s = document.content();
        if (tool == Tool.STAMP) {
            net(debug, s);
            return;
        }
        planting.shapes(debug);
        ring(debug, s, radius, down && isHeld() ? DOWN : PAINT);
        if (hard > 0.02f && tool != Tool.HOLE && tool != Tool.RAIN) {
            ring(debug, s, radius * hard, INSIDE);
        }
        if (tool == Tool.RAMP && held) {
            debug.line(corner.x + from.x, corner.y + from.y + 0.1f, corner.z + from.z, corner.x + hit.x,
                    corner.y + hit.y + 0.1f, corner.z + hit.z, CHOSEN);
        }
    }

    private void ring(DebugOverlay debug, TerrainState s, float r, Color colour) {
        float px = 0f;
        float pz = 0f;
        for (int i = 0; i <= ROUND; i++) {
            float a = i * 2f * (float) Math.PI / ROUND;
            float cx = (float) Math.cos(a);
            float cz = (float) Math.sin(a);
            if (square) {
                float most = Math.max(Math.abs(cx), Math.abs(cz));
                cx /= most;
                cz /= most;
            }
            float x = hit.x + cx * r;
            float z = hit.z + cz * r;
            if (i > 0) {
                line(debug, s, px, pz, x, z, colour);
            }
            px = x;
            pz = z;
        }
    }

    private void line(DebugOverlay debug, TerrainState s, float ax, float az, float bx, float bz, Color colour) {
        float lift = 0.06f + radius * 0.01f;
        debug.line(corner.x + ax, corner.y + s.ground(ax, az) + lift, corner.z + az, corner.x + bx,
                corner.y + s.ground(bx, bz) + lift, corner.z + bz, colour);
    }

    /** The ground as a click would make it. */
    private void net(DebugOverlay debug, TerrainState s) {
        TerrainStamp stamp = stamp();
        if (stamp == null) {
            return;
        }
        float base = s.ground(hit.x, hit.z);
        float[] ys = new float[(NET + 1) * (NET + 1)];
        double a = Math.toRadians(turn);
        float c = (float) Math.cos(a);
        float n = (float) Math.sin(a);
        float half = stampSize / 2f;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; i < ys.length; i++) {
                float u = (i % (NET + 1) * 2f / NET - 1f) * half;
                float v = (i / (NET + 1) * 2f / NET - 1f) * half;
                float x = u * c + v * n;
                float z = -u * n + v * c;
                if (pass == 0) {
                    ys[i] = stamp.on(s.ground(hit.x + x, hit.z + z), base, x, z);
                    continue;
                }
                for (int side = 0; side < 2; side++) {
                    int j = side == 0 ? i + 1 : i + NET + 1;
                    if (side == 0 && i % (NET + 1) == NET || side == 1 && i / (NET + 1) == NET) {
                        continue;
                    }
                    float step = 2f * half / NET;
                    float ox = side == 0 ? c * step : n * step;
                    float oz = side == 0 ? -n * step : c * step;
                    debug.line(corner.x + hit.x + x, corner.y + ys[i] + 0.1f, corner.z + hit.z + z,
                            corner.x + hit.x + x + ox, corner.y + ys[j] + 0.1f, corner.z + hit.z + z + oz, CHOSEN);
                }
            }
        }
    }

    /** A place in the world, for the scripted checks; in metres from the terrain's middle. */
    Vector3 at(float x, float z) {
        TerrainState s = document.content();
        float lx = x + s.sizeX() / 2f;
        float lz = z + s.sizeZ() / 2f;
        return new Vector3(corner.x + lx, corner.y + s.ground(lx, lz), corner.z + lz);
    }

    // ---- The panel ----

    /** Draws it; the asset that is to be opened, or null. */
    String draw() {
        String next = null;
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 420f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            problems.forEach(TerrainEditor::red);
            if (message != null) {
                ImGui.textWrapped(message);
            }
            if (host != null) {
                if (ImGui.button("Back to " + host.map)) {
                    next = host.map;
                }
                ImGui.setItemTooltip("Tab in the scene");
                if (ImGui.checkbox("Keep objects on the ground", keepOnGround)) {
                    keepOnGround = !keepOnGround;
                }
                ImGui.setItemTooltip("The map's objects near the ground rise and sink with it, in the same step.\n"
                        + "Tile maps stay where they are.");
            } else {
                ImGui.textDisabled("No map has this terrain yet: Shift + A in a map.");
            }
            ImGui.pushItemWidth(ImGui.getContentRegionAvailX() * 0.55f);
            texts.beginTexts();
            String open = sculpt();
            next = open == null ? next : open;
            if (tool.plants() == null && ImGui.collapsingHeader("Layers")) {
                layers.draw();
            }
            if (ImGui.collapsingHeader("See")) {
                see();
            }
            if (ImGui.collapsingHeader("Size and height files")) {
                sizeAndFiles();
            }
            ImGui.popItemWidth();
        }
        ImGui.end();
        return next;
    }

    private static void red(String text) {
        Tones.PROBLEM.push();
        ImGui.textWrapped(text);
        ImGui.popStyleColor();
    }

    /** The asset that is to be opened, or null. */
    private String sculpt() {
        String open = null;
        ImGui.separator();
        for (Tool each : Tool.values()) {
            if (each.ordinal() % 3 != 0) {
                ImGui.sameLine(ImGui.getWindowWidth() / 3f * (each.ordinal() % 3) + 4f);
            }
            if (ImGui.radioButton(each.title, tool == each)) {
                tool(each);
            }
            ImGui.setItemTooltip(each.help);
        }
        ImGui.separator();
        ImGui.beginDisabled(erosion != null);
        if (tool == Tool.STAMP) {
            stampSettings();
        } else if (tool == Tool.PATH) {
            paths.drawPaths();
        } else if (tool == Tool.WATER) {
            open = paths.drawWaters();
        } else if (tool.plants() != null) {
            brushSettings();
            planting.draw(tool.plants());
        } else {
            if (tool == Tool.PAINT) {
                layers.paintSettings();
            }
            brushSettings();
        }
        ImGui.endDisabled();
        if (erosion != null) {
            ImGui.progressBar(erosion.progress());
            if (ImGui.button("Stop the rain")) {
                erosionStopped = true;
            }
        }
        return open;
    }

    private void brushSettings() {
        f1[0] = radius * 2f;
        if (ImGui.sliderFloat("size, m", f1, 2f * LEAST, 2f * MOST, "%.1f", 32)) {   // 32: finer for small ones
            size(f1[0]);
        }
        ImGui.setItemTooltip("F in the scene, then move the mouse");
        if (tool != Tool.HOLE && tool != Tool.RAIN && tool != Tool.RAMP) {
            f1[0] = strength;
            if (ImGui.sliderFloat("strength", f1, 0.1f, 100f, "%.1f", 32)) {
                strength(f1[0]);
            }
            ImGui.setItemTooltip("Shift + F in the scene. Metres a second for Raise and Roughen");
        }
        if (tool != Tool.HOLE && tool != Tool.RAIN) {
            f1[0] = hard;
            if (ImGui.sliderFloat("hard edge", f1, 0f, 0.95f, "%.2f")) {
                hard = f1[0];
            }
            ImGui.setItemTooltip("How much of the brush works in full before it eases out");
        }
        if (tool != Tool.RAMP && tool != Tool.RAIN && ImGui.checkbox("square", square)) {
            square = !square;
        }
        switch (tool) {
            case LEVEL -> {
                if (ImGui.checkbox("to this height", toHeight)) {
                    toHeight = !toHeight;
                }
                ImGui.setItemTooltip("Without it, the height under the first click");
                ImGui.beginDisabled(!toHeight);
                f1[0] = height;
                if (ImGui.dragFloat("height, m", f1, 0.1f)) {
                    height = f1[0];
                }
                ImGui.endDisabled();
            }
            case ROUGH -> seed();
            case RAIN -> {
                i1[0] = rounds;
                if (ImGui.sliderInt("rounds", i1, 1, 40)) {
                    rounds = i1[0];
                }
                f1[0] = rain;
                if (ImGui.sliderFloat("force", f1, 0.05f, 1f, "%.2f")) {
                    rain = f1[0];
                }
                seed();
                if (ImGui.button("Rain everywhere")) {
                    rainOn(0f, 0f, Float.POSITIVE_INFINITY);
                }
            }
            default -> { }
        }
    }

    private void seed() {
        i1[0] = seed;
        if (ImGui.dragInt("seed", i1)) {
            seed = i1[0];
        }
        ImGui.setItemTooltip("Another number makes another ground");
    }

    private static String name(Enum<?> of) {
        String name = of.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private void stampSettings() {
        if (ImGui.beginCombo("shape", name(kind))) {
            for (Kind each : Kind.values()) {
                if (ImGui.selectable(name(each), each == kind)) {
                    kind = each;
                }
            }
            ImGui.endCombo();
        }
        if (kind == Kind.PICTURE) {
            pictures();
        }
        f1[0] = stampSize;
        if (ImGui.dragFloat("size, m", f1, 0.5f, 2f, 1000f, "%.1f")) {
            size(f1[0]);
        }
        ImGui.setItemTooltip("F in the scene");
        f1[0] = stampHeight;
        if (ImGui.dragFloat("height, m", f1, 0.2f)) {
            strength(f1[0]);
        }
        ImGui.setItemTooltip("Shift + F in the scene; below 0, or a click with Ctrl, turns it upside down");
        f1[0] = turn;
        if (ImGui.dragFloat("turn", f1, 1f, 0f, 360f, "%.0f")) {
            turn = f1[0];
        }
        if (kind != Kind.PICTURE) {
            f1[0] = rough;
            if (ImGui.sliderFloat("rough", f1, 0f, 1f, "%.2f")) {
                rough = f1[0];
            }
            seed();
        }
        String[] names = {"add", "the higher", "the lower"};
        for (Join each : Join.values()) {
            if (each.ordinal() > 0) {
                ImGui.sameLine();
            }
            if (ImGui.radioButton(names[each.ordinal()], join == each)) {
                join = each;
            }
        }
        ImGui.setItemTooltip("How the shape and the ground go together");
    }

    private void pictures() {
        if (pictures == null) {
            pictures = List.of();
            Path dir = assetsDir == null ? null : assetsDir.resolve(STAMPS);
            if (dir != null && Files.isDirectory(dir)) {
                try (Stream<Path> all = Files.list(dir)) {
                    pictures = all.map(f -> f.getFileName().toString()).filter(TerrainEditor::isPicture).sorted()
                            .toList();
                } catch (IOException e) {
                    message = "The pictures cannot be listed: " + e.getMessage();
                }
            }
        }
        if (ImGui.beginCombo("picture", pictureName == null ? "(choose)" : pictureName)) {
            for (String each : pictures) {
                if (ImGui.selectable(each, each.equals(pictureName))) {
                    usePicture(each);
                }
            }
            ImGui.endCombo();
        }
        if (ImGui.button("Add a picture...")) {
            files.chooseFile("Greyscale picture for a stamp", null, List.of("png", "raw", "r16"), this::addPicture);
        }
        ImGui.setItemTooltip("Copied to " + STAMPS + ", for the editor only; white is high");
    }

    private static boolean isPicture(String name) {
        String its = name.toLowerCase(Locale.ROOT);
        return its.endsWith(".png") || its.endsWith(".raw") || its.endsWith(".r16");
    }

    void addPicture(Path file) {
        String name = file.getFileName().toString();
        try {
            byte[] bytes = Files.readAllBytes(file);
            HeightPicture.read(name, bytes);
            PrefabFiles.saveBytes(assetsDir, STAMPS + name, bytes);
            pictures = null;
            usePicture(name);
        } catch (IOException e) {
            message = "The picture was not added: " + e.getMessage();
        }
    }

    void usePicture(String name) {
        try {
            byte[] bytes = PrefabFiles.readBytes(assetsDir, STAMPS + name);
            if (bytes == null) {
                throw new IOException("there is no " + STAMPS + name);
            }
            picture = HeightPicture.read(name, bytes);
            pictureName = name;
            kind = Kind.PICTURE;
        } catch (IOException e) {
            message = "The picture cannot be used: " + e.getMessage();
        }
    }

    private void see() {
        if (ImGui.checkbox("lines of equal height", lines)) {
            lines = !lines;
        }
        ImGui.beginDisabled(!lines);
        f1[0] = lineMetres;
        if (ImGui.dragFloat("metres apart", f1, 0.05f, 0.25f, 100f, "%.2f")) {
            lineMetres = Math.max(0.25f, f1[0]);
        }
        ImGui.endDisabled();
        f1[0] = grassMetres;
        if (ImGui.sliderFloat("grass up to, m", f1, 10f, 200f, "%.0f")) {
            grassMetres = f1[0];
        }
        ImGui.setItemTooltip("In this window only; games go by their graphics level");
        if (ImGui.checkbox("too steep places red", steep)) {
            steep = !steep;
        }
        ImGui.beginDisabled(!steep);
        f1[0] = steepFrom;
        if (ImGui.dragFloat("from, degrees", f1, 0.2f, 1f, 89f, "%.0f")) {
            steepFrom = Math.max(1f, Math.min(89f, f1[0]));
        }
        ImGui.setItemTooltip("What your characters can climb");
        ImGui.endDisabled();
        TerrainState s = document.content();
        ImGui.textDisabled(hit == null ? "The mouse is not on the ground" : String.format(Locale.ROOT,
                "Under the mouse: %.2f m high, %.0f degrees", s.ground(hit.x, hit.z), s.slope(hit.x, hit.z)));
    }

    // ---- Size and files ----

    private void sizeAndFiles() {
        TerrainState s = document.content();
        ImGui.text(String.format(Locale.ROOT, "%.0f x %.0f m, a height every %.1f m", s.sizeX(), s.sizeZ(), s.spacing));
        ImGui.text(String.format(Locale.ROOT, "heights from %.0f to %.0f m", s.low, s.high));
        ImGui.beginDisabled(document instanceof LandDocument);
        if (ImGui.button("Change...")) {
            newSize = new Size(s.cellsX, s.spacing);
            range[0] = s.low;
            range[1] = s.high;
            ImGui.openPopup("terrainSize");
        }
        ImGui.endDisabled();
        if (ImGui.beginPopup("terrainSize")) {
            newSize = Size.choose(newSize);
            ImGui.setNextItemWidth(160f);
            ImGui.dragFloat2("lowest, highest", range, 0.5f);
            ImGui.textDisabled("What fits stays; the middle stays in the middle.");
            boolean good = range[1] - range[0] >= 1f && range[1] - range[0] <= 4000f;
            ImGui.beginDisabled(!good || !newSize.isGood());
            if (ImGui.button("Change")) {
                resize(newSize.cells(), newSize.spacing(), range[0], range[1]);
                ImGui.closeCurrentPopup();
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
        ImGui.separatorText("Heights as a picture");
        if (ImGui.button("Read...")) {
            files.chooseFile("Heights as PNG or RAW", null, List.of("png", "raw", "r16"),
                    file -> readHeights(file, s.low, s.high));
        }
        ImGui.setItemTooltip("16-bit PNG or RAW: black is the lowest height of the terrain, white the highest");
        ImGui.sameLine();
        if (ImGui.button("Write...")) {
            files.chooseFile("Write the heights", MapDocument.stem(document.id()) + ".png", List.of("png", "raw"),
                    this::writeHeights);
        }
    }

    /** How large a terrain is, in the choices there are. */
    record Size(int cells, float spacing) {

        private static final int[] METRES = {64, 128, 256, 512};
        private static final float[] SPACINGS = {0.5f, 1f, 2f};

        boolean isGood() {
            return cells >= TerrainData.CHUNK && cells <= TerrainData.MAX_CELLS && cells % TerrainData.CHUNK == 0;
        }

        static Size choose(Size now) {
            int metres = Math.round(now.cells * now.spacing);
            float spacing = now.spacing;
            ImGui.setNextItemWidth(160f);
            if (ImGui.beginCombo("size", metres + " x " + metres + " m")) {
                for (int each : METRES) {
                    if (ImGui.selectable(each + " x " + each + " m", each == metres)) {
                        metres = each;
                    }
                }
                ImGui.endCombo();
            }
            ImGui.setNextItemWidth(160f);
            if (ImGui.beginCombo("a height every", spacing + " m")) {
                for (float each : SPACINGS) {
                    if (ImGui.selectable(each + " m", each == spacing)) {
                        spacing = each;
                    }
                }
                ImGui.endCombo();
            }
            Size out = new Size(Math.round(metres / spacing), spacing);
            if (!out.isGood()) {
                ImGui.textDisabled("Too few heights for this size: take a smaller distance");
            } else if (out.cells > 512) {
                ImGui.textDisabled("More than 512 x 512 heights are slow on phones");
            }
            return out;
        }
    }

    void resize(int cells, float spacing, float low, float high) {
        strokes++;
        edit(key(), "Change the size", start -> resized(start, cells, cells, spacing, low, high));
        strokes++;
    }

    static TerrainState resized(TerrainState old, int cellsX, int cellsZ, float spacing, float low, float high) {
        TerrainData out = new TerrainData(cellsX, cellsZ, spacing, low, high);
        float first = TerrainDocument.first(old);
        float ox = (old.sizeX() - cellsX * spacing) / 2f;
        float oz = (old.sizeZ() - cellsZ * spacing) / 2f;
        for (int z = 0; z <= cellsZ; z++) {
            for (int x = 0; x <= cellsX; x++) {
                float fx = x * spacing + ox;
                float fz = z * spacing + oz;
                if (fx < 0f || fz < 0f || fx > old.sizeX() || fz > old.sizeZ()) {
                    out.setHeight(x, z, first);
                    continue;
                }
                out.setHeight(x, z, old.ground(fx, fz));
                int nx = Math.min(old.cellsX, Math.round(fx / old.spacing));
                int nz = Math.min(old.cellsZ, Math.round(fz / old.spacing));
                out.setHole(x, z, old.hole(nx, nz));
                out.setWeights(x, z, old.weight(nx, nz, 0), old.weight(nx, nz, 1), old.weight(nx, nz, 2),
                        old.weight(nx, nz, 3));
            }
        }
        TerrainState made = new TerrainState(out, old.settings);
        return made.withPlants(old.plants.resized(made.sizeX(), made.sizeZ()));
    }

    void readHeights(Path file, float lowest, float highest) {
        try {
            HeightPicture from = HeightPicture.read(file.getFileName().toString(), Files.readAllBytes(file));
            strokes++;
            edit(key(), "Read heights", start -> from.over(start, lowest, highest));
            strokes++;
        } catch (IOException e) {
            message = "The heights were not read: " + e.getMessage();
        }
    }

    void writeHeights(Path file) {
        try {
            Files.write(file, HeightPicture.of(document.content()).write(file.getFileName().toString()));
            message = "Wrote " + file;
        } catch (IOException e) {
            message = "The heights were not written: " + e.getMessage();
        }
    }
}
