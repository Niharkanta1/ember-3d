package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.GameProject;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.procgen.AreaGround;
import dev.ember3d.kit.procgen.AreaPlan;
import dev.ember3d.kit.procgen.Ground;
import dev.ember3d.kit.procgen.GroundBuilder;
import dev.ember3d.kit.procgen.PlaceGate;
import dev.ember3d.kit.procgen.PlaceRules;
import dev.ember3d.kit.procgen.PlaceSolids;
import dev.ember3d.kit.procgen.ProcgenException;
import dev.ember3d.kit.procgen.Theme;
import dev.ember3d.kit.procgen.Themes;
import dev.ember3d.scene3d.RoomGrid;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.type.ImBoolean;
import imgui.type.ImInt;
import imgui.type.ImString;
import java.util.List;
import java.util.Locale;

/**
 * The map editor's section for a hand-made place set into generated ground (F3-090): the place header's settings and
 * gates, the place shown on sample ground of a seed and theme the designer picks, with its footprint and gates drawn,
 * and a Check button that runs the game's checks of the place over that ground.
 */
final class PlacePanel {

    private static final String[] GROUNDS = {"flatten", "keep", "carve"};
    private static final String[] SIDES = {"north", "east", "south", "west"};
    private static final Color FOOTPRINT = new Color(1f, 0.85f, 0.3f, 1f);
    private static final Color GATE = new Color(0.4f, 1f, 0.5f, 1f);
    private static final float LIFT = 0.08f;

    private final EngineContext context;
    /** The material of the sample ground, and how the IDs of the game's ground themes begin (F3-090). */
    private static final String GROUND_MATERIAL = "material.ground";
    private static final String THEME_PREFIX = "theme.";
    private final PlaceSolids solids;   // null: the check sees the ground and no objects
    private final MapDocument document;
    private final MapEditor.Changes changes;

    private World world;
    private Themes themes;
    private String themesProblem;
    private final ImInt seed = new ImInt(1);
    private final ImInt theme = new ImInt();
    private final ImBoolean show = new ImBoolean(true);
    private final ImInt choice = new ImInt();
    private final ImString text = new ImString(64);
    private final float[] f1 = new float[1];
    private final float[] f2 = new float[2];

    /** What the sample shows now: header, seed and theme, to make it again only when one changes. */
    private String shownKey;
    private GroundBuilder builder;
    private AreaGround sample;
    private PlaceRules rules;
    private List<String> headerProblems = List.of();
    private final IntArray entities = new IntArray();
    private List<String> checked;
    private String checkedKey;

    PlacePanel(EngineContext context, GameProject project, MapDocument document, MapEditor.Changes changes) {
        this.context = context;
        this.solids = project == null ? null : project.service(PlaceSolids.class);
        this.document = document;
        this.changes = changes;
    }

    void enter(World world) {
        this.world = world;
        shownKey = null;
    }

    void leave() {
        clearSample();
        world = null;
    }

    /** What the place's header says is wrong, for the map's problems. */
    List<String> problems() {
        return headerProblems;
    }

    /** Reads the header again and shows the sample ground when the header, seed or theme has changed. */
    void follow() {
        JsonValue place = document.state().place();
        String key = place == null ? null : place.toJson(com.badlogic.gdx.utils.JsonWriter.OutputType.minimal) + "|" + seed.get() + "|"
                + theme.get() + "|" + show.get();
        if (key != null && key.equals(shownKey) || key == null && shownKey == null) {
            return;
        }
        shownKey = key;
        clearSample();
        rules = null;
        headerProblems = List.of();
        if (place == null) {
            return;
        }
        headerProblems = PlaceSample.problems(document.id(), document.json());
        if (!headerProblems.isEmpty()) {
            return;
        }
        rules = PlaceSample.rules(document.id(), document.json());
        Theme t = theme();
        if (show.get() && t != null && world != null) {
            try {
                AreaPlan plan = PlaceSample.plan(rules, seed.get(), themes, t);
                builder = new GroundBuilder(context.assets(), PlaceSample.rule(rules, seed.get(), themes),
                        new Ground(), (w, area, piece, out) -> { }, GROUND_MATERIAL);
                sample = builder.buildSample(world, plan, entities);
                AreaPlan.Place p = plan.place();
                for (int i = 0; i < entities.size; i++) {
                    Transform tr = world.get(entities.get(i), Transform.class);
                    if (tr != null) {   // the place's corner at the map's origin, its floor at 0
                        tr.teleport(tr.position.x - p.originXMm() / 1000f, tr.position.y - p.floorY(),
                                tr.position.z - p.originZMm() / 1000f);
                    }
                }
            } catch (RuntimeException e) {
                headerProblems = List.of("the sample ground cannot be made: " + e.getMessage());
                clearSample();
            }
        }
    }

