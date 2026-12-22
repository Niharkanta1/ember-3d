package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.editor.EffectFields.Field;
import dev.ember3d.devtools.internal.editor.EffectFields.Kind;
import dev.ember3d.devtools.internal.editor.EffectFields.Module;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.EffectPreview;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.GraphicsSettings;
import dev.ember3d.render.Renderer;
import imgui.ImDrawList;
import imgui.ImGui;
import imgui.flag.ImGuiButtonFlags;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiTreeNodeFlags;
import imgui.type.ImInt;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The open effect, trail or beam (F3-122): its emitters on the left, what the chosen one does on the right, and below
 * them the time line. The view shows it as the game would, with the shape of the chosen emitter.
 */
final class EffectEditor {

    /** Many calls with one key are one step. */
    interface Changes {
        void change(String key, String label, UnaryOperator<JsonValue> change);
    }

    static final String TIME = "Time line###editorTimeline";
    private static final String EMITTERS = "Emitters###editorHierarchy";
    private static final float LABEL_WIDTH = 100f;
    private static final float NAMES = 120f;
    private static final float ROW = 20f;
    private static final int RED = 0xff5050ff;
    /** What a phone of the middle takes, in milliseconds, as measured on an RMX3461. */
    static final float PHONE_PARTICLE = 0.001f;
    static final float PHONE_TRAIL = 0.026f;
    static final float PHONE_SCREEN = 0.3f;
    /** Of a frame of 16.7 ms, what effects may take there. */
    static final float PHONE_MILLIS = 4f;

    final EffectStage stage;
    private final EffectDocument document;
    private final Assets assets;
    private final Particles particles;
    private final Renderer renderer;
    private final PrefabPanel texts;
    private final Changes changes;
    private final String openMap;
    private final CurveWidget curves = new CurveWidget();
    private final EffectHandles handles = new EffectHandles();
    private final Set<String> muted = new HashSet<>();
    private String alone;
    private int chosen;
    private String problem;
    private boolean again = true;      // what is around it must be made
    private int shownRevision = -1;
    private int shownGeneration = -1;
    private Set<String> shownHidden = Set.of();
    private String dragged;            // of the time line
    private final Overdraw overdraw = new Overdraw();
    private float[] corners = new float[0];
    private int counting;
    private float worst;
    private final ImInt whole = new ImInt();
    private final GraphicsSettings phone = GraphicsSettings.of(GraphicsLevel.MEDIUM);

    EffectEditor(EffectDocument document, Assets assets, Particles particles, Renderer renderer, PrefabPanel texts,
            String openMap, JsonValue unsavedMap, Changes changes) {
        this.document = document;
        this.assets = assets;
        this.particles = particles;
        this.renderer = renderer;
        this.texts = texts;
        this.changes = changes;
        this.openMap = openMap;
        stage = new EffectStage(document.id(), document.isTrail() ? document.content() : null, assets, particles,
                renderer, unsavedMap);
    }

    EffectDocument document() {
        return document;
    }

    String problem() {
        return problem;
    }

    boolean isHeld() {
        return handles.isHeld();
    }

    void choose(int emitter) {
        chosen = emitter;
    }

    /** Whether what is around the effect is to be made again. */
    boolean isAgain() {
        return again;
    }

    IntArray show(World world, PrefabLibrary prefabs, Vector3 focus) {
        again = false;
        return stage.show(world, prefabs, focus);
    }

    /** Once a frame: hands changes to the game's particles, and plays. */
    void follow(float delta, float alpha) {
        int generation = assets.generation();
        Set<String> hidden = hidden();
        if (shownRevision != document.revision() || shownGeneration != generation || !hidden.equals(shownHidden)) {
            shownRevision = document.revision();
            shownGeneration = generation;
            shownHidden = hidden;
            try {
                particles.preview().show(document.id(), document.isTrail(),
                        EffectDocument.without(document.content(), hidden));
                problem = null;
            } catch (IllegalArgumentException e) {
                problem = e.getMessage();   // the last good one goes on
            }
            stage.walls(walls());
        }
        stage.follow(delta, alpha);
        if (--counting <= 0) {
            counting = 15;
            count();
        }
    }

    private Set<String> walls() {
        Set<String> out = new HashSet<>();
        for (JsonValue e : EffectDocument.emitters(document.content())) {
            JsonValue with = EffectDocument.value(e, "collide.with");
            if (with != null && with.isString() && !Set.of("ground", "plane").contains(with.asString())) {
                out.add(with.asString());
            }
        }
        return out;
    }

    private Set<String> hidden() {
        if (alone == null) {
            return Set.copyOf(muted);
        }
        Set<String> out = new HashSet<>();
        List<JsonValue> all = EffectDocument.emitters(document.content());
        for (int i = 0; i < all.size(); i++) {
            out.add(EffectDocument.name(all.get(i), i));
        }
        if (!out.remove(alone)) {
            alone = null;   // it has another name or is gone
            return Set.copyOf(muted);
        }
        return out;
    }

    private void count() {
        EffectPreview preview = particles.preview();
        EffectPreview.Cost cost = preview.cost();
        int most = Math.min(20_000, cost.particles() + cost.trails() * 70 + 64);
        if (corners.length < most * 12) {
            corners = new float[most * 12];
        }
        overdraw.count(corners, preview.corners(corners, renderer.camera()), renderer.camera());
        worst = Math.max(worst * 0.97f, phone(cost));
    }

