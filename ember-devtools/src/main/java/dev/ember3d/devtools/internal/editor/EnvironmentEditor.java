package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Environments;
import dev.ember3d.render.GraphicsLevel;
import dev.ember3d.render.Model;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.QualityTier;
import dev.ember3d.render.RenderFeature;
import dev.ember3d.render.Renderer;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelLoader;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.flag.ImGuiTreeNodeFlags;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The open environment (F3-124): a map or some shapes in its light, and a panel with everything it can have. What is
 * changed shows at once, in every map with it too.
 */
final class EnvironmentEditor {

    static final String WINDOW = "Environment###editorComponents";
    private static final float LABEL_WIDTH = 130f;
    private static final String SHAPES = "(shapes)";
    static final String FLOOR = "editor.floor";
    private static final Color SUN = new Color(1f, 0.85f, 0.3f, 1f);
    private static final List<String> FROM = List.of("", "MEDIUM", "HIGH", "SEMIREALISTIC");
    private static final Map<String, String> NAMES = Map.of("ember.glow", "Bloom", "ember.grade", "Colour grading",
            "ember.vignette", "Vignette", "ember.fade", "Fade", "ember.pixelate", "Pixels", "ember.edges", "Edges",
            "ember.fxaa", "Smooth edges", "ember.focus", "Depth of field", "ember.motion", "Motion blur");

    /**
     * What a file has where it leaves a value out.
     *
     * @param kind {@code number}, {@code angle}, {@code colour} or {@code whole}
     */
    private record Field(String key, String label, String kind, double standard, double min, double max, double speed,
            String help) {
    }

    private static Field number(String key, String label, double standard, double max, double speed, String help) {
        return new Field(key, label, "number", standard, 0, max, speed, help);
    }

    private static Field between(String key, String label, double standard, double min, double max, double speed,
            String help) {
        return new Field(key, label, "number", standard, min, max, speed, help);
    }

    private static Field colour(String key, String label, String help) {
        return new Field(key, label, "colour", 0, 0, 0, 0, help);
    }

    private static final Field[] COLOURS = {colour("top", "top", "straight above"),
            colour("horizon", "horizon", "all around, and what the fog goes into"),
            colour("ground", "ground", "below the horizon")};
    private static final Field[] DISC = {number("sunSize", "sun size", 0, 90, 0.05, "of the disc, in degrees"),
            number("sunGlow", "sun glow", 0, 100, 0.01, "the light around it in the sky")};
    private static final Field[] LIGHT = {
            between("yaw", "yaw", 0, -360, 360, 0.5, "where the sun stands, in degrees; 0 is +Z"),
            between("pitch", "pitch", 45, -90, 90, 0.25, "how high it stands, in degrees"),
            colour("color", "colour", "of its light"), number("intensity", "strength", 3, 1000, 0.02, "of its light")};
    private static final Field[] AMBIENT = {colour("sky", "from above", "the light on what looks up"),
            colour("ground", "from below", "the light on what looks down"),
            number("intensity", "strength", 0.45, 1000, 0.01, "of the light without a sun")};
    private static final Field[] FOG = {number("start", "from", 0, 1e6, 0.5, "metres; nearer there is none"),
            number("end", "to", 100, 1e6, 0.5, "metres; farther there is nothing else")};
    private static final Field[] LIT_FOG = {
            number("thickness", "thickness", 0.05, 10, 0.001, "how much it hides in a metre; 0.05 hides two thirds in 20 m"),
            between("height", "height", 3, 0.01, 10_000, 0.02, "metres above 0 where it has thinned to a third"),
            between("top", "top", 100, 0.1, 10_000, 0.1, "metres above which there is none"),
            number("uneven", "uneven", 0.5, 1, 0.01, "slow clouds in it, which the wind moves"),
            number("forward", "towards you", 0.7, 0.9, 0.01, "how much brighter it is with the light behind it"),
            between("distance", "distance", 100, 1, 1000, 0.5, "metres from the camera to which it is worked out"),
            colour("color", "colour", "what it does to the light's colour")};
    private static final Field[] OCCLUSION = {
            between("radius", "radius", 0.6, 0.01, 10, 0.01, "how many metres away a thing still makes a corner darker"),
            number("strength", "strength", 1, 1, 0.01, "how much darker; 0 is not at all")};
    private static final Field[] MOON = {
            between("yaw", "yaw", 0, -360, 360, 0.5, "where the moon stands, in degrees; 0 is +Z"),
            between("pitch", "pitch", 45, -90, 90, 0.25, "how high it stands; under the horizon it gives no light"),
            number("size", "size", 2.5, 90, 0.05, "of the disc, in degrees; the real one has 0.5"),
            number("phase", "phase", 1, 1, 0.01, "1 is full, 0.5 half, 0 new"),
            colour("color", "colour", "of its light"), number("intensity", "strength", 0.8, 1000, 0.01, "of its light")};
    private static final Field[] STARS = {number("amount", "brightness", 0.6, 1, 0.01, "of the stars")};
    private static final Field[] CLOUDS = {number("cover", "cover", 0.4, 1, 0.005, "how much of the sky they hide"),
            number("speed", "speed", 1, 100, 0.02, "how fast the wind moves them; 0 stands still"),
            number("shadows", "shadows", 0.5, 1, 0.01, "how dark their shadows on the ground are")};
    private static final Field[] LOW = {between("top", "top", 1, -1e5, 1e5, 0.05, "the height it ends at, in metres"),
            between("bottom", "bottom", -1, -1e5, 1e5, 0.05, "the height it is full at, in metres"),
            number("amount", "amount", 0.5, 1, 0.01, "how much it hides"),
            colour("color", "colour", "right click: the fog's own")};
    private static final Field[] SHADOWS = {
            new Field("softness", "softness", "whole", 0, 0, 2, 1, "0 to 2; soft ones take longer to draw"),
            between("distance", "distance", 40, 1, 10_000, 0.5, "metres from the camera; fewer are sharper"),
            number("strength", "strength", 1, 1, 0.01, "how dark they are")};
    private static final Field[] GRADE = {number("exposure", "brightness", 1, 100, 0.01, "all colours are multiplied by it"),
            number("contrast", "contrast", 1, 100, 0.01, "between dark and bright"),
            number("saturation", "saturation", 1, 100, 0.01, "0 is grey"),
            colour("tint", "tint", "all colours are multiplied by it")};
    private static final Field[] EXPOSURE = {
            between("stops", "stops", 0, -20, 20, 0.02, "+1 is twice as bright, -1 half")};
    private static final Field[] AUTOMATIC = {
            between("min", "least", -4, -20, 20, 0.02, "the least it may choose, in stops; for bright places"),
            between("max", "most", 4, -20, 20, 0.02, "the most it may choose, in stops; less keeps a night dark"),
            number("toBright", "to light", 3, 1000, 0.02, "stops a second it gets used to more light"),
            number("toDark", "to dark", 1, 1000, 0.02, "stops a second it gets used to the dark")};
    private static final List<String> TONE_MAPS = List.of("", "none", "neutral", "filmic");
    private static final Field[] WIND = {between("yaw", "blows to", 0, -360, 360, 0.5, "in degrees; 0 is +Z"),
            number("speed", "speed", 2, 1000, 0.05, "metres per second"),
            number("gusts", "gusts", 0.3, 1, 0.01, "how much of it comes and goes")};

