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
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.core.Log;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Renderer;
import dev.ember3d.shapes.LevelShape;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * The greybox builder of the open map (F3-170): its panel, drawing shapes with the mouse, and the measures of the
 * selected one. What is drawn becomes ordinary objects of the map.
 */
final class Greybox {

    static final String WINDOW = "Greybox###editorGreybox";
    private static final Color LINE = new Color(1f, 0.8f, 0.2f, 1f);
    private static final Color WRONG = new Color(1f, 0.3f, 0.3f, 1f);
    private static final Color STEPS = new Color(0.4f, 1f, 0.5f, 1f);
    private static final Color JUMPS = new Color(0.3f, 0.8f, 1f, 1f);
    private static final float ABOVE = 0.01f;

    private final MapEditor map;
    private final GreyboxSettings settings;
    private final PrefabPanel components;
    private final MapEditor.Changes changes;
    private final EngineContext context;
    private final Renderer renderer;

    private World world;
    private MapView view;
    private ShapeTool tool;
    private long leftFrame = -1;
    private boolean pressed;
    private String ghostText = "";
    private final IntArray ghosts = new IntArray();
    private SurfacePick surface;
    private int surfaceRevision;

    // The opening under the pointer
    private MapDocument.Item wall;
    private JsonValue opened;
    private final Matrix4 wallPlace = new Matrix4();
    private final float[] hole = new float[4];
    private float wallFront;
    private String why = "";

    private final float[] f3 = new float[3];
    private final ImInt whole = new ImInt();
    private String refused;   // why the last typed measure was not taken

    Greybox(MapEditor map, GreyboxSettings settings, PrefabPanel components, MapEditor.Changes changes,
            EngineContext context, Renderer renderer) {
        this.map = map;
        this.settings = settings;
        this.components = components;
        this.changes = changes;
        this.context = context;
        this.renderer = renderer;
    }

    void enter(World world, MapView view) {
        this.world = world;
        this.view = view;
        surface = null;
    }

    /** Assets were made again or the map closes. */
    void leave() {
        stop();
        surface = null;
        painted = null;
    }

    // ---- Drawing ----

    boolean isOn() {
        return tool != null;
    }

    /** Whether the keys belong to a shape that is being drawn; also in the frame in which that ended. */
    boolean hasKeys() {
        return tool != null && tool.stage() != ShapeTool.Stage.START
                || leftFrame == Gdx.graphics.getFrameId();
    }

    void start(ShapeTool.What what) {
        map.stopPlacing();   // also ends another tool
        tool = new ShapeTool(what, settings);
    }

    void stop() {
        clearGhosts();
        tool = null;
        wall = null;
        opened = null;
        pressed = false;
    }

    /** Whether this is what is drawn now. */
    boolean draws(ShapeTool.What what) {
        return tool != null && tool.what == what;
    }

    boolean keepsCorners() {
        return settings.corners;
    }

    String hint() {
        return tool.problem().isEmpty() ? why.isEmpty() ? tool.hint() : why : tool.problem();
    }

    private void clearGhosts() {
        for (int i = 0; i < ghosts.size; i++) {
            if (world.isAlive(ghosts.get(i))) {
                view.unload(ghosts.get(i));
            }
        }
        ghosts.clear();
        ghostText = "";
    }

    /** Metres; 0 while Ctrl is held. @param snap the editor's own step when it snaps, else 0 */
    private float step(float snap) {
        return SceneTools.ctrl() ? 0f : snap > 0f ? snap : settings.grid[0];
    }