    private void clearSample() {
        if (world != null) {
            for (int i = 0; i < entities.size; i++) {
                world.destroy(entities.get(i));
            }
        }
        entities.clear();
        if (builder != null) {
            builder.dispose();
            builder = null;
        }
        sample = null;
    }

    private Theme theme() {
        if (themes == null && themesProblem == null) {
            try {
                themes = Themes.load(context.assets(), THEME_PREFIX);
            } catch (ProcgenException e) {
                themesProblem = String.join("; ", e.problems());
            }
        }
        if (themes == null) {
            return null;
        }
        theme.set(Math.max(0, Math.min(themes.size() - 1, theme.get())));
        return themes.list().get(theme.get());
    }

    // ---- The panel ----

    void section() {
        if (!ImGui.collapsingHeader("Place on generated ground###mapPlace")) {
            return;
        }
        JsonValue place = document.state().place();
        if (place == null) {
            ImGui.textWrapped("A hand-made place set into generated ground: the boss's arena, a safe place, a jump"
                    + " passage.");
            if (ImGui.button("Make this a place")) {
                changes.change("place make", "Make this a place", s -> s.withPlace(PlaceSample.newPlace()));
            }
            return;
        }
        ImGui.pushID("place");
        ImGui.pushItemWidth(150f);
        choice.set(Math.max(0, List.of(GROUNDS).indexOf(place.getString("ground", "flatten"))));
        if (ImGui.combo("ground", choice, GROUNDS)) {
            set("ground", new JsonValue(GROUNDS[choice.get()]));
        }
        ImGui.setItemTooltip("flatten: levelled to the floor; keep: objects set on the ground; carve: lowered by depth");
        number(place, "rim", 4f, 0f, 48f, "metres inside the footprint's edge over which the ground blends");
        if ("carve".equals(place.getString("ground", ""))) {
            number(place, "depth", 2f, 0f, 20f, "metres the ground is lowered under the floor");
        }
        number(place, "baseHeight", 0f, -20f, 20f, "metres the floor stands above where the paths meet");
        JsonValue fp = place.get("footprint");
        f2[0] = fp != null && fp.isArray() && fp.size == 2 ? fp.getFloat(0) : 32f;
        f2[1] = fp != null && fp.isArray() && fp.size == 2 ? fp.getFloat(1) : 32f;
        if (ImGui.dragFloat2("footprint", f2, 0.5f, 1f, 96f)) {
            JsonValue v = new JsonValue(JsonValue.ValueType.array);
            v.addChild(new JsonValue((double) MapDocument.rounded(f2[0])));
            v.addChild(new JsonValue((double) MapDocument.rounded(f2[1])));
            set("footprint", v);
        }
        ImGui.setItemTooltip("x and z in metres; it takes whole cells of 32 m and sits in their middle");
        text.set(place.getString("role", "normal"));
        if (ImGui.inputText("role", text) && !text.get().isBlank()) {
            set("role", new JsonValue(text.get().trim()));
        }
        number(place, "weight", 1f, 0.001f, 100f, "how often the generator takes it among those of its role");
        ImGui.popItemWidth();
        gates(place);
        if (ImGui.smallButton("No longer a place")) {
            changes.change("place remove", "No longer a place", s -> s.withPlace(null));
        }
        ImGui.separator();
        sampleControls();
        ImGui.popID();
    }

    private void gates(JsonValue place) {
        JsonValue gates = place.get("gates");
        int n = 0;
        for (JsonValue g = gates == null ? null : gates.child; g != null; g = g.next, n++) {
            ImGui.pushID(n);
            ImGui.setNextItemWidth(70f);
            choice.set(Math.max(0, List.of(SIDES).indexOf(g.getString("side", "south"))));
            int index = n;
            if (ImGui.combo("##side", choice, SIDES)) {
                gate(index, "side", new JsonValue(SIDES[choice.get()]));
            }
            ImGui.sameLine();
            ImGui.setNextItemWidth(70f);
            f1[0] = g.getFloat("offset", 0f);
            if (ImGui.dragFloat("m##offset", f1, 0.5f, 0f, 96f)) {
                gate(index, "offset", new JsonValue((double) MapDocument.rounded(f1[0])));
            }
            ImGui.sameLine();
            if (ImGui.smallButton("x")) {
                gate(index, null, null);
            }
            ImGui.popID();
        }
        if (ImGui.smallButton("Add gate")) {
            gate(-1, null, null);
        }
        ImGui.setItemTooltip("gates are at the middle of a 32 m cell edge, where the ground's paths come in");
    }