    private final EnvironmentDocument document;
    private final Assets assets;
    private final Renderer renderer;
    private final PrefabPanel texts;
    private final MaterialEditor.Changes changes;
    private final ParamFields params = new ParamFields();
    private final Map<String, PostEffect> effects = new HashMap<>();   // to ask what a shader has
    private int effectsOf = -1;

    /** The map in this light, or null for the shapes; with its changes when it was open just now. */
    private String map;
    private JsonValue unsavedMap;

    private boolean turning;    // dragging in the view turns the sun
    private boolean held;
    private int shownRevision = -1;
    private int shownGeneration;
    private String problem;
    private List<String> mistakes = List.of();
    private final float[] f1 = new float[1];
    private final float[] f3 = new float[3];
    private final int[] whole = new int[1];
    private final Color colour = new Color();

    /**
     * @param map in this environment's light; null: the first one that names it
     * @param unsavedMap its content when it has changes, or null
     */
    EnvironmentEditor(EnvironmentDocument document, Assets assets, Renderer renderer, PrefabPanel texts,
            String map, JsonValue unsavedMap, MaterialEditor.Changes changes) {
        this.document = document;
        this.assets = assets;
        this.renderer = renderer;
        this.texts = texts;
        this.changes = changes;
        this.map = map != null && assets.contains(map) && assets.isLoaded(map) ? map : firstMap();
        this.unsavedMap = this.map == null || !this.map.equals(map) ? null : unsavedMap;
    }

    EnvironmentDocument document() {
        return document;
    }

    String map() {
        return map;
    }

    String problem() {
        return problem;
    }

    /** Mistakes in the list of effects, which do not keep the rest from running. */
    List<String> mistakes() {
        return mistakes;
    }

    private List<String> maps() {
        return assets.ids().stream().filter(id -> Editor.isMap(assets, id) && assets.isLoaded(id)).sorted().toList();
    }

    private String firstMap() {
        return maps().stream().filter(id -> document.id().equals(assets.get(id, JsonValue.class)
                .getString("environment", null))).findFirst().orElse(null);
    }

    // ---- What is in its light ----

    /** Makes what shows the environment; a map that cannot be loaded gives way to the shapes. */
    IntArray show(World world, PrefabLibrary prefabs) {
        if (map != null) {
            LevelLoader loader = new LevelLoader(assets, prefabs).setStrict(false);
            try {
                Level level = unsavedMap == null ? loader.load(world, map) : loader.loadData(world, map, unsavedMap);
                return new IntArray(level.entities());
            } catch (RuntimeException e) {
                problem = map + " cannot be shown: " + e.getMessage();
                map = null;
            }
        }
        if (!assets.contains(MaterialEditor.BALL)) {
            assets.createModel(MaterialEditor.BALL, MaterialEditor.ball(48, 24));
            assets.createModel(MaterialEditor.CUBE, MaterialEditor.cube());
        }
        IntArray out = new IntArray();
        thing(world, out, FLOOR, MaterialEditor.CUBE, 0f, -0.2f, 0f, 60f, 0.2f, 60f);
        for (int i = 0; i < 7; i++) {   // some near and some far, for the fog
            float side = i % 2 == 0 ? -1.2f : 1.2f;
            thing(world, out, "editor.shape-" + i, i % 3 == 1 ? MaterialEditor.CUBE : MaterialEditor.BALL, side, 0f,
                    -i * 4f, 1f + i * 0.3f, 1f + i * 0.3f, 1f + i * 0.3f);
        }
        return out;
    }