    private float phone(EffectPreview.Cost cost) {
        return cost.particles() * PHONE_PARTICLE + cost.trails() * PHONE_TRAIL + overdraw.screens() * PHONE_SCREEN;
    }

    /** @param keepShowing whether maps go on showing it with its changes */
    void leave(boolean keepShowing) {
        stage.leave();
        particles.preview().show(document.id(), document.isTrail(), keepShowing && problem == null
                ? document.content() : null);
    }

    void extent(BoundingBox out) {
        Vector3 at = stage.at(new Vector3());
        out.set(new Vector3(at).add(-2.2f, -at.y, -2.2f), new Vector3(at.x + 2.2f, Math.max(2.4f, at.y + 1f),
                at.z + 2.2f));
    }

    // ---- in the view ----

    boolean pointer(TransformTool.View tools, ViewArea view, boolean free, float step) {
        JsonValue e = emitter();
        return e != null && handles.pointer(e, stage, tools, view, free, step, this::set);
    }

    void shapes(DebugOverlay debug, PerspectiveCamera camera) {
        JsonValue e = emitter();
        if (e != null) {
            handles.shapes(e, stage, camera, debug);
        }
    }

    private JsonValue emitter() {
        List<JsonValue> all = EffectDocument.emitters(document.content());
        if (all.isEmpty()) {
            return null;
        }
        chosen = Math.max(0, Math.min(all.size() - 1, chosen));
        return all.get(chosen);
    }

    // ---- changes ----

    /** Sets a value of the chosen emitter, or of the trail; null takes it away. */
    void set(String path, JsonValue value) {
        int which = chosen;
        String name = path.substring(path.lastIndexOf('.') + 1);
        if (document.isTrail()) {
            changes.change(path, "Change " + name, root -> EffectDocument.with(root, path, value));
            return;
        }
        changes.change(which + " " + path, "Change " + name, root -> EffectDocument.withEmitter(root, which,
                EffectDocument.with(EffectDocument.emitters(root).get(which), path, value)));
    }

    /** A change that stands for itself. */
    void once(String label, UnaryOperator<JsonValue> change) {
        changes.change(label + " " + document.revision(), label, change);
    }

    /** Switches a module of the chosen emitter on or off. */
    void module(String title, boolean on) {
        Module m = EffectFields.MODULES.stream().filter(each -> each.title().equals(title)).findFirst().orElseThrow();
        int which = chosen;
        once((on ? "Add " : "Remove ") + title.toLowerCase(Locale.ROOT), root -> {
            JsonValue e = EffectDocument.emitters(root).get(which);
            return EffectDocument.withEmitter(root, which, on ? m.on(e) : m.off(e));
        });
    }

    // ---- the panels ----

    void draw() {
        emittersPanel();
        fieldsPanel();
        timePanel();
    }