    /**
     * The pointer and the keys, once per frame.
     *
     * @param inView whether the pointer is over the scene and nothing else has it
     * @param snap the editor's step, or 0
     */
    void frame(boolean inView, SceneTools tools, ViewArea area, float snap) {
        if (tool == null) {
            return;
        }
        float px = ImGui.getMousePosX() - area.x();
        float py = ImGui.getMousePosY() - area.y();
        Ray ray = new Ray().set(tools.ray(px, py));
        float step = step(snap);
        if (!ImGui.getIO().getWantTextInput()) {
            keys();
        }
        if (tool == null) {
            return;
        }
        if (tool.what.isOpening()) {
            opening(inView ? ray : null, step);
            if (opened != null && ImGui.isMouseClicked(0)) {
                JsonValue shape = opened;
                MapDocument.Item in = wall;
                changes.change("greybox opening", "Make a " + tool.what.word.toLowerCase(Locale.ROOT) + " in "
                        + in.name(), state -> state.with(in.with(MapDocument.SHAPE, shape)));
                map.select(in.number(), false);
            }
            return;
        }
        if (inView) {
            tool.move(ray, step);
        }
        boolean done = false;
        if (inView && ImGui.isMouseClicked(0)) {
            SurfacePick.Hit hit = tool.stage() == ShapeTool.Stage.START ? surface().nearest(ray, this::isNoGhost)
                    : null;
            Vector3 at = hit != null ? hit.point() : ground(ray);
            if (tool.stage() != ShapeTool.Stage.START || at != null) {
                done = tool.press(at, hit != null ? hit.normal() : Vector3.Y, hit != null, step);
                pressed = true;
            }
        } else if (pressed && !ImGui.isMouseDown(0)) {
            pressed = false;
            done = tool.release();
        }
        if (done) {
            make();
        }
        follow();
        String measures = tool.measures();
        if (!measures.isEmpty()) {
            label(measures);
        }
    }

    private void keys() {
        if (tool.stage() == ShapeTool.Stage.START) {
            return;
        }
        for (int i = 0; i < 10; i++) {
            if (SceneTools.pressed(Input.Keys.NUM_0 + i) || SceneTools.pressed(Input.Keys.NUMPAD_0 + i)) {
                tool.type((char) ('0' + i));
            }
        }
        if (SceneTools.pressed(Input.Keys.PERIOD) || SceneTools.pressed(Input.Keys.NUMPAD_DOT)
                || SceneTools.pressed(Input.Keys.COMMA)) {
            tool.type('.');
        }
        if (SceneTools.pressed(Input.Keys.BACKSPACE)) {
            tool.untype();
        }
        if (SceneTools.pressed(Input.Keys.TAB)) {
            tool.next();
        }
        if (SceneTools.pressed(Input.Keys.R)) {
            tool.quarter();
        }
        if ((SceneTools.pressed(Input.Keys.ENTER) || SceneTools.pressed(Input.Keys.NUMPAD_ENTER)) && tool.enter()) {
            make();
        } else if (SceneTools.pressed(Input.Keys.ESCAPE)) {
            tool.back();
            left();
        }
    }

    private void left() {
        leftFrame = Gdx.graphics.getFrameId();
        pressed = false;
    }

    /** Where the ray meets the ground, or null. */
    private static Vector3 ground(Ray ray) {
        float distance = -ray.origin.y / ray.direction.y;
        return distance > 0f && distance < 3000f ? ray.getEndPoint(new Vector3(), distance) : null;
    }

    private SurfacePick surface() {
        if (surface == null || surfaceRevision != map.document().revision()) {
            surface = new SurfacePick(world, context.assets(), renderer.picking());
            surfaceRevision = map.document().revision();
        }
        return surface;
    }

    private boolean isNoGhost(int entity) {
        for (int e = entity; e != World.NONE; e = world.has(e, Transform.class) ? world.transforms().getParent(e)
                : World.NONE) {
            if (ghosts.contains(e)) {
                return false;
            }
        }
        return map.isSolid(entity);
    }

    /** Shows what would be made. */
    private void follow() {
        List<MapDocument.Item> now = items(tool.parts(), true);
        StringBuilder text = new StringBuilder();
        now.forEach(item -> text.append(PrefabFiles.inline(item.json())));
        if (!text.toString().equals(ghostText)) {
            clearGhosts();
            ghostText = text.toString();
            for (MapDocument.Item item : now) {
                int entity = view.load(item);
                if (entity != World.NONE) {
                    ghosts.add(entity);
                }
            }
        }
    }