    private static void thing(World world, IntArray out, String name, String model, float x, float y, float z,
            float width, float height, float depth) {
        int entity = world.create();
        world.setName(entity, name);
        Transform t = world.add(entity, new Transform());
        t.scale.set(width, height, depth);
        t.teleport(x, y, z);
        world.add(entity, new Model(model));
        out.add(entity);
    }

    /** Shows the environment as it is now. */
    void follow() {
        Environments environments = renderer.environment();
        int generation = assets.generation();
        if (shownRevision == document.revision() && shownGeneration == generation) {
            return;
        }
        shownRevision = document.revision();
        shownGeneration = generation;
        try {
            mistakes = environments.preview(document.id(), document.content());
            environments.show(document.id());
            problem = null;
        } catch (IllegalArgumentException | IllegalStateException e) {
            problem = e.getMessage();   // the last good one stays
        }
    }

    void enter() {
        renderer.environment().clearOver();
        renderer.environment().measure(true);
        follow();
    }

    void leave(boolean keepShowing) {
        renderer.environment().measure(false);
        if (!keepShowing) {
            renderer.environment().preview(document.id(), null);
        }
    }

    // ---- The sun in the view ----

    boolean isTurning() {
        return turning;
    }

    void turning(boolean on) {
        turning = on;
        held = false;
    }

    /** Whether the sun is held now. */
    boolean isHeld() {
        return held;
    }

    /**
     * The pointer in the view, once per frame.
     *
     * @param inside whether a press there is for this
     * @return whether it has the pointer
     */
    boolean pointer(boolean inside) {
        if (!turning) {
            return false;
        }
        if (inside && ImGui.isMouseClicked(0)) {
            held = true;
        } else if (!ImGui.isMouseDown(0)) {
            held = false;
        }
        if (held) {
            float x = ImGui.getIO().getMouseDeltaX();
            float y = ImGui.getIO().getMouseDeltaY();
            if (x != 0f || y != 0f) {
                turn(x * 0.3f, -y * 0.2f);
            }
        }
        return inside || held;
    }

    /** Turns the sun by degrees; the first turn gives a file without one its sun. */
    void turn(float yaw, float pitch) {
        float now = (float) number(document.content(), "sun", LIGHT[0]) + yaw;
        double toYaw = rounded(now - 360f * Math.round(now / 360f));
        double toPitch = rounded(MathUtils.clamp((float) number(document.content(), "sun", LIGHT[1]) + pitch, -89f,
                90f));
        changes.change("sun", "Turn the sun", root -> EnvironmentDocument.with(EnvironmentDocument.with(root, "sun",
                "yaw", new JsonValue(toYaw)), "sun", "pitch", new JsonValue(toPitch)));
    }

    private static double rounded(float degrees) {
        return Math.round(degrees * 10f) / 10.0;
    }

    /** The way to the sun, over what the camera looks at. */
    void shapes(DebugOverlay debug, PerspectiveCamera camera, Vector3 focus) {
        if (!turning) {
            return;
        }
        float size = Math.max(1f, camera.position.dst(focus) * 0.35f);
        float yaw = (float) number(document.content(), "sun", LIGHT[0]);
        float pitch = (float) number(document.content(), "sun", LIGHT[1]);
        float flat = MathUtils.cosDeg(pitch) * size;
        float x = focus.x + MathUtils.sinDeg(yaw) * flat;
        float y = focus.y + MathUtils.sinDeg(pitch) * size;
        float z = focus.z + MathUtils.cosDeg(yaw) * flat;
        debug.line(focus.x, focus.y, focus.z, x, y, z, SUN);
        debug.sphere(x, y, z, size * 0.06f, SUN);
        debug.line(focus.x, focus.y, focus.z, x, focus.y, z, SUN);
        debug.line(x, focus.y, z, x, y, z, SUN);
    }

    // ---- The panel ----