    private void emittersPanel() {
        ImGui.setNextWindowPos(10f, 60f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(280f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(EMITTERS)) {
            if (!document.isTrail() && document.isWhole()) {
                emitters();
                ImGui.separator();
            }
            around();
            ImGui.separator();
            cost();
        }
        ImGui.end();
    }

    private void emitters() {
        List<JsonValue> all = EffectDocument.emitters(document.content());
        chosen = Math.max(0, Math.min(all.size() - 1, chosen));
        if (ImGui.button("Add")) {
            once("Add an emitter", EffectDocument::add);
            chosen = all.size();
        }
        ImGui.beginDisabled(all.isEmpty());
        ImGui.sameLine();
        if (ImGui.button("Copy")) {
            int which = chosen;
            once("Copy an emitter", root -> EffectDocument.copy(root, which));
            chosen++;
        }
        ImGui.sameLine();
        ImGui.beginDisabled(all.size() < 2);
        if (ImGui.button("Remove")) {
            int which = chosen;
            once("Remove an emitter", root -> EffectDocument.remove(root, which));
        }
        for (int way = -1; way <= 1; way += 2) {
            ImGui.sameLine();
            int to = chosen + way;
            ImGui.beginDisabled(to < 0 || to >= all.size());
            if (ImGui.button(way < 0 ? "Up" : "Down")) {
                int from = chosen;
                once("Move an emitter", root -> EffectDocument.move(root, from, to));
                chosen = to;
            }
            ImGui.endDisabled();
        }
        ImGui.endDisabled();
        ImGui.endDisabled();
        for (int i = 0; i < all.size(); i++) {
            String name = EffectDocument.name(all.get(i), i);
            ImGui.pushID(i);
            if (ImGui.checkbox("##seen", !muted.contains(name)) && !muted.remove(name)) {
                muted.add(name);
            }
            ImGui.setItemTooltip("shown here; the file is not changed");
            ImGui.sameLine();
            if (ImGui.radioButton("##alone", name.equals(alone))) {
                alone = name.equals(alone) ? null : name;
            }
            ImGui.setItemTooltip("shows this one alone; the file is not changed");
            ImGui.sameLine();
            if (ImGui.selectable(name, i == chosen)) {
                chosen = i;
            }
            ImGui.popID();
        }
    }

    private void around() {
        ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - 90f));
        if (document.isTrail() && ImGui.beginCombo("shown as", stage.as.name().toLowerCase(Locale.ROOT))) {
            for (EffectStage.As each : EffectStage.As.values()) {
                if (ImGui.selectable(each.name().toLowerCase(Locale.ROOT), each == stage.as)) {
                    as(each);
                }
            }
            ImGui.endCombo();
        }
        if (ImGui.beginCombo("source", stage.motion.title)) {
            for (EffectStage.Motion each : EffectStage.Motion.values()) {
                if (ImGui.selectable(each.title, each == stage.motion)) {
                    motion(each);
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("what carries it moves like this");
        float[] height = {stage.height};
        if (ImGui.sliderFloat("height", height, 0f, 6f, "%.1f m")) {
            stage.height = height[0];
        }
        String place = stage.map != null ? stage.map : stage.dark ? "dark" : "light";
        if (ImGui.beginCombo("place", place)) {
            for (String each : openMap == null ? new String[] {"dark", "light"}
                    : new String[] {"dark", "light", openMap}) {
                if (ImGui.selectable(each, each.equals(place))) {
                    around(each);
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("the map is the one that was open before");
        ImGui.popItemWidth();
        if (stage.map == null) {
            if (ImGui.checkbox("wall", stage.wall)) {
                stage.wall = !stage.wall;
                again = true;
            }
            ImGui.sameLine();
            if (ImGui.checkbox("figure", stage.figure)) {
                stage.figure = !stage.figure;
                again = true;
            }
            ImGui.setItemTooltip("1.8 m tall, to compare the size");
        }
        if (stage.problem != null) {
            ImGui.textWrapped(stage.problem);
        }
    }

    void as(EffectStage.As as) {
        stage.as = as;
        stage.carry();
        motion(as == EffectStage.As.TRAIL ? EffectStage.Motion.CIRCLE : as == EffectStage.As.BLADE
                ? EffectStage.Motion.SWING : EffectStage.Motion.STAND);
    }

    void motion(EffectStage.Motion motion) {
        stage.motion = motion;
        if (motion != EffectStage.Motion.STAND && stage.height == 0f) {
            stage.height = 1f;
        }
        stage.again();
    }

    /** @param place dark, light or a map */
    void around(String place) {
        stage.dark = place.equals("dark");
        stage.map = place.equals("dark") || place.equals("light") ? null : place;
        again = true;
    }

    private void cost() {
        EffectPreview.Cost cost = stage.cost();
        line(cost.particles() + " particles", cost.particles() > phone.particles, "a phone shows "
                + phone.particles + " of all effects together");
        ImGui.sameLine();
        ImGui.textDisabled(cost.trails() + " trails, " + cost.draws() + " draws");
        ImGui.textDisabled(String.format(Locale.ROOT, "%.2f ms on this computer", cost.millis()));
        line(String.format(Locale.ROOT, "about %.1f ms on a phone, %.1f at most", phone(cost), worst),
                worst > PHONE_MILLIS, String.format(Locale.ROOT, "worked out from the particles, the trails and what "
                + "is drawn over what;\neffects should stay below %.0f ms there", PHONE_MILLIS));
        line(String.format(Locale.ROOT, "%.2f screens drawn, %d over each other", overdraw.screens(),
                overdraw.most()), overdraw.screens() * PHONE_SCREEN > PHONE_MILLIS,
                "large particles over each other are what costs most");
        float width = Math.min(ImGui.getContentRegionAvailX(), 240f);
        float cell = width / Overdraw.WIDE;
        float x0 = ImGui.getCursorScreenPosX();
        float y0 = ImGui.getCursorScreenPosY();
        ImDrawList list = ImGui.getWindowDrawList();
        list.addRectFilled(x0, y0, x0 + width, y0 + cell * Overdraw.HIGH, 0xff201810);
        for (int i = 0; i < overdraw.layers.length; i++) {
            int n = overdraw.layers[i];
            if (n > 0) {
                float x = x0 + i % Overdraw.WIDE * cell;
                float y = y0 + i / Overdraw.WIDE * cell;
                list.addRectFilled(x, y, x + cell, y + cell, heat(n));
            }
        }
        ImGui.dummy(width, cell * Overdraw.HIGH);
        ImGui.setItemTooltip("the picture from here: blue is drawn over a few times, red 16 times and more");
    }

    private static int heat(int layers) {
        float t = Math.min(1f, layers / 16f);
        return CurveWidget.packed(t < 0.5f ? new Color(0.15f, 0.3f, 0.8f, 1f).lerp(0.9f, 0.8f, 0.2f, 1f, t * 2f)
                : new Color(0.9f, 0.8f, 0.2f, 1f).lerp(1f, 0.15f, 0.1f, 1f, t * 2f - 1f));
    }

    private static void line(String text, boolean red, String help) {
        if (red) {
            ImGui.pushStyleColor(ImGuiCol.Text, RED);
        }
        ImGui.text(text);
        if (red) {
            ImGui.popStyleColor();
        }
        ImGui.setItemTooltip(help);
    }

    // ---- what the chosen emitter does ----

    private void fieldsPanel() {
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin((document.isTrail() ? "Trail" : "Emitter") + "###editorComponents")) {
            if (problem != null) {
                ImGui.pushStyleColor(ImGuiCol.Text, RED);
                ImGui.textWrapped(problem);
                ImGui.popStyleColor();
            }
            texts.beginTexts();
            ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
            if (document.isTrail()) {
                for (Field f : EffectFields.TRAIL) {
                    field(f, document.content());
                }
            } else if (!document.isWhole()) {
                ImGui.textWrapped("This effect is one kind of particle, as files of the first version are. With "
                        + "emitters it can do more; it is then played with play or an EffectSource, and no longer by "
                        + "a ParticleEmitter.");
                if (ImGui.button("Give it emitters")) {
                    once("Give it emitters", EffectDocument::whole);
                }
            } else if (emitter() != null) {
                emitterFields(emitter());
            }
            ImGui.popItemWidth();
            texts.endTexts();
        }
        ImGui.end();
    }

    private void emitterFields(JsonValue e) {
        String name = EffectDocument.name(e, chosen);
        String typed = texts.text("emitter name " + chosen, "name", name);
        if (typed != null && !typed.isBlank()) {
            String free = EffectDocument.free(EffectDocument.emitters(document.content()), typed.trim());
            int which = chosen;
            if (muted.remove(name)) {
                muted.add(free);
            }
            once("Rename an emitter", root -> EffectDocument.rename(root, which, free));
        }
        if (EffectDocument.isStarted(document.content(), name)) {
            ImGui.textWrapped("Another emitter starts it, so only its bursts count.");
        }
        for (Module m : EffectFields.MODULES) {
            ImGui.pushID(m.title());
            boolean on = m.isOn(e);
            if (m.start() != null) {
                if (ImGui.checkbox("##on", on)) {
                    module(m.title(), !on);
                }
                ImGui.setItemTooltip(on ? "takes it away, with its values" : m.help());
                ImGui.sameLine();
            }
            if (on) {
                boolean open = ImGui.collapsingHeader(m.title(), ImGuiTreeNodeFlags.DefaultOpen);
                ImGui.setItemTooltip(m.help());
                if (open) {
                    for (Field f : m.fields()) {
                        if (EffectFields.matters(f, e)) {
                            field(f, e);
                        }
                    }
                }
            } else {
                ImGui.textDisabled(m.title());
                ImGui.setItemTooltip(m.help());
            }
            ImGui.popID();
        }
    }

    private void field(Field f, JsonValue of) {
        JsonValue written = EffectDocument.value(of, f.path());
        JsonValue now = written != null ? written : f.standardValue();
        ImGui.pushID(f.path());
        boolean grey = written == null;
        if (grey) {
            ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled));
        }
        JsonValue changed = switch (f.kind()) {
            case NUMBER -> number(f, now);
            case WHOLE -> {
                whole.set(now == null || !now.isNumber() ? 0 : now.asInt());
                boolean edited = ImGui.inputInt(f.name(), whole);
                yield edited ? new JsonValue((long) within(f, whole.get())) : null;
            }
            case FLAG -> {
                boolean on = now.isBoolean() && now.asBoolean();
                yield ImGui.checkbox(f.name(), on) ? new JsonValue(!on) : null;
            }
            case WORD -> word(f, now);
            case TEXT -> {
                String text = texts.text("effect " + chosen + f.path(), f.name(), now.asString());
                yield text == null || text.isBlank() ? null : new JsonValue(text.trim());
            }
            case VECTOR -> {
                float[] v = numbers(now, 3);
                yield ImGui.dragFloat3(f.name(), v, 0.01f, f.min() == EffectFields.NONE ? 0f : f.min(),
                        f.min() == EffectFields.NONE ? 0f : 1000f) ? EffectDocument.numbers(v) : null;
            }
            case COLOR -> {
                Color c = CurveMath.color(now.asString());
                float[] v = {c.r, c.g, c.b, c.a};
                yield ImGui.colorEdit4(f.name(), v) ? new JsonValue(CurveMath.text(new Color(v[0], v[1], v[2],
                        v[3]))) : null;
            }
            case ASSET -> {
                String text = texts.pick("effect " + chosen + f.path(), f.name(),
                        now == null || !now.isString() ? "" : now.asString(), f.words().get(0), null, () -> menu(f));
                if (text != null && text.isBlank()) {
                    clear(f);
                }
                yield text == null || text.isBlank() ? null : new JsonValue(text.trim());
            }
            case EMITTER -> other(f, now);
            case RANGE -> range(f, f.name(), now);
            case OVER_LIFE -> overLife(f, now);
            case RATE -> rate(f, now);
            case ALPHA -> over(f, now, "over its life", 1f);
            case WIDTH -> width(f, now);
            case COLORS -> document.isTrail() || f.path().startsWith("trail.") ? along(f, now) : colors(f, now);
            case BURSTS -> bursts(now);
        };
        if (f.kind() != Kind.ASSET) {
            menu(f);
        }
        if (grey) {
            ImGui.popStyleColor();
        }
        if (changed != null) {
            set(f.path(), changed);
        }
        ImGui.popID();
    }

    private void menu(Field f) {
        ImGui.setItemTooltip(f.help());
        if (ImGui.beginPopupContextItem("reset")) {
            ImGui.beginDisabled(EffectDocument.value(document.isTrail() ? document.content() : emitter(), f.path())
                    == null);
            if (ImGui.menuItem("Take the value away")) {
                clear(f);
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
    }

    private void clear(Field f) {
        String path = f.path().endsWith(".decal.texture") ? f.path().substring(0, f.path().lastIndexOf('.'))
                : f.path();   // a mark needs its picture
        set(path, null);
    }

    private static float within(Field f, float v) {
        float least = Math.max(f.min(), v);
        return f.max() > 0f ? Math.min(f.max(), least) : least;
    }

    private static float drag(Field f) {
        return f.max() > 0f && f.max() <= 2f ? 0.005f : f.name().equals("angle") || f.name().equals("spread")
                || f.name().equals("turn") || f.name().equals("spin") ? 1f : 0.02f;
    }

    private static JsonValue number(Field f, JsonValue now) {
        float[] v = {now == null || !now.isNumber() ? 0f : now.asFloat()};
        return ImGui.dragFloat(f.name(), v, drag(f)) ? EffectDocument.number(within(f, v[0])) : null;
    }

    private static float[] numbers(JsonValue v, int count) {
        float[] out = new float[count];
        for (int i = 0; i < count; i++) {
            JsonValue n = v == null ? null : v.isArray() ? v.get(Math.min(i, v.size - 1)) : v;
            out[i] = n == null || !n.isNumber() ? 0f : n.asFloat();
        }
        return out;
    }

    private static JsonValue range(Field f, String label, JsonValue now) {
        float[] v = numbers(now, 2);
        float least = v[0];
        if (!ImGui.dragFloat2(label, v, drag(f))) {
            return null;
        }
        v[0] = within(f, v[0]);
        v[1] = within(f, v[1]);
        if (v[0] > v[1]) {   // the other one gives way
            if (v[0] != least) {
                v[1] = v[0];
            } else {
                v[0] = v[1];
            }
        }
        return v[0] == v[1] ? EffectDocument.number(v[0]) : EffectDocument.numbers(v);
    }

    private static JsonValue word(Field f, JsonValue now) {
        JsonValue out = null;
        String shown = now.isString() ? now.asString() : "";
        if (ImGui.beginCombo(f.name(), shown)) {
            for (String each : f.words()) {
                if (ImGui.selectable(each, each.equals(shown)) && !each.equals(shown)) {
                    out = new JsonValue(each);
                }
            }
            ImGui.endCombo();
        }
        return out;
    }

    /** Another emitter with bursts; those that would start themselves are said to be wrong by the game's reader. */
    private JsonValue other(Field f, JsonValue now) {
        JsonValue out = null;
        String shown = now == null || !now.isString() ? "" : now.asString();
        if (ImGui.beginCombo(f.name(), shown.isEmpty() ? "(nothing)" : shown)) {
            if (ImGui.selectable("(nothing)", shown.isEmpty())) {
                clear(f);
            }
            List<JsonValue> all = EffectDocument.emitters(document.content());
            for (int i = 0; i < all.size(); i++) {
                String name = EffectDocument.name(all.get(i), i);
                if (i != chosen && ImGui.selectable(name, name.equals(shown))) {
                    out = new JsonValue(name);
                    if (EffectDocument.value(all.get(i), "bursts") == null) {
                        startable(f, i, name);
                        out = null;
                    }
                }
            }
            ImGui.endCombo();
        }
        return out;
    }

    /** Starts one that had no bursts, which only come by an event. */
    private void startable(Field f, int other, String name) {
        int which = chosen;
        once("Start " + name, root -> {
            JsonValue its = EffectDocument.emitters(root).get(other);
            its = EffectDocument.with(its, "bursts", EffectDocument.parse("[[0, 8]]"));
            for (String key : List.of("rate", "loop")) {
                its = EffectDocument.with(its, key, null);
            }
            JsonValue out = EffectDocument.withEmitter(root, other, its);
            return EffectDocument.withEmitter(out, which, EffectDocument.with(EffectDocument.emitters(out).get(which),
                    f.path(), new JsonValue(name)));
        });
    }

    // ---- values with curves ----

    private JsonValue overLife(Field f, JsonValue now) {
        JsonValue value = now.isObject() ? now.get("value") : now;
        JsonValue curve = now.isObject() ? now.get("curve") : null;
        JsonValue other = range(f, f.name(), value == null ? new JsonValue(1.0) : value);
        menu(f);
        ImGui.sameLine();
        boolean on = curve != null;
        if (ImGui.checkbox("~", on)) {
            return on ? value == null ? new JsonValue(1.0) : bare(value)
                    : both(value, CurveMath.json(CurveMath.READY.get("Always 1")));
        }
        ImGui.setItemTooltip("times a curve over the particle's life");
        if (other != null) {
            return on ? both(other, curve) : other;
        }
        if (on) {
            JsonValue changed = curves.curve(f.path(), curve, f.min() == EffectFields.NONE ? f.min() : 0f, 1f);
            return changed == null ? null : both(value, changed);
        }
        return null;
    }

    private static JsonValue both(JsonValue value, JsonValue curve) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        if (value != null) {
            out = PrefabPanel.with(out, "value", value);
        }
        return PrefabPanel.with(out, "curve", curve);
    }

    private static JsonValue bare(JsonValue v) {
        JsonValue out = PrefabDocument.copy(v);
        out.name = null;
        return out;
    }

    private JsonValue rate(Field f, JsonValue now) {
        return over(f, now, "over its length", 10f);
    }

    /** A number, or a curve in its place. */
    private JsonValue over(Field f, JsonValue now, String when, float most) {
        boolean on = now.isObject() && now.has("curve");
        JsonValue out = null;
        if (on) {
            JsonValue changed = curves.curve(f.path(), now.get("curve"), 0f, most);
            out = changed == null ? null : both(null, changed);
            menu(f);
            ImGui.sameLine();
            ImGui.text(f.name());
        } else {
            out = number(f, now);
            menu(f);
        }
        ImGui.sameLine();
        if (ImGui.checkbox("~", on)) {
            float value = on ? CurveMath.highest(CurveMath.curve(now.get("curve"))) : now.isNumber() ? now.asFloat()
                    : 1f;
            out = on ? EffectDocument.number(value) : both(null, CurveMath.json(List.of(new CurveMath.Point(0f, value),
                    new CurveMath.Point(1f, value))));
        }
        ImGui.setItemTooltip("a curve " + when);
        return out;
    }

    private JsonValue width(Field f, JsonValue now) {
        JsonValue curve = now;
        if (now.isObject()) {
            curve = now.get("curve");
        } else {
            float[] v = numbers(now, 2);
            curve = CurveMath.json(List.of(new CurveMath.Point(0f, v[0]), new CurveMath.Point(1f, v[1])));
        }
        JsonValue changed = curves.curve(f.path(), curve, 0f, 0.1f);
        menu(f);
        ImGui.sameLine();
        ImGui.text(f.name());
        return changed == null ? null : both(null, changed);
    }

    /** The colour of a trail is always a gradient here. */
    private JsonValue along(Field f, JsonValue now) {
        JsonValue gradient = now.isObject() ? now.get("gradient") : null;
        if (gradient == null) {
            Color c = CurveMath.color(now.isString() ? now.asString() : "#ffffff");
            gradient = CurveMath.gradientJson(List.of(new CurveMath.Stop(0f, c),
                    new CurveMath.Stop(1f, new Color(c.r, c.g, c.b, 0f))));
        }
        ImGui.text(f.name());
        JsonValue changed = curves.gradient(f.path(), gradient);
        return changed == null ? null : gradient("gradient", null, changed);
    }

    private static JsonValue gradient(String key, JsonValue of, JsonValue gradient) {
        return PrefabPanel.with(of == null ? new JsonValue(JsonValue.ValueType.object) : of, key, gradient);
    }

    private static final String[] COLOURS = {"one", "one of two", "over its life", "over its life, one of two"};

    private JsonValue colors(Field f, JsonValue now) {
        int mode = now.isObject() ? now.has("or") ? 3 : 2 : now.isArray() ? 1 : 0;
        int next = mode;
        if (ImGui.beginCombo(f.name(), COLOURS[mode])) {
            for (int i = 0; i < COLOURS.length; i++) {
                if (ImGui.selectable(COLOURS[i], i == mode)) {
                    next = i;
                }
            }
            ImGui.endCombo();
        }
        menu(f);
        JsonValue first = now.isObject() ? now.get("gradient") : now.isArray() ? now.get(0) : now;
        JsonValue second = now.isObject() ? now.get("or") : now.isArray() && now.size > 1 ? now.get(1) : null;
        if (next != mode) {
            return colors(next, CurveMath.gradient(first), CurveMath.gradient(second == null ? first : second));
        }
        if (mode < 2) {
            JsonValue a = colour("##first", first);
            JsonValue b = mode == 1 ? colour("##second", second) : null;
            if (a == null && b == null) {
                return null;
            }
            return mode == 0 ? a : list(a == null ? first : a, b == null ? second : b);
        }
        JsonValue a = curves.gradient(f.path(), first);
        JsonValue b = mode == 3 ? curves.gradient(f.path() + ".or", second) : null;
        return a != null ? gradient("gradient", now, a) : b != null ? gradient("or", now, b) : null;
    }

    /** The same colours in another way of saying them. */
    static JsonValue colors(int mode, List<CurveMath.Stop> first, List<CurveMath.Stop> second) {
        JsonValue a = new JsonValue(CurveMath.text(first.get(0).color()));
        JsonValue b = new JsonValue(CurveMath.text(second.get(0).color()));
        if (mode == 0) {
            return a;
        }
        if (mode == 1) {
            return list(a, b);
        }
        JsonValue out = gradient("gradient", null, CurveMath.gradientJson(fading(first)));
        return mode == 2 ? out : gradient("or", out, CurveMath.gradientJson(fading(second)));
    }

    private static List<CurveMath.Stop> fading(List<CurveMath.Stop> stops) {
        if (stops.size() > 1) {
            return stops;
        }
        Color c = stops.get(0).color();
        return List.of(new CurveMath.Stop(0f, c), new CurveMath.Stop(1f, new Color(c.r, c.g, c.b, 0f)));
    }

    private static JsonValue list(JsonValue a, JsonValue b) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        out.addChild(new JsonValue(a.asString()));
        out.addChild(new JsonValue(b.asString()));
        return out;
    }

    private static JsonValue colour(String label, JsonValue now) {
        Color c = CurveMath.color(now == null || !now.isString() ? "#ffffff" : now.asString());
        float[] v = {c.r, c.g, c.b, c.a};
        return ImGui.colorEdit4(label, v) ? new JsonValue(CurveMath.text(new Color(v[0], v[1], v[2], v[3]))) : null;
    }

    private JsonValue bursts(JsonValue now) {
        List<float[]> all = burstList(now);
        boolean changed = false;
        ImGui.text("bursts");
        ImGui.sameLine();
        if (ImGui.smallButton("+")) {
            float at = all.isEmpty() ? 0f : all.get(all.size() - 1)[0] + 0.25f;
            all.add(new float[] {at, 10f, 10f});
            changed = true;
        }
        for (int i = 0; i < all.size(); i++) {
            ImGui.pushID(i);
            float[] v = all.get(i);
            float least = v[1];
            if (ImGui.dragFloat3("##burst", v, 0.05f, 0f, 4096f, "%.4g")) {
                v[1] = Math.round(v[1]);
                v[2] = Math.round(v[2]);
                if (v[1] > v[2]) {
                    v[v[1] != least ? 2 : 1] = v[v[1] != least ? 1 : 2];
                }
                changed = true;
            }
            ImGui.setItemTooltip("seconds after the delay; least and most particles");
            ImGui.sameLine();
            if (ImGui.smallButton("x")) {
                all.remove(i);
                changed = true;
            }
            ImGui.popID();
        }
        if (changed && all.isEmpty()) {
            set("bursts", null);
            return null;
        }
        return changed ? burstJson(all) : null;
    }

    static List<float[]> burstList(JsonValue v) {
        List<float[]> out = new ArrayList<>();
        for (JsonValue b = v != null && v.isArray() ? v.child : null; b != null; b = b.next) {
            if (b.isArray() && b.size >= 2) {
                out.add(new float[] {b.getFloat(0), b.getFloat(1), b.getFloat(b.size - 1)});
            }
        }
        return out;
    }

    static JsonValue burstJson(List<float[]> all) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (float[] b : all) {
            out.addChild(b[1] == b[2] ? EffectDocument.numbers(b[0], b[1]) : EffectDocument.numbers(b));
        }
        return out;
    }

    // ---- the time line ----

    private void timePanel() {
        ImGui.setNextWindowPos(400f, 500f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(620f, 200f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(TIME)) {
            playing();
            if (!document.isTrail() && document.isWhole()) {
                rows();
            }
        }
        ImGui.end();
    }

    private void playing() {
        if (ImGui.button(stage.playing ? "Pause" : "Play")) {
            stage.playing = !stage.playing;
        }
        ImGui.sameLine();
        if (ImGui.button("Step")) {
            stage.single();
        }
        ImGui.setItemTooltip("a sixtieth of a second");
        ImGui.sameLine();
        if (ImGui.button("Again")) {
            stage.again();
            stage.playing = true;
        }
        ImGui.setItemTooltip("from the start");
        ImGui.sameLine();
        ImGui.setNextItemWidth(70f);
        if (ImGui.beginCombo("speed", String.format(Locale.ROOT, "%.4g", stage.speed))) {
            for (float each : EffectStage.SPEEDS) {
                if (ImGui.selectable(String.format(Locale.ROOT, "%.4g", each), each == stage.speed)) {
                    stage.speed = each;
                }
            }
            ImGui.endCombo();
        }
        if (document.isTrail()) {
            return;
        }
        ImGui.sameLine();
        if (ImGui.checkbox("again and again", stage.loop)) {
            stage.loop = !stage.loop;
        }
        ImGui.sameLine();
        ImGui.setNextItemWidth(90f);
        whole.set(stage.seed);
        if (ImGui.inputInt("seed", whole)) {
            stage.seed = whole.get();
            stage.again();
        }
        ImGui.setItemTooltip("the same seed throws the same particles");
        ImGui.sameLine();
        ImGui.textDisabled(String.format(Locale.ROOT, "%.2f s", stage.seconds()));
    }

    /** Seconds that the time line shows. */
    private static float total(List<JsonValue> all) {
        float out = 1f;
        for (JsonValue e : all) {
            float[] life = numbers(e.has("lifetime") ? e.get("lifetime") : EffectDocument.numbers(0.5f, 1f), 2);
            float end = e.getFloat("delay", 0f) + length(e) + Math.min(10f, life[1]);
            out = Math.max(out, end);
        }
        return Math.min(60f, out * 1.1f);
    }

    /** How long an emitter makes particles, as the game works it out. */
    static float length(JsonValue e) {
        if (e.has("length") && e.get("length").isNumber()) {
            return e.getFloat("length");
        }
        if (e.getBoolean("loop", false) || e.has("rate") || e.has("perMetre")) {
            return 1f;
        }
        float out = 0f;
        for (float[] b : burstList(e.get("bursts"))) {
            out = Math.max(out, b[0]);
        }
        return out;
    }

    private void rows() {
        List<JsonValue> all = EffectDocument.emitters(document.content());
        float total = total(all);
        float width = Math.max(100f, ImGui.getContentRegionAvailX() - NAMES - 8f);
        float x0 = ImGui.getCursorScreenPosX() + NAMES;
        float y0 = ImGui.getCursorScreenPosY();
        float scale = width / total;
        ImDrawList list = ImGui.getWindowDrawList();
        ImGui.setCursorScreenPos(x0, y0);
        ImGui.invisibleButton("##ruler", width, ROW);
        if (ImGui.isItemActive()) {
            stage.show(Math.max(0f, Math.min(total, (ImGui.getMousePosX() - x0) / scale)));
        }
        ImGui.setItemTooltip("click or drag: shows the effect at that time");
        float every = total > 20f ? 5f : total > 6f ? 1f : total > 2f ? 0.5f : 0.1f;
        for (int i = 0; i * every <= total; i++) {
            float x = x0 + i * every * scale;
            list.addLine(x, y0 + 12f, x, y0 + ROW + all.size() * ROW, 0x30ffffff);
            if (i % 2 == 0) {
                list.addText(x + 2f, y0, 0xffa0a0a0, String.format(Locale.ROOT, "%.4g", i * every));
            }
        }
        for (int i = 0; i < all.size(); i++) {
            row(list, all.get(i), i, x0, y0 + ROW * (i + 1), scale, width);
        }
        float now = stage.seconds();
        if (now <= total) {
            list.addLine(x0 + now * scale, y0, x0 + now * scale, y0 + ROW * (all.size() + 1), 0xff60ffff, 1.5f);
        }
        ImGui.setCursorScreenPos(x0 - NAMES, y0 + ROW * (all.size() + 1));
        ImGui.dummy(1f, 1f);
        if (!ImGui.isMouseDown(0)) {
            dragged = null;
        }
    }

    private void row(ImDrawList list, JsonValue e, int i, float x0, float y, float scale, float width) {
        String name = EffectDocument.name(e, i);
        boolean started = EffectDocument.isStarted(document.content(), name);
        float delay = e.getFloat("delay", 0f);
        float length = length(e);
        ImGui.pushID(i);
        ImGui.setCursorScreenPos(x0 - NAMES, y);
        if (ImGui.selectable(name + "##row", i == chosen, 0, NAMES - 6f, ROW - 4f)) {
            chosen = i;
        }
        float from = x0 + (started ? 0f : delay * scale);
        float to = Math.min(x0 + width, from + Math.max(4f, length * scale));
        int fill = i == chosen ? 0xffc08040 : 0xff806040;
        boolean rate = e.has("rate") || e.has("perMetre");
        list.addRectFilled(from, y + 3f, to, y + ROW - 3f, started ? 0xff505050 : rate ? fill : fill & 0x80ffffff, 3f);
        if (e.getBoolean("loop", false) && !started) {   // goes on
            list.addRectFilled(to, y + 8f, x0 + width, y + ROW - 8f, fill & 0x60ffffff);
        }
        List<float[]> bursts = burstList(e.get("bursts"));
        for (float[] b : bursts) {
            float x = from + b[0] * scale;
            list.addTriangleFilled(x - 5f, y + 3f, x + 5f, y + 3f, x, y + ROW - 4f, 0xff80e0ff);
        }
        ImGui.setCursorScreenPos(x0, y);
        ImGui.invisibleButton("##bar", width, ROW - 1f, ImGuiButtonFlags.MouseButtonLeft);
        float at = (ImGui.getMousePosX() - x0) / scale;
        if (ImGui.isItemActivated()) {
            chosen = i;
            dragged = part(bursts, started ? 0f : delay, length, at, 6f / scale);
        }
        if (ImGui.isItemActive() && dragged != null && ImGui.getIO().getMouseDeltaX() != 0f) {
            drag(e, bursts, started ? 0f : delay, ImGui.getIO().getMouseDeltaX() / scale);
        }
        ImGui.setItemTooltip(started ? "another emitter starts it; drag its bursts"
                : "drag the bar for its delay, its end for its length, and the marks of bursts");
        ImGui.popID();
    }

    /** What of a bar is at a time: {@code "burst 0"}, {@code "length"}, {@code "delay"} or null. */
    static String part(List<float[]> bursts, float delay, float length, float at, float near) {
        for (int k = 0; k < bursts.size(); k++) {
            if (Math.abs(delay + bursts.get(k)[0] - at) < near) {
                return "burst " + k;
            }
        }
        return Math.abs(delay + length - at) < near ? "length" : at > delay && at < delay + length ? "delay" : null;
    }

    private void drag(JsonValue e, List<float[]> bursts, float delay, float by) {
        if (dragged.equals("length")) {
            set("length", EffectDocument.number(Math.max(0.01f, length(e) + by)));
        } else if (dragged.equals("delay")) {
            set("delay", EffectDocument.number(Math.max(0f, delay + by)));
        } else {
            int k = Integer.parseInt(dragged.substring(6));
            if (k < bursts.size()) {
                bursts.get(k)[0] = Math.max(0f, bursts.get(k)[0] + by);
                set("bursts", burstJson(bursts));
            }
        }
    }
}