    /** @param alone each where it is in the world, without the group */
    private List<MapDocument.Item> items(List<ShapeTool.Part> parts, boolean alone) {
        List<MapDocument.Item> out = new ArrayList<>();
        Vector3 from = new Vector3();
        String group = null;
        for (ShapeTool.Part part : parts) {
            if (part.shape() == null) {
                group = part.name();
                from.set(part.at());
                if (alone) {
                    continue;
                }
            }
            JsonValue json = new JsonValue(JsonValue.ValueType.object);
            if (!alone && group != null && part.shape() != null) {
                json.addChild("parent", new JsonValue(group));
            }
            if (part.shape() != null) {
                json.addChild(MapDocument.SHAPE, part.shape());
            }
            Vector3 at = new Vector3(part.at());
            if (alone && group != null) {
                at.add(from);
            }
            Quaternion q = part.turn();
            out.add(map.document().make(part.name(), json).withNumbers("position", at.x, at.y, at.z)
                    .withNumbers("rotation", q.getYaw(), q.getPitch(), q.getRoll()));
        }
        return out;
    }

    private void make() {
        List<ShapeTool.Part> parts = tool.parts();
        ShapeTool.What what = tool.what;
        clearGhosts();
        left();
        tool = new ShapeTool(what, settings);
        if (parts.isEmpty()) {
            return;
        }
        List<MapDocument.Item> made = map.document().adopted(items(parts, false), map.baseNames());
        changes.change("greybox " + made.get(0).number(), "Draw " + made.get(0).name(), state -> state.withAll(made));
        map.select(made.get(0).number(), false);
    }

    // ---- Openings ----

    private void opening(Ray ray, float step) {
        opened = null;
        wall = null;
        why = "";
        SurfacePick.Hit hit = ray == null ? null : surface().nearest(ray, this::isNoGhost);
        MapDocument.Item item = hit == null ? null : map.tree().item(map.number(hit.entity()));
        if (item == null) {
            return;
        }
        if (!ShapeSides.isWall(item)) {
            why = "Doors and windows go into walls and boxes of the greybox";
            return;
        }
        JsonValue shape = MapDocument.value(item.json(), MapDocument.SHAPE);
        float[] size = ShapeSides.size(shape);
        world.transforms().getWorldMatrix(map.entity(item.number()), wallPlace);
        Vector3 at = new Vector3(hit.point()).mul(new Matrix4(wallPlace).inv());
        boolean door = tool.what == ShapeTool.What.DOOR;
        float w = door ? settings.door[0] : settings.window[0];
        float h = door ? settings.door[1] : settings.window[1];
        float x = step > 0f ? Math.round(at.x / step) * step : at.x;
        x = Math.max(-size[0] / 2f + w / 2f, Math.min(size[0] / 2f - w / 2f, x));
        hole[0] = x;
        hole[1] = door ? 0f : settings.sill[0];
        hole[2] = w;
        hole[3] = h;
        wallFront = (at.z < 0f ? -1f : 1f) * (size[2] / 2f + ABOVE);
        wall = item;
        JsonValue with = ShapeSides.opened(shape, hole[0], hole[1], w, h, settings.prefab);
        List<String> problems = new ArrayList<>();
        if (LevelShape.read(with, item.name(), problems) == null || !problems.isEmpty()) {
            why = problems.isEmpty() ? "It does not fit here" : problems.get(0);
        } else {
            opened = with;
        }
    }

    // ---- What the view shows ----

    void shapes(DebugOverlay debug) {
        if (tool == null) {
            return;
        }
        if (tool.what.isOpening()) {
            if (wall != null) {
                Color colour = opened == null ? WRONG : LINE;
                Vector3[] c = new Vector3[4];
                for (int i = 0; i < 4; i++) {
                    c[i] = new Vector3(hole[0] + (i == 0 || i == 3 ? -1f : 1f) * hole[2] / 2f,
                            hole[1] + (i < 2 ? 0f : hole[3]), wallFront).mul(wallPlace);
                }
                for (int i = 0; i < 4; i++) {
                    line(debug, c[i], c[(i + 1) % 4], colour);
                }
            }
            return;
        }
        ring(debug, tool.base(ABOVE), tool.problem().isEmpty() ? LINE : WRONG);
        if (tool.isUpright() && tool.stage() == ShapeTool.Stage.HEIGHT) {
            if (settings.stepsUp[0] > 0f) {
                ring(debug, tool.base(settings.stepsUp[0]), STEPS);
            }
            if (settings.jumpsUp[0] > 0f) {
                ring(debug, tool.base(settings.jumpsUp[0]), JUMPS);
            }
        }
    }