    /** Draws it; true when what is in its light must be made again. */
    boolean draw() {
        boolean again = false;
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin(WINDOW)) {
            red(problem);
            mistakes.forEach(EnvironmentEditor::red);
            texts.beginTexts();
            ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
            again = shownIn();
            sky();
            sun();
            part("ambient", "Light without a sun", AMBIENT,
                    "{ \"sky\": \"#bcd6f0\", \"ground\": \"#8a7a66\", \"intensity\": 0.5 }");
            fog();
            part("litFog", "Lit fog", LIT_FOG, "{ \"thickness\": 0.05, \"height\": 3 }");
            if (renderer.qualityTier() == QualityTier.LOW_POLY && document.part("litFog") != null
                    && !renderer.has(RenderFeature.LIT_FOG)) {
                notAsked("LIT_FOG", "or use Fog and its fog on the ground");
            }
            part("occlusion", "Dark corners", OCCLUSION, "{ \"radius\": 0.6, \"strength\": 1 }");
            if (renderer.qualityTier() == QualityTier.LOW_POLY && document.part("occlusion") != null) {
                ImGui.textColored(1f, 0.8f, 0.3f, 1f, "SEMIREALISTIC only");
                ImGui.setItemTooltip("This game is LOW_POLY: import its models with \"dark corners\"");
            }
            part("moon", "Moon", MOON, "{ \"yaw\": 200, \"pitch\": 25, \"color\": \"#c8d8ff\", \"intensity\": 0.8 }");
            part("stars", "Stars", STARS, "{ \"amount\": 0.6 }");
            part("clouds", "Clouds", CLOUDS, "{ \"cover\": 0.4 }");
            part("shadows", "Shadows", SHADOWS, "{ \"softness\": 1 }");
            exposure();
            part("grade", "Colours", GRADE, "{ \"contrast\": 1 }");
            post();
            air();
            part("wind", "Wind", WIND, "{ \"yaw\": 0, \"speed\": 2 }");
            day();
            ImGui.popItemWidth();
            texts.endTexts();
        }
        ImGui.end();
        return again;
    }

    private static void red(String text) {
        if (text != null) {
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
            ImGui.textWrapped(text);
            ImGui.popStyleColor();
        }
    }

    private boolean shownIn() {
        String now = map == null ? SHAPES : map;
        boolean again = false;
        if (ImGui.beginCombo("shown in", now)) {
            List<String> all = new ArrayList<>(List.of(SHAPES));
            all.addAll(maps());
            for (String id : all) {
                if (ImGui.selectable(id, id.equals(now)) && !id.equals(now)) {
                    again = showIn(id.equals(SHAPES) ? null : id);
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("what is in this light while you change it");
        return again;
    }

    boolean showIn(String id) {
        boolean other = !Objects.equals(id, map);
        map = id;
        unsavedMap = null;
        return other;
    }

    /** A part's header with a box for whether the file has it; true when its values are to be drawn. */
    private boolean header(String part, String title, String standard) {
        JsonValue now = document.part(part);
        ImGui.pushID(part);
        if (ImGui.checkbox("##has", now != null)) {
            JsonValue next = now != null ? null : parse(standard);
            changes.change("has " + part, (now != null ? "Remove " : "Add ") + title.toLowerCase(Locale.ROOT),
                    root -> EnvironmentDocument.withPart(root, part, next));
        }
        ImGui.setItemTooltip(now != null ? "Takes it out of the file: the game's own settings count then"
                : "Adds it to the file");
        ImGui.sameLine();
        boolean open = ImGui.collapsingHeader(title + "###header", ImGuiTreeNodeFlags.None);
        ImGui.popID();
        if (open && now == null) {
            ImGui.textDisabled("not in this file");
        }
        return open && now != null;
    }

    /** How bright the picture is taken, and the tone map (F3-153), which is a value of the file and no part. */
    private void exposure() {
        if (header("exposure", "Exposure", "{ \"stops\": 0 }")) {
            ImGui.pushID("exposure");
            fields("exposure", EXPOSURE);
            JsonValue now = EnvironmentDocument.value(document.content(), "exposure", "automatic");
            boolean on = now != null && now.isBoolean() && now.asBoolean();
            if (ImGui.checkbox("by itself", on)) {
                changes.change("exposure.automatic", "Change exposure by itself", root -> EnvironmentDocument.with(root,
                        "exposure", "automatic", on ? null : new JsonValue(true)));
            }
            ImGui.setItemTooltip("Follows how bright the picture is, as an eye does; the stops are added");
            if (on) {
                fields("exposure", AUTOMATIC);
            }
            JsonValue written = EnvironmentDocument.value(document.content(), "exposure", "table");
            String id = texts.pick("exposure.table", "colour table", written == null ? "" : written.asString(),
                    "texture", null, () -> { });
            if (id != null) {
                changes.change("exposure.table", "Change exposure table", root -> EnvironmentDocument.with(root,
                        "exposure", "table", id.isBlank() ? null : new JsonValue(id.trim())));
            }
            ImGui.popID();
        }
        JsonValue written = document.part("toneMap");
        String now = written != null && written.isString() ? written.asString() : "";
        if (ImGui.beginCombo("tone map", toneMap(now))) {
            for (String each : TONE_MAPS) {
                if (ImGui.selectable(toneMap(each), each.equals(now)) && !each.equals(now)) {
                    setToneMap(each);
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("How light that is brighter than white ends up on the screen");
        if (!now.isEmpty() && !renderer.has(RenderFeature.TONE_MAPPING)) {
            notAsked("TONE_MAPPING", "for the tone map");
        }
        if (EnvironmentDocument.value(document.content(), "exposure", "table") != null
                && !renderer.has(RenderFeature.COLOR_TABLE)) {
            notAsked("COLOR_TABLE", "for the table");
        }
        if (EnvironmentDocument.value(document.content(), "exposure", "automatic") != null
                && !renderer.has(RenderFeature.BRIGHT_TARGET)) {
            notAsked("BRIGHT_TARGET", "for following the light");
        }
    }

    /** A part that this LOW_POLY game does not draw (F3-167). */
    private static void notAsked(String part, String more) {
        ImGui.textColored(1f, 0.8f, 0.3f, 1f, "off: " + part);
        ImGui.setItemTooltip("This game is LOW_POLY and does not draw it now. Turn it on in the menu Phone, or with\n"
                + "config.features.add(RenderFeature." + part + ") in the game's code, " + more);
    }

    private static String toneMap(String name) {
        return name.isEmpty() ? "the game's" : name;
    }

    void setToneMap(String name) {
        changes.change("toneMap", "Change tone map", root -> EnvironmentDocument.withPart(root, "toneMap",
                name.isEmpty() ? null : new JsonValue(name)));
    }

    private static JsonValue parse(String json) {
        return new JsonReader().parse(json);
    }

    private void part(String part, String title, Field[] fields, String standard) {
        if (header(part, title, standard)) {
            fields(part, fields);
        }
    }

    private void fields(String part, Field[] fields) {
        ImGui.pushID(part);
        for (Field field : fields) {
            field(part, field);
        }
        ImGui.popID();
    }

    private void field(String part, Field f) {
        JsonValue written = EnvironmentDocument.value(document.content(), part, f.key);
        if (written == null) {
            ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled));
        }
        JsonValue next = null;
        switch (f.kind) {
            case "colour" -> {
                screen(written, f3);
                if (ImGui.colorEdit3(f.label, f3)) {
                    next = hex(f3);
                }
            }
            case "whole" -> {
                whole[0] = written != null && written.isNumber() ? written.asInt() : (int) f.standard;
                if (ImGui.sliderInt(f.label, whole, (int) f.min, (int) f.max)) {
                    next = new JsonValue((long) whole[0]);
                }
            }
            default -> {
                f1[0] = (float) number(document.content(), part, f);
                if (ImGui.dragFloat(f.label, f1, (float) f.speed, (float) f.min, (float) f.max)) {
                    next = new JsonValue(shortened(MathUtils.clamp(f1[0], (float) f.min, (float) f.max)));
                }
            }
        }
        if (written == null) {
            ImGui.popStyleColor();
        }
        ImGui.setItemTooltip(f.help);
        if (ImGui.beginPopupContextItem("reset")) {
            ImGui.beginDisabled(written == null);
            if (ImGui.menuItem("Leave it out of the file")) {
                set(part, f, null);
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
        if (next != null) {
            set(part, f, next);
        }
    }

    private void set(String part, Field f, JsonValue value) {
        changes.change(part + "." + f.key, "Change " + part + " " + f.label,
                root -> EnvironmentDocument.with(root, part, f.key, value));
    }

    private static double number(JsonValue root, String part, Field f) {
        JsonValue written = EnvironmentDocument.value(root, part, f.key);
        return written != null && written.isNumber() ? written.asDouble() : f.standard;
    }

    /** To 0.001: no digits that only a drag made. */
    static double shortened(float n) {
        return Math.round(n * 1000.0) / 1000.0;
    }

    private static void screen(JsonValue written, float[] out) {
        out[0] = out[1] = out[2] = 1f;
        if (written != null && written.isString() && written.asString().startsWith("#")) {
            try {
                Color c = Color.valueOf(written.asString());
                out[0] = c.r;
                out[1] = c.g;
                out[2] = c.b;
            } catch (RuntimeException e) {
                // the line above the panel says so
            }
        }
    }

    private static JsonValue hex(float[] c) {
        return new JsonValue(String.format(Locale.ROOT, "#%02x%02x%02x", Math.round(c[0] * 255f),
                Math.round(c[1] * 255f), Math.round(c[2] * 255f)));
    }

    // ---- Parts with something of their own ----

    private void sky() {
        if (!header("sky", "Sky", "{ \"top\": \"#3d7cc9\", \"horizon\": \"#cfe4f2\", \"ground\": \"#aab4b0\" }")) {
            return;
        }
        JsonValue picture = EnvironmentDocument.value(document.content(), "sky", "picture");
        ImGui.pushID("skyPicture");
        String shown = picture == null || !picture.isString() ? "" : picture.asString();
        String chosen = texts.pick("sky.picture", "picture", shown, "texture", null, () -> { });
        ImGui.popID();
        if (chosen != null && !chosen.trim().equals(shown)) {
            JsonValue next = parse(chosen.isBlank()
                    ? "{ \"top\": \"#3d7cc9\", \"horizon\": \"#cfe4f2\", \"ground\": \"#aab4b0\" }"
                    : "{ \"picture\": " + PrefabFiles.quoted(chosen.trim()) + " }");
            for (Field f : DISC) {
                JsonValue kept = EnvironmentDocument.value(document.content(), "sky", f.key);
                next = kept == null ? next : PrefabPanel.with(next, f.key, PrefabDocument.copy(kept));
            }
            JsonValue sky = next;
            changes.change("sky.picture", "Change the sky's picture",
                    root -> EnvironmentDocument.withPart(root, "sky", sky));
        }
        if (shown.isEmpty()) {
            fields("sky", COLOURS);
        } else {
            field("sky", between("turn", "turn", 0, -360, 360, 0.5, "of the picture, in degrees"));
        }
        fields("sky", DISC);
    }

    private void sun() {
        if (!header("sun", "Sun", "{ \"yaw\": 40, \"pitch\": 50, \"color\": \"#fff1d8\", \"intensity\": 3 }")) {
            return;
        }
        if (ImGui.checkbox("turn it by dragging in the view", turning)) {
            turning(!turning);
        }
        fields("sun", LIGHT);
    }

    private void fog() {
        if (!header("fog", "Fog", "{ \"color\": \"#c8d4dc\", \"start\": 20, \"end\": 120 }")) {
            return;
        }
        JsonValue written = EnvironmentDocument.value(document.content(), "fog", "color");
        boolean hasSky = document.part("sky") != null;
        boolean ofSky = written == null || written.isString() && written.asString().equals("sky");
        ImGui.beginDisabled(!hasSky && !ofSky);
        if (ImGui.checkbox("the sky's colour", ofSky)) {
            f3[0] = 0.8f;
            f3[1] = 0.85f;
            f3[2] = 0.9f;
            JsonValue next = ofSky ? hex(f3) : new JsonValue("sky");
            changes.change("fog.sky", "Change the fog's colour",
                    root -> EnvironmentDocument.with(root, "fog", "color", next));
        }
        ImGui.endDisabled();
        if (!ofSky) {
            field("fog", colour("color", "colour", "what is far away goes into it"));
        }
        fields("fog", FOG);
        boolean low = EnvironmentDocument.value(document.content(), "fog", "low") != null;
        if (ImGui.checkbox("fog on the ground", low)) {
            JsonValue next = low ? null : parse("{ \"top\": 1, \"bottom\": -1, \"amount\": 0.5 }");
            changes.change("fog.low", low ? "Remove the fog on the ground" : "Add fog on the ground",
                    root -> EnvironmentDocument.with(root, "fog", "low", next));
        }
        if (low) {
            ImGui.indent();
            fields("fog.low", LOW);
            ImGui.unindent();
        }
    }

    private void air() {
        if (!ImGui.collapsingHeader("In the air###air")) {
            return;
        }
        List<JsonValue> all = EnvironmentDocument.list(document.content(), "air");
        for (int i = 0; i < all.size(); i++) {
            int at = i;
            ImGui.pushID("air" + i);
            String shown = all.get(i).getString("effect", "");
            String chosen = texts.pick("air" + i, "effect", shown, "effect", null, () -> { });
            if (chosen != null && !chosen.isBlank() && !chosen.trim().equals(shown)) {
                changes.change("air" + i, "Change what is in the air", root -> EnvironmentDocument.withEntry(root,
                        "air", at, "effect", new JsonValue(chosen.trim())));
            }
            f1[0] = all.get(i).getFloat("amount", 0f);
            if (ImGui.dragFloat("pieces", f1, 1f, 0f, 1e5f)) {
                JsonValue pieces = new JsonValue(shortened(f1[0]));
                changes.change("air.amount" + i, "Change how much is in the air",
                        root -> EnvironmentDocument.withEntry(root, "air", at, "amount", pieces));
            }
            if (ImGui.smallButton("Remove")) {
                changes.change("air.remove", "Remove " + shown + " from the air", root -> without(root, "air", at));
            }
            ImGui.popID();
        }
        List<String> found = texts.ids("effect");
        ImGui.beginDisabled(found.isEmpty() || all.size() >= 8);
        if (ImGui.smallButton("Add to the air")) {
            ImGui.openPopup("addAir");
        }
        ImGui.endDisabled();
        if (ImGui.beginPopup("addAir")) {
            String chosen = texts.choose(found);
            if (chosen != null) {
                changes.change("air.add", "Add " + chosen + " to the air",
                        root -> EnvironmentDocument.withList(root, "air", list -> {
                            list.add(parse("{ \"effect\": " + PrefabFiles.quoted(chosen) + ", \"amount\": 100 }"));
                            return list;
                        }));
            }
            ImGui.endPopup();
        }
    }

    private static JsonValue without(JsonValue root, String part, int at) {
        JsonValue out = EnvironmentDocument.withList(root, part, all -> {
            all.remove(at);
            return all;
        });
        return EnvironmentDocument.list(out, part).isEmpty() ? EnvironmentDocument.withPart(out, part, null) : out;
    }

    // ---- Post effects ----

    static String title(String shader) {
        return NAMES.getOrDefault(shader, shader.startsWith("shader.") ? shader.substring(7) : shader);
    }

    /** Whether phones run an entry: they start at MEDIUM, and a tier is the same everywhere. */
    static boolean onPhone(JsonValue entry, QualityTier tier) {
        String from = entry.getString("from", "");
        return entry.getBoolean("enabled", true) && !from.equals(GraphicsLevel.HIGH.name())
                && (!from.equals(QualityTier.SEMIREALISTIC.name()) || tier == QualityTier.SEMIREALISTIC);
    }

    private void post() {
        List<JsonValue> all = EnvironmentDocument.list(document.content(), EnvironmentDocument.POST);
        if (!ImGui.collapsingHeader("Post effects (" + all.size() + ")###post", ImGuiTreeNodeFlags.DefaultOpen)) {
            return;
        }
        for (int i = 0; i < all.size(); i++) {
            ImGui.pushID("post" + i);
            entry(all, i);
            ImGui.popID();
        }
        if (ImGui.button("Add effect")) {
            ImGui.openPopup("addEffect");
        }
        if (ImGui.beginPopup("addEffect")) {
            ImGui.textDisabled("They run from the first to the last");
            for (String shader : renderer.postEffects().shaders()) {
                if (ImGui.menuItem(title(shader), NAMES.containsKey(shader) ? shader : "of this game")) {
                    addEffect(shader);
                }
            }
            ImGui.endPopup();
        }
        if (!all.isEmpty()) {
            float sum = 0f;
            for (int i = 0; i < all.size(); i++) {
                sum += Math.max(0f, renderer.environment().milliseconds(i));
            }
            long phone = all.stream().filter(e -> onPhone(e, renderer.qualityTier())).count();
            ImGui.textDisabled(String.format(Locale.ROOT, "%.2f ms here, a phone runs %d of %d", sum, phone,
                    all.size()));
        }
    }

    /** Adds an effect at the end of the list. */
    void addEffect(String shader) {
        changes.change("post.add", "Add " + title(shader),
                root -> EnvironmentDocument.withList(root, EnvironmentDocument.POST, list -> {
                    list.add(parse("{ \"shader\": " + PrefabFiles.quoted(shader) + " }"));
                    return list;
                }));
    }

    void moveEffect(int at, int by) {
        changes.change("post.move", "Move " + title(EnvironmentDocument.list(document.content(),
                EnvironmentDocument.POST).get(at).getString("shader", "")),
                root -> EnvironmentDocument.moved(root, EnvironmentDocument.POST, at, by));
    }

    private void setEffect(int at, String title, String key, JsonValue value) {
        changes.change("post" + at + "." + key, "Change " + key + " of " + title,
                root -> EnvironmentDocument.withEntry(root, EnvironmentDocument.POST, at, key, value));
    }

    private void entry(List<JsonValue> all, int i) {
        JsonValue entry = all.get(i);
        String shader = entry.getString("shader", "");
        String title = title(shader);
        boolean on = entry.getBoolean("enabled", true);
        if (ImGui.checkbox("##on", on)) {
            setEffect(i, title, "enabled", on ? new JsonValue(false) : null);
        }
        ImGui.setItemTooltip("Runs, or keeps its values and costs nothing");
        ImGui.sameLine();
        float right = ImGui.getContentRegionAvailX();
        float left = ImGui.getCursorPosX();
        boolean open = ImGui.treeNodeEx(title + "###effect", ImGuiTreeNodeFlags.AllowOverlap);
        float took = renderer.environment().milliseconds(i);
        String ms = took < 0f ? "" : String.format(Locale.ROOT, "%.2f ms", took);
        ImGui.sameLine();
        if (on && !onPhone(entry, renderer.qualityTier())) {
            ImGui.textColored(1f, 0.8f, 0.3f, 1f, "PC only");
            ImGui.setItemTooltip("Phones leave it out, see \"runs\". It takes " + ms + " on this PC");
        } else {
            ImGui.textDisabled(on ? ms : "off");
        }
        float line = ImGui.getFrameHeight();
        ImGui.sameLine(left + right - line * 3.2f);
        ImGui.beginDisabled(i == 0);
        if (ImGui.arrowButton("##up", 2)) {
            moveEffect(i, -1);
        }
        ImGui.endDisabled();
        ImGui.sameLine(0f, 2f);
        ImGui.beginDisabled(i == all.size() - 1);
        if (ImGui.arrowButton("##down", 3)) {
            moveEffect(i, 1);
        }
        ImGui.endDisabled();
        ImGui.sameLine(0f, 2f);
        if (ImGui.button("x")) {
            changes.change("post.remove", "Remove " + title, root -> without(root, EnvironmentDocument.POST, i));
        }
        ImGui.setItemTooltip("Removes it");
        if (open) {
            values(entry, i, shader, title);
            ImGui.treePop();
        }
    }

    private void values(JsonValue entry, int at, String shader, String title) {
        PostEffect known = known(shader);
        for (int p = 0; known != null && p < known.paramCount(); p++) {
            String name = known.paramName(p);
            String type = known.paramType(p);
            JsonValue written = MapDocument.value(entry, name);
            ImGui.pushID(name);
            if (written == null) {
                ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled));
            }
            JsonValue next = null;
            if (type.equals("texture")) {
                String shown = written != null && written.isString() ? written.asString() : known.getTexture(name);
                String id = texts.pick("post" + at + name, name, shown == null ? "" : shown, "texture", null,
                        () -> { });
                next = id == null || id.isBlank() ? null : new JsonValue(id.trim());
            } else {
                known.getColor(name, colour);
                if (type.equals("float") || type.equals("int")) {
                    colour.r = known.getFloat(name);   // colours end at 1
                }
                next = params.draw(name, type, colour, written);
            }
            if (written == null) {
                ImGui.popStyleColor();
            }
            if (ImGui.beginPopupContextItem("reset")) {
                ImGui.beginDisabled(written == null);
                if (ImGui.menuItem("Back to the shader's value")) {
                    setEffect(at, title, name, null);
                }
                ImGui.endDisabled();
                ImGui.endPopup();
            }
            if (next != null) {
                setEffect(at, title, name, next);
            }
            ImGui.popID();
        }
        String from = entry.getString("from", "");
        if (ImGui.beginCombo("runs", runs(from))) {
            for (String each : FROM) {
                if (ImGui.selectable(runs(each), each.equals(from)) && !each.equals(from)) {
                    setEffect(at, title, "from", each.isEmpty() ? null : new JsonValue(each));
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("Phones start at the graphics level Medium, computers at High; players can change it");
    }

    private static String runs(String from) {
        return switch (from) {
            case "", "LOW", "LOW_POLY" -> "everywhere";
            case "MEDIUM" -> "from Medium up (phones too)";
            case "HIGH" -> "at High only (no phones)";
            default -> "in semirealistic games";
        };
    }

    /** Null for a shader that is no post effect; the line above the panel says so. */
    private PostEffect known(String shader) {
        if (effectsOf != assets.generation()) {
            effectsOf = assets.generation();
            effects.clear();
        }
        if (!effects.containsKey(shader)) {
            try {
                effects.put(shader, renderer.postEffects().create(shader));
            } catch (IllegalArgumentException | IllegalStateException e) {
                effects.put(shader, null);
            }
        }
        return effects.get(shader);
    }

    // ---- Day and night ----

    private void day() {
        List<String> others = texts.ids("environment").stream().filter(id -> !id.equals(document.id())).toList();
        if (others.size() < 2 && document.part(EnvironmentDocument.DAY) == null) {
            return;   // a day is made of two others
        }
        String first = PrefabFiles.quoted(others.isEmpty() ? "" : others.get(0));
        String second = PrefabFiles.quoted(others.isEmpty() ? "" : others.get(others.size() - 1));
        if (!header(EnvironmentDocument.DAY, "Day and night", "{ \"length\": 600, \"start\": 12, \"times\": [ "
                + "{ \"at\": 0, \"environment\": " + second + " }, "
                + "{ \"at\": 12, \"environment\": " + first + " } ] }")) {
            return;
        }
        f1[0] = renderer.environment().hour();
        if (f1[0] >= 0f && ImGui.sliderFloat("hour now", f1, 0f, 24f)) {
            renderer.environment().setHour(MathUtils.clamp(f1[0], 0f, 24f));
        }
        ImGui.setItemTooltip("what you see now; it is not saved");
        field(EnvironmentDocument.DAY, between("length", "length", 600, 1, 1e6, 1, "seconds from noon to noon"));
        field(EnvironmentDocument.DAY, between("start", "starts at", 12, 0, 24, 0.1, "the hour the game begins at"));
        List<JsonValue> times = times(document.content());
        for (int i = 0; i < times.size(); i++) {
            int at = i;
            ImGui.pushID("time" + i);
            f1[0] = times.get(i).getFloat("at", 0f);
            float after = i == 0 ? 0f : times.get(i - 1).getFloat("at", 0f) + 0.1f;
            float before = i == times.size() - 1 ? 24f : times.get(i + 1).getFloat("at", 24f) - 0.1f;
            if (ImGui.dragFloat("at", f1, 0.1f, after, before)) {
                JsonValue hour = new JsonValue(shortened(MathUtils.clamp(f1[0], after, before)));
                changes.change("day.at" + i, "Change an hour of the day", root -> withTimes(root, list ->
                        list.set(at, PrefabPanel.with(list.get(at), "at", hour))));
            }
            String shown = times.get(i).getString("environment", "");
            String chosen = texts.pick("day" + i, "environment", shown, "environment", null, () -> { });
            if (chosen != null && !chosen.isBlank() && !chosen.trim().equals(shown)) {
                changes.change("day.of" + i, "Change an environment of the day", root -> withTimes(root, list ->
                        list.set(at, PrefabPanel.with(list.get(at), "environment", new JsonValue(chosen.trim())))));
            }
            if (times.size() > 2 && ImGui.smallButton("Remove")) {
                changes.change("day.remove", "Remove an hour of the day", root -> withTimes(root,
                        list -> list.remove(at)));
            }
            ImGui.popID();
        }
        if (ImGui.smallButton("Add an hour")) {
            JsonValue last = times.isEmpty() ? null : times.get(times.size() - 1);
            double at = last == null ? 12 : (last.getFloat("at", 0f) + 24f) / 2f;
            JsonValue more = parse("{ \"at\": " + at + ", \"environment\": "
                    + (last == null ? first : PrefabFiles.quoted(last.getString("environment", ""))) + " }");
            changes.change("day.add", "Add an hour to the day", root -> withTimes(root, list -> list.add(more)));
        }
    }

    private static List<JsonValue> times(JsonValue root) {
        JsonValue day = MapDocument.value(root, EnvironmentDocument.DAY);
        return day == null ? new ArrayList<>() : EnvironmentDocument.list(day, "times");
    }

    private static JsonValue withTimes(JsonValue root, Consumer<List<JsonValue>> change) {
        List<JsonValue> all = times(root);
        change.accept(all);
        JsonValue list = new JsonValue(JsonValue.ValueType.array);
        all.forEach(t -> list.addChild(PrefabDocument.copy(t)));
        return EnvironmentDocument.with(root, EnvironmentDocument.DAY, "times", list);
    }
}
