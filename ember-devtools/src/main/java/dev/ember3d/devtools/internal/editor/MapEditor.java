package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.math.collision.Ray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Renderer;
import dev.ember3d.scene3d.LevelLoader;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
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

    private static final Color ALSO_SELECTED = new Color(1f, 0.75f, 0.2f, 1f);
    private static final String[] COLLIDERS = {"none", "box", "circle"};

    private final EngineContext context;
    private final Renderer renderer;
    private final PrefabLibrary previews;
    private final Schema schema;
    private final MapDocument document;
    private final Changes changes;
    private final PrefabPanel components;

    private World world;         // the editor's, while it is open
    private MapView view;
    private int shownRevision;
    private int checkedRevision;
    private List<String> problems = List.of();

    /** Numbers of the selected objects; the last one is the main one, which has the handles and the panel. */
    private final List<Integer> selected = new ArrayList<>();

    /** What is being placed: its keys without name and position; null while nothing is. */
    private JsonValue placing;
    private String placingName;
    private int ghost = World.NONE;
    private final Vector3 at = new Vector3();
    private final float[] height = new float[1];

    private final ImString objectFilter = new ImString(64);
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
            Changes changes) {
        this.context = context;
        this.renderer = renderer;
        this.previews = previews;
        this.schema = schema;
        this.document = document;
        this.changes = changes;
        this.components = new PrefabPanel(context.assets(), schema, this::changeComponents);
    }

    MapDocument document() {
        return document;
    }

    /** The editor has opened: shows the map in its world. */
    void enter(World world) {
        this.world = world;
        view = new MapView(world, new LevelLoader(context.assets(), previews), document);
        shownRevision = document.revision() - 1;
        checkedRevision = document.revision() - 1;
        follow();
    }

    /** The editor has closed or opens something else. */
    void leave() {
        stopPlacing();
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
        overOf = null;
        shownRevision = document.revision() - 1;
        checkedRevision = document.revision() - 1;
    }

    /** Shows the document as it is now. */
    void follow() {
        if (shownRevision != document.revision()) {
            shownRevision = document.revision();
            view.follow(document.state());
            selected.removeIf(number -> document.state().item(number) == null);
        }
    }

    /** Asks the game's loader about the whole map, when it has changed since. */
    void check() {
        if (checkedRevision != document.revision()) {
            checkedRevision = document.revision();
            problems = view.problems();
        }
    }

    List<String> problems() {
        return problems;
    }

    // ---- Selection ----

    MapDocument.Item main() {
        return selected.isEmpty() ? null : document.state().item(selected.get(selected.size() - 1));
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

    void selectAll() {
        selected.clear();
        document.state().items().forEach(item -> selected.add(item.number()));
    }

    void deleteSelection() {
        if (!selected.isEmpty()) {
            List<Integer> gone = selection();
            changes.change("delete", "Delete " + what(), state -> state.without(gone));
        }
    }

    /** Copies the selection in place and selects the copies. */
    void duplicateSelection() {
        if (selected.isEmpty()) {
            return;
        }
        List<MapDocument.Item> copies = document.copies(selected, view.baseNames());
        changes.change("duplicate", "Duplicate " + what(), state -> {
            for (MapDocument.Item copy : copies) {
                state = state.with(copy);
            }
            return state;
        });
        selected.clear();
        copies.forEach(copy -> selected.add(copy.number()));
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
        stopPlacing();
        placing = new JsonValue(JsonValue.ValueType.object);
        if (key != null) {
            placing.addChild(key, new JsonValue(value));
        }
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
        world.get(ghost, Transform.class).teleport(at);
    }

    /** Puts one down; placing goes on. */
    void place() {
        String name = MapDocument.freeName(document.state(), view.baseNames(), placingName);
        MapDocument.Item item = document.make(name, placing).withNumbers("position", at.x, at.y, at.z);
        changes.change("place " + item.number(), "Place " + name, state -> state.with(item));
        select(item.number(), false);
    }

    // ---- The world ----

    /** Boxes around the selected objects beside the main one, which the dev tools draw. */
    void shapes() {
        for (int i = 0; i < selected.size() - 1; i++) {
            int entity = view.entity(selected.get(i));
            if (entity != World.NONE && renderer.picking().localBounds(world, entity, box, matrix)) {
                context.debug().box(box, matrix, ALSO_SELECTED);
            }
        }
    }

    // ---- Panels ----

    void draw() {
        components.beginTexts();
        mapPanel();
        objectPanel();
        components.endTexts();
        placePanel();
    }

    private void mapPanel() {
        ImGui.setNextWindowPos(10f, 120f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(300f, 260f, ImGuiCond.FirstUseEver);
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
            if (!problems.isEmpty() && ImGui.collapsingHeader(problems.size() + " problem(s)###mapProblems",
                    ImGuiTreeNodeFlags.DefaultOpen)) {
                for (String problem : problems) {
                    ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
                    ImGui.textWrapped(problem);
                    ImGui.popStyleColor();
                }
            }
            ImGui.inputTextWithHint("##objectFilter", state.items().size() + " objects; filter", objectFilter);
            String wanted = objectFilter.get().trim().toLowerCase(Locale.ROOT);
            if (ImGui.beginChild("objects")) {
                for (MapDocument.Item item : state.items()) {
                    String label = item.name() + "  (" + asset(item) + ")";
                    if (!label.toLowerCase(Locale.ROOT).contains(wanted)) {
                        continue;
                    }
                    boolean broken = view.isBroken(item.number());
                    if (broken) {
                        ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
                    }
                    if (ImGui.selectable(label + "##" + item.number(), selected.contains(item.number()))) {
                        stopPlacing();
                        select(item.number(), Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                                || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
                    }
                    if (broken) {
                        ImGui.popStyleColor();
                    }
                }
            }
            ImGui.endChild();
        }
        ImGui.end();
    }

    private static String asset(MapDocument.Item item) {
        String kind = item.kind();
        return kind.equals("marker") ? kind : kind.equals("spawn") ? "spawn " + item.text(kind) : item.text(kind);
    }

    private void objectPanel() {
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Object###editorObject")) {
            MapDocument.Item item = main();
            if (item == null) {
                ImGui.textDisabled("Click an object; Shift + click for several");
            } else {
                if (selected.size() > 1) {
                    ImGui.textDisabled(selected.size() + " selected; this is the last one:");
                }
                ImGui.pushID(item.number());
                ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 80f));
                name(item);
                kind(item);
                numbers(item, "position", 0.05f);
                numbers(item, "rotation", 0.5f);
                numbers(item, "scale", 0.02f);
                if (!item.kind().equals("prefab")) {
                    collider(item);
                }
                ImGui.popItemWidth();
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
            set(item, "name", "Rename " + item.name(), new JsonValue(free));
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

    private void collider(MapDocument.Item item) {
        String now = item.text("collider");
        if (ImGui.beginCombo("collider", now.isEmpty() ? COLLIDERS[0] : now)) {
            for (String each : COLLIDERS) {
                if (ImGui.selectable(each, each.equals(now))) {
                    set(item, "collider", "Change " + item.name(),
                            each.equals(COLLIDERS[0]) ? null : new JsonValue(each));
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