    private static void ring(DebugOverlay debug, List<Vector3> corners, Color colour) {
        for (int i = 0; i < corners.size(); i++) {
            line(debug, corners.get(i), corners.get((i + 1) % corners.size()), colour);
        }
    }

    private static void line(DebugOverlay debug, Vector3 a, Vector3 b, Color colour) {
        debug.line(a.x, a.y, a.z, b.x, b.y, b.z, colour);
    }

    static void label(String text) {
        float size = ImGui.getFontSize();
        float left = ImGui.getMousePosX() + size * 1.4f;
        float top = ImGui.getMousePosY() + size * 0.6f;
        ImDrawList list = ImGui.getForegroundDrawList();
        list.addRectFilled(left - size * 0.4f, top - size * 0.25f, left + ImGui.calcTextSizeX(text) + size * 0.4f,
                top + size * 1.25f, ImGui.getColorU32(0f, 0f, 0f, 0.75f), size * 0.3f);
        list.addText(left, top, ImGui.getColorU32(1f, 1f, 1f, 1f), text);
    }

    // ---- The dots of the selected shape ----

    /** @param collide whether sides stop at other things */
    List<ShapeHandles.Dot> dots(boolean collide) {
        MapDocument.Item item = map.main();
        if (item == null || !item.kind().equals(MapDocument.SHAPE) || map.selection().size() != 1
                || map.isLocked(item.number())) {
            return List.of();
        }
        int entity = map.entity(item.number());
        if (entity == World.NONE || !world.isAlive(entity)) {
            return List.of();
        }
        Matrix4 place = world.transforms().getWorldMatrix(entity, new Matrix4());
        return ShapeSides.of(item, place, !collide ? null : (at, way) -> {
            SurfacePick.Hit hit = surface().nearest(new Ray(new Vector3(at).mulAdd(way, 1e-3f), way),
                    e -> map.isSolid(e) && map.number(e) != item.number());
            return hit == null ? Float.MAX_VALUE / 4f : hit.distance();
        });
    }

    /** A dot was dragged. */
    void drag(String component, String field, JsonValue value) {
        MapDocument.Item item = map.main();
        MapDocument.Item now = ShapeSides.apply(item, value);
        if (LevelShape.read(MapDocument.value(now.json(), MapDocument.SHAPE), item.name(), new ArrayList<>()) == null) {
            return;   // such as an opening that would meet another
        }
        changes.change("shape side " + item.number(), "Change " + item.name(), state -> state.with(now));
    }

    /** The step of the dots. */
    float dotStep(float snap) {
        return step(snap);
    }

    // ---- The panel ----