    /** Changes gate {@code index}'s {@code key}; a null key removes it; index -1 adds one. */
    private void gate(int index, String key, JsonValue value) {
        changes.change("place gate " + index + " " + key, "Change the place's gates", s -> {
            JsonValue place = s.place();
            JsonValue out = new JsonValue(JsonValue.ValueType.array);
            JsonValue gates = place.get("gates");
            int n = 0;
            for (JsonValue g = gates == null ? null : gates.child; g != null; g = g.next, n++) {
                if (n != index) {
                    out.addChild(PrefabDocument.copy(g));
                } else if (key != null) {
                    out.addChild(PrefabPanel.with(g, key, value));
                }
            }
            if (index < 0) {
                JsonValue g = new JsonValue(JsonValue.ValueType.object);
                g.addChild("side", new JsonValue("north"));
                g.addChild("offset", new JsonValue(16.0));
                out.addChild(g);
            }
            return s.withPlace(PrefabPanel.with(place, "gates", out));
        });
    }

    private void number(JsonValue place, String key, float fallback, float min, float max, String tip) {
        f1[0] = place.getFloat(key, fallback);
        if (ImGui.dragFloat(key, f1, 0.05f, min, max)) {
            set(key, new JsonValue((double) MapDocument.rounded(f1[0])));
        }
        ImGui.setItemTooltip(tip);
    }

    private void set(String key, JsonValue value) {
        changes.change("place " + key, "Change the place", s -> s.withPlace(PrefabPanel.with(s.place(), key, value)));
    }

    private void sampleControls() {
        if (theme() == null) {
            ImGui.textDisabled("No sample ground: " + themesProblem);
            return;
        }
        List<Theme> list = themes.list();
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) {
            names[i] = list.get(i).id();
        }
        ImGui.setNextItemWidth(110f);
        ImGui.combo("theme", theme, names);
        ImGui.sameLine();
        ImGui.setNextItemWidth(90f);
        ImGui.inputInt("seed", seed);
        ImGui.checkbox("Show on sample ground", show);
        ImGui.sameLine();
        ImGui.beginDisabled(rules == null);
        if (ImGui.button("Check")) {
            checked = check();
            checkedKey = shownKey;
        }
        ImGui.endDisabled();
        if (checked != null) {
            if (!java.util.Objects.equals(checkedKey, shownKey)) {
                ImGui.textDisabled("(checked before the last change)");
            }
            if (checked.isEmpty()) {
                ImGui.pushStyleColor(ImGuiCol.Text, 0.5f, 1f, 0.5f, 1f);
                ImGui.textWrapped("All well on " + names[theme.get()] + " ground, seed " + seed.get());
            } else {
                ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
                for (String line : checked) {
                    ImGui.textWrapped(line);
                }
            }
            ImGui.popStyleColor();
        }
        if (solids == null) {
            ImGui.textDisabled("objects are not counted: GameProject.service gives no PlaceSolids");
        }
    }

    /** The checks over the ground shown, or over ground made for them. */
    List<String> check() {
        Theme t = theme();
        if (rules == null || t == null) {
            return List.of("the place cannot be checked: " + (rules == null ? "its header has problems" : themesProblem));
        }
        AreaGround ground = sample != null ? sample : AreaGround.of(PlaceSample.rule(rules, seed.get(), themes),
                PlaceSample.plan(rules, seed.get(), themes, t));
        return PlaceSample.check(document.id(), document.json(), ground, solids);
    }

    // ---- The world ----

    /** The footprint on the floor and an arrow out of each gate. */
    void shapes() {
        if (rules == null) {
            return;
        }
        DebugOverlay debug = context.debug();
        float x = rules.footprintX;
        float z = rules.footprintZ;
        debug.line(0f, LIFT, 0f, x, LIFT, 0f, FOOTPRINT);
        debug.line(x, LIFT, 0f, x, LIFT, z, FOOTPRINT);
        debug.line(x, LIFT, z, 0f, LIFT, z, FOOTPRINT);
        debug.line(0f, LIFT, z, 0f, LIFT, 0f, FOOTPRINT);
        for (PlaceGate g : rules.gates) {
            boolean alongX = g.side() == RoomGrid.PLUS_Z || g.side() == RoomGrid.MINUS_Z;
            float gx = alongX ? g.offset() : g.side() == RoomGrid.PLUS_X ? x : 0f;
            float gz = alongX ? (g.side() == RoomGrid.PLUS_Z ? z : 0f) : g.offset();
            float ox = RoomGrid.stepX(g.side()) * 3f;
            float oz = RoomGrid.stepZ(g.side()) * 3f;
            debug.line(gx, LIFT, gz, gx + ox, LIFT, gz + oz, GATE);
            debug.line(gx - oz / 2f, LIFT, gz - ox / 2f, gx + oz / 2f, LIFT, gz + ox / 2f, GATE);
        }
    }

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "place panel (seed %d)", seed.get());
    }
}