    void draw() {
        ImGui.setNextWindowPos(10f, 460f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(300f, 420f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            tools();
            ImGui.separatorText("Drawing");
            float wide = ImGui.getFontSize() * 6f;
            ImGui.pushItemWidth(wide);
            metres("grid", settings.grid, 0f, 10f, "Drawing and the shapes' dots snap to it; Ctrl goes free");
            metres("wall height", settings.height, 0.1f, 100f, null);
            metres("thickness", settings.thickness, 0.02f, 10f, "Of walls, floors and arches");
            metres("steps of stairs", settings.stepRise, 0.02f, 2f, "How high one is at most");
            ImGui.sliderInt("sides of cylinders", settings.sides, 3, 64);
            if (ImGui.checkbox("rooms have a ceiling", settings.ceiling)) {
                settings.ceiling = !settings.ceiling;
            }
            if (ImGui.checkbox("corners stay together", settings.corners)) {
                settings.corners = !settings.corners;
            }
            ImGui.setItemTooltip("Moving a wall of a room takes the walls, the floor and the ceiling with it");
            ImGui.popItemWidth();
            String material = material("material", settings.material.isEmpty() ? "what fits the shape"
                    : settings.material, true);
            if (material != null) {
                settings.material = material;
            }
            ImGui.separatorText("Doors and windows");
            ImGui.pushItemWidth(wide * 1.6f);
            ImGui.dragFloat2("door, m", settings.door, 0.05f, 0.1f, 20f, "%.2f");
            ImGui.dragFloat2("window, m", settings.window, 0.05f, 0.1f, 20f, "%.2f");
            ImGui.popItemWidth();
            ImGui.pushItemWidth(wide);
            metres("windows begin at", settings.sill, 0.05f, 20f, null);
            ImGui.popItemWidth();
            String prefab = asset("stands in it", settings.prefab.isEmpty() ? "nothing" : settings.prefab,
                    () -> components.ids("prefab"), "nothing");
            if (prefab != null) {
                settings.prefab = prefab.equals("nothing") ? "" : prefab;
            }
            ImGui.separatorText("The player");
            ImGui.pushItemWidth(wide);
            metres("steps up", settings.stepsUp, 0f, 5f, "A green line round a shape that is pulled up");
            metres("jumps up", settings.jumpsUp, 0f, 50f, "A blue line round a shape that is pulled up");
            ImGui.popItemWidth();
            if (map.main() != null && map.main().kind().equals(MapDocument.SHAPE)) {
                ImGui.separatorText(map.main().name());
                editing();
                if (!map.shapeEditor().isOpen()) {
                    measures(map.main());
                }
            }
            if (!map.shapeEditor().isOpen()) {
                finishing();
            }
            left(map.document().state());
        }
        ImGui.end();
    }

    /** How many greybox shapes there still are. */
    private void left(MapDocument.State state) {
        List<Integer> shapes = state.items().stream().filter(item -> item.kind().equals(MapDocument.SHAPE)
                && PrefabFiles.inline(item.json()).contains("\"ember.greybox")).map(MapDocument.Item::number).toList();
        if (!shapes.isEmpty()) {
            ImGui.separator();
            if (ImGui.button("Select " + shapes.size() + " greybox shape(s)")) {
                map.choose(shapes);
            }
        }
    }

    private void tools() {
        float gap = ImGui.getStyle().getItemSpacingX();
        float width = (ImGui.getContentRegionAvailX() - 2f * gap) / 3f;
        int i = 0;
        for (ShapeTool.What what : ShapeTool.What.values()) {
            if (i++ % 3 != 0) {
                ImGui.sameLine();
            }
            boolean on = tool != null && tool.what == what;
            if (on) {
                ImGui.pushStyleColor(ImGuiCol.Button,
                        ImGui.getColorU32(ImGuiCol.ButtonActive));
            }
            if (ImGui.button(what == ShapeTool.What.OUTLINE_ROOM ? "Free room" : what.word, width, 0f)) {
                if (on) {
                    stop();
                } else {
                    start(what);
                }
            }
            if (on) {
                ImGui.popStyleColor();
            }
            ImGui.setItemTooltip(switch (what) {
                case OUTLINE -> "Click the corners of a platform, then pull it up";
                case ROOM -> "Drag the inside of a room: floor and four walls";
                case OUTLINE_ROOM -> "Click the corners of a room with any number of walls";
                case DOOR, WINDOW -> "Click on a wall";
                case WALL -> "Drag from end to end";
                default -> "Drag the base, let go, move for the height, click";
            });
        }
    }

    private static void metres(String name, float[] value, float least, float most, String tooltip) {
        ImGui.dragFloat(name, value, 0.05f, least, most, "%.2f m");
        value[0] = Math.max(least, Math.min(most, value[0]));
        if (tooltip != null) {
            ImGui.setItemTooltip(tooltip);
        }
    }

    private String asset(String label, String now, Supplier<List<String>> ids, String none) {
        String chosen = null;
        if (ImGui.button(now + "##" + label)) {
            ImGui.openPopup("choose " + label);
        }
        if (!label.isEmpty()) {
            ImGui.sameLine();
            ImGui.text(label);
        }
        if (ImGui.beginPopup("choose " + label)) {
            List<String> all = new ArrayList<>(ids.get());
            if (none != null && !all.contains(none)) {
                all.add(0, none);
            }
            chosen = components.choose(all);
            ImGui.endPopup();
        }
        return chosen;
    }

    /** @param fitting whether "" can be chosen, for what fits the shape. @return null for no change */
    private String material(String label, String now, boolean fitting) {
        String none = "what fits the shape";
        String chosen = asset(label, now, () -> {
            List<String> all = new ArrayList<>(LevelShape.GREYBOX);
            all.addAll(components.ids("material"));
            return all;
        }, fitting ? none : null);
        return chosen == null ? null : chosen.equals(none) ? "" : chosen;
    }

    // ---- Materials from the asset browser ----

    private record Painted(int object, int face, boolean whole) {
    }

    private Painted painted;

    /** A material is held over the scene. @return why it cannot be put there, or null */
    String dragMaterial(Ray ray) {
        painted = null;
        SurfacePick.Hit hit = surface().nearest(ray, this::isNoGhost);
        MapDocument.Item item = hit == null ? null : map.tree().item(map.number(hit.entity()));
        if (item == null || !item.kind().equals(MapDocument.SHAPE)) {
            return "Materials go onto greybox shapes; Alt takes the whole shape";
        }
        ShapeMesh mesh = ShapeEditor.meshOf(item);
        world.transforms().getWorldMatrix(map.entity(item.number()), wallPlace);
        int face = mesh == null ? -1 : ShapeEditor.face(mesh, new Matrix4(wallPlace).inv(), wallPlace, ray,
                new float[1]);
        if (face < 0) {
            return "Materials go onto greybox shapes";
        }
        painted = new Painted(item.number(), face, SceneTools.alt());
        return null;
    }

    /** The material was let go there, or has left the scene. */
    void endMaterial(String material, boolean down) {
        Painted onto = painted;
        painted = null;
        if (!down || onto == null) {
            return;
        }
        MapDocument.Item item = map.tree().item(onto.object());
        if (item == null) {
            return;   // undone meanwhile
        }
        JsonValue shape = MapDocument.value(item.json(), MapDocument.SHAPE);
        JsonValue now;
        if (onto.whole() && MapDocument.value(shape, "material") != null) {
            now = PrefabDocument.copy(shape);
            now.get("material").set(material);
        } else {
            ShapeMesh mesh = ShapeEditor.meshOf(item);
            Set<Integer> faces = new TreeSet<>();
            for (int f = 0; f < mesh.faces.length; f++) {
                if (onto.whole() || f == onto.face()) {
                    faces.add(f);
                }
            }
            now = mesh.painted(faces, material).mesh().write();
        }
        changes.change("paint " + item.number(), "Paint " + item.name(),
                state -> state.with(item.with(MapDocument.SHAPE, now)));
        map.select(item.number(), false);
    }

    // ---- Finishing ----

    /** The greybox shapes among the selected objects. */
    private List<Integer> chosenShapes() {
        return ShapeFinish.shapes(map.tree(), map.selection());
    }

    private boolean fit = true;
    private boolean keepSolid = true;
    private final ImString modelName = new ImString(64);

    private void finishing() {
        List<Integer> shapes = chosenShapes();
        if (shapes.isEmpty()) {
            return;
        }
        ImGui.separatorText("Finishing " + (shapes.size() == 1 ? map.tree().item(shapes.get(0)).name()
                : shapes.size() + " shapes"));
        String asset = asset("", "Replace with...", () -> {
            List<String> all = new ArrayList<>(components.ids("prefab"));
            all.addAll(components.ids("model"));
            all.removeIf(id -> !context.assets().isLoaded(id));
            return all;
        }, null);
        ImGui.sameLine();
        if (ImGui.checkbox("fitted to its size", fit)) {
            fit = !fit;
        }
        if (asset != null) {
            replace(shapes, asset);
        }
        ImGui.setNextItemWidth(ImGui.getFontSize() * 9f);
        ImGui.inputTextWithHint("##model", "name of the model", modelName);
        ImGui.sameLine();
        String name = modelName.get().trim();
        String problem = map.modelProblem(name);
        ImGui.beginDisabled(problem != null);
        if (ImGui.button("Write as glTF")) {
            map.writeModel(shapes, name, keepSolid);
            modelName.set("");
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("For working on it in Blender; it comes into the map in place of what is seen");
        if (!name.isEmpty() && problem != null) {
            ImGui.textDisabled(problem);
        }
        if (ImGui.checkbox("the shapes stay as the solid part", keepSolid)) {
            keepSolid = !keepSolid;
        }
    }

    void replace(List<Integer> shapes, String asset) {
        BoundingBox box = map.boxOf(asset);
        if (box == null) {
            Log.get("editor").warn(asset + " has nothing to be seen that gives its size");
            return;
        }
        String kind = "model".equals(context.assets().type(asset)) ? "model" : "prefab";
        changes.change("replace", "Replace " + map.what() + " with " + asset,
                state -> ShapeFinish.replaced(state, shapes, kind, asset, box, fit));
    }

    // ---- Editing faces ----

    private void editing() {
        ShapeEditor editor = map.shapeEditor();
        if (!editor.isOpen()) {
            ImGui.beginDisabled(!editor.canOpen());
            if (ImGui.button("Edit corners and faces")) {
                editor.toggle();
            }
            ImGui.endDisabled();
            ImGui.setItemTooltip("Tab in the scene");
            return;
        }
        for (ShapeEditor.Mode mode : ShapeEditor.Mode.values()) {
            if (mode.ordinal() > 0) {
                ImGui.sameLine();
            }
            if (ImGui.radioButton(mode.name().toLowerCase(Locale.ROOT), editor.mode() == mode)) {
                editor.mode(mode);
            }
        }
        ImGui.textWrapped(editor.text());
        ImGui.beginDisabled(!editor.hasFaces());
        String material = material("material of the faces", "choose", false);
        if (material != null) {
            editor.paint(material);
        }
        if (ImGui.button("Split off")) {
            editor.split();
        }
        ImGui.setItemTooltip("The faces get corners of their own and can be moved away");
        ImGui.sameLine();
        if (ImGui.button("Flip")) {
            editor.flip();
        }
        ImGui.setItemTooltip("Seen from the other side");
        ImGui.endDisabled();
        ImGui.sameLine();
        if (ImGui.button("Done")) {
            editor.close();
        }
    }

    // ---- The measures of a shape, also in the Object panel ----

    void measures(MapDocument.Item item) {
        JsonValue shape = MapDocument.value(item.json(), MapDocument.SHAPE);
        LevelShape read = LevelShape.read(shape, item.name(), new ArrayList<>());
        if (read == null) {
            ImGui.text("a shape that cannot be read");
            return;
        }
        ImGui.pushID("shape" + item.number());
        ImGui.text(read.toString());
        ImGui.pushItemWidth(ImGui.getFontSize() * 11f);
        JsonValue size = MapDocument.value(shape, "size");
        if (size != null) {
            System.arraycopy(size.asFloatArray(), 0, f3, 0, 3);
            if (ImGui.dragFloat3("size, m", f3, 0.05f, 0.05f, 2000f, "%.2f")) {
                float[] to = f3.clone();
                change(item, "size", s -> {
                    for (int i = 0; i < 3; i++) {
                        s.get("size").get(i).set((double) MapDocument.rounded(to[i]), null);
                    }
                });
            }
        }
        one(item, shape, "radius", "radius, m");
        one(item, shape, "height", "height, m");
        one(item, shape, "thickness", "thickness, m");
        count(item, shape, "steps", 200, 1);
        count(item, shape, "sides", 64, 3);
        count(item, shape, "parts", 64, 2);
        ImGui.popItemWidth();
        if (MapDocument.value(shape, "material") != null) {
            String material = material("material", shape.getString("material"), false);
            if (material != null) {
                change(item, "material", s -> s.get("material").set(material));
            }
        } else {
            ImGui.textDisabled(String.join(", ", read.materials()));
        }
        JsonValue openings = MapDocument.value(shape, "openings");
        int index = 0;
        for (JsonValue o = openings == null ? null : openings.child; o != null; o = o.next, index++) {
            opening(item, shape, o, index);
        }
        boolean seen = json(item, "seen") == null || json(item, "seen").asBoolean();
        if (ImGui.checkbox("seen", seen)) {
            changes.change("seen", "Change " + item.name(),
                    state -> state.with(item.with("seen", seen ? new JsonValue(false) : null)));
        }
        ImGui.setItemTooltip("Without it, it is an invisible wall in the game");
        ImGui.sameLine();
        JsonValue collider = json(item, "collider");
        boolean solid = collider == null || !collider.isString() || !collider.asString().equals("none");
        if (ImGui.checkbox("solid", solid)) {
            changes.change("solid", "Change " + item.name(),
                    state -> state.with(item.with("collider", solid ? new JsonValue("none") : null)));
        }
        ImGui.setItemTooltip("Without it, everything goes through it");
        if (refused != null) {
            Tones.PROBLEM.push();
            ImGui.textWrapped(refused);
            ImGui.popStyleColor();
        }
        ImGui.popID();
    }

    private static JsonValue json(MapDocument.Item item, String key) {
        return MapDocument.value(item.json(), key);
    }

    private void opening(MapDocument.Item item, JsonValue shape, JsonValue o, int index) {
        ImGui.pushID(index);
        float[] four = {o.get("at").getFloat(0), o.get("at").getFloat(1), o.get("size").getFloat(0),
            o.get("size").getFloat(1)};
        ImGui.setNextItemWidth(Math.max(8f * ImGui.getFontSize(), Math.min(14f * ImGui.getFontSize(),
                ImGui.getContentRegionAvailX() - 2.4f * ImGui.getFontSize())));
        if (ImGui.dragFloat4("##opening", four, 0.05f, -1000f, 1000f, "%.2f")) {
            change(item, "opening " + index, s -> {
                JsonValue to = s.get("openings").get(index);
                for (int i = 0; i < 4; i++) {
                    to.get(i < 2 ? "at" : "size").get(i % 2).set((double) MapDocument.rounded(four[i]), null);
                }
            });
        }
        ImGui.setItemTooltip("Opening: along the wall, above its base, width, height; in metres"
                + (o.has("prefab") ? "\n" + o.getString("prefab") + " stands in it" : ""));
        ImGui.sameLine();
        if (ImGui.smallButton("x")) {
            JsonValue without = ShapeSides.closed(shape, index);
            changes.change("close opening", "Close an opening of " + item.name(),
                    state -> state.with(item.with(MapDocument.SHAPE, without)));
        }
        ImGui.setItemTooltip("Closes the opening");
        ImGui.popID();
    }

    private void one(MapDocument.Item item, JsonValue shape, String key, String label) {
        JsonValue v = MapDocument.value(shape, key);
        if (v != null) {
            float[] now = {v.asFloat()};
            if (ImGui.dragFloat(label, now, 0.05f, 0.05f, 2000f, "%.2f")) {
                change(item, key, s -> s.get(key).set((double) MapDocument.rounded(now[0]), null));
            }
        }
    }

    private void count(MapDocument.Item item, JsonValue shape, String key, int most, int least) {
        JsonValue v = MapDocument.value(shape, key);
        if (v != null) {
            whole.set(v.asInt());
            if (ImGui.inputInt(key, whole)) {
                long to = Math.max(least, Math.min(most, whole.get()));
                change(item, key, s -> s.get(key).set(to, null));
            }
        }
    }

    /** Changes a copy of the shape; one that cannot be is not taken, and the panel says why. */
    private void change(MapDocument.Item item, String key, Consumer<JsonValue> change) {
        JsonValue shape = PrefabDocument.copy(MapDocument.value(item.json(), MapDocument.SHAPE));
        change.accept(shape);
        List<String> problems = new ArrayList<>();
        refused = LevelShape.read(shape, item.name(), problems) == null
                ? problems.isEmpty() ? "It cannot be so" : problems.get(0) : null;
        if (refused == null) {
            changes.change("shape " + item.number() + " " + key, "Change " + item.name(),
                    state -> state.with(item.with(MapDocument.SHAPE, shape)));
        } else {
            Log.get("editor").debug(refused);
        }
    }
}
