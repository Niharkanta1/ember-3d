package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Material;
import dev.ember3d.render.Materials;
import dev.ember3d.render.Model;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.type.ImInt;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * The open material (F3-107): a ball, a cube or a model with it, and a panel with every value its shader knows. What is
 * changed shows at once, on everything that has the material, in the game too.
 */
final class MaterialEditor {

    /** Many calls with one key are one step. */
    interface Changes {
        void change(String key, String label, UnaryOperator<JsonValue> change);
    }

    static final String BALL = "editor.ball";
    static final String CUBE = "editor.cube";
    private static final float LABEL_WIDTH = 130f;

    private final MaterialDocument document;
    private final Assets assets;
    private final Materials materials;
    private final PrefabPanel texts;
    private final Changes changes;
    private String on = BALL;
    private Material shader;       // with the shader's own values; destroyed with the panel
    private int shaderOf;
    private int shownRevision = -1;
    private int shownGeneration;
    private String problem;
    private final float[] v = new float[4];
    private final Color colour = new Color();
    private final ImInt whole = new ImInt();

    MaterialEditor(MaterialDocument document, Assets assets, Materials materials, PrefabPanel texts, Changes changes) {
        this.document = document;
        this.assets = assets;
        this.materials = materials;
        this.texts = texts;
        this.changes = changes;
    }

    MaterialDocument document() {
        return document;
    }

    String problem() {
        return problem;
    }

    /** Makes the thing that shows the material. */
    int show(World world) {
        if (!assets.contains(BALL)) {
            assets.createModel(BALL, ball(48, 24));
            assets.createModel(CUBE, cube());
        }
        int entity = world.create();
        world.setName(entity, document.id());
        world.add(entity, new Transform());
        Model model = new Model(on);
        model.material = document.id();
        world.add(entity, model);
        return entity;
    }

    /** Hands changes to the game's materials; true when the thing must be made again. */
    void follow() {
        int generation = assets.generation();
        if (shownRevision == document.revision() && shownGeneration == generation) {
            return;
        }
        shownRevision = document.revision();
        shownGeneration = generation;
        try {
            materials.preview(document.id(), document.content());
            problem = null;
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();   // the last good one stays
        }
    }

    void leave(boolean keepShowing) {
        if (!keepShowing) {
            materials.preview(document.id(), null);
        }
        forgetShader();
    }

    private void forgetShader() {
        if (shader != null) {
            materials.destroy(shader);
            shader = null;
        }
    }

    // ---- The panel ----

    /** Draws it; the asset that is to show the material from now on, or null for the same. */
    String draw() {
        String next = null;
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 320f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Material###editorComponents")) {
            if (problem != null) {
                ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
                ImGui.textWrapped(problem);
                ImGui.popStyleColor();
            }
            texts.beginTexts();
            ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
            next = shownOn();
            ImGui.separator();
            shaderChoice();
            known();
            if (shader != null) {
                for (int i = 0; i < shader.paramCount(); i++) {
                    param(shader.paramName(i), shader.paramType(i));
                }
            }
            ImGui.separator();
            word("blend", MaterialDocument.BLENDS, "how it mixes with what is behind it");
            word("cull", MaterialDocument.CULLS, "the sides that are not drawn; none shows both");
            flag("depthTest", "nearer things hide it");
            flag("depthWrite", "it hides what is behind it");
            whole.set(value("queue").asInt());
            if (ImGui.inputInt("queue", whole)) {
                set("queue", new JsonValue((long) whole.get()));
            }
            ImGui.setItemTooltip("higher is drawn later");
            ImGui.popItemWidth();
            texts.endTexts();
        }
        ImGui.end();
        return next;
    }

    private String shownOn() {
        String next = null;
        if (ImGui.radioButton("ball", on.equals(BALL))) {
            next = BALL;
        }
        ImGui.sameLine();
        if (ImGui.radioButton("cube", on.equals(CUBE))) {
            next = CUBE;
        }
        ImGui.pushID("on");
        String model = texts.pick("material on", "model", on.startsWith("editor.") ? "" : on, "model", null, () -> { });
        ImGui.popID();
        if (model != null && !model.isBlank() && assets.contains(model) && assets.isLoaded(model)) {
            next = model;
        }
        on = next == null ? on : next;
        return next;
    }

    private void shaderChoice() {
        String now = document.shader();
        if (ImGui.beginCombo("shader", now)) {
            for (String id : materials.shaders()) {
                if (ImGui.selectable(id, id.equals(now)) && !id.equals(now)) {
                    changes.change("shader", "Change the shader", root -> {
                        Set<String> names = names(id);
                        return MaterialDocument.withShader(root, id, names::contains);
                    });
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip("values that the new shader does not know are left out");
    }

    private Set<String> names(String shaderId) {
        Material made = materials.create(shaderId);
        Set<String> out = new java.util.HashSet<>();
        for (int i = 0; i < made.paramCount(); i++) {
            out.add(made.paramName(i));
        }
        materials.destroy(made);
        return out;
    }

    /** Asks for the parameters of the shader that the file names now. */
    private void known() {
        if (shader != null && shader.shader().equals(document.shader()) && shaderOf == assets.generation()) {
            return;
        }
        forgetShader();
        shaderOf = assets.generation();
        try {
            shader = materials.create(document.shader());
        } catch (IllegalArgumentException e) {
            problem = e.getMessage();
        }
    }

    private void param(String name, String type) {
        JsonValue written = document.param(name);
        ImGui.pushID(name);
        if (written == null) {
            ImGui.pushStyleColor(ImGuiCol.Text, ImGui.getColorU32(ImGuiCol.TextDisabled));
        }
        JsonValue now = null;
        if (type.equals("texture")) {
            String shown = written != null && written.isString() ? written.asString() : shader.getTexture(name);
            String id = texts.pick("param " + name, name, shown == null ? "" : shown, "texture", null,
                    () -> reset(name));
            now = id == null || id.isBlank() ? null : new JsonValue(id.trim());
        } else {
            numbers(name, written);
            now = number(name, type);
            reset(name);
        }
        if (written == null) {
            ImGui.popStyleColor();
        }
        if (now != null) {
            JsonValue value = now;
            changes.change("param " + name, "Change " + name, root -> MaterialDocument.withParam(root, name, value));
        }
        ImGui.popID();
    }

    private void numbers(String name, JsonValue written) {
        shader.getColor(name, colour);
        v[0] = colour.r;
        v[1] = colour.g;
        v[2] = colour.b;
        v[3] = colour.a;
        if (written == null) {
            return;
        }
        if (written.isString()) {
            try {
                Color c = Color.valueOf(written.asString());
                v[0] = c.r;
                v[1] = c.g;
                v[2] = c.b;
                v[3] = c.a;
            } catch (RuntimeException e) {
                // the problem above says so
            }
        } else if (written.isArray()) {
            for (int i = 0; i < Math.min(4, written.size); i++) {
                v[i] = written.get(i).isNumber() ? written.getFloat(i) : 0f;
            }
        } else {
            v[0] = written.isBoolean() ? written.asBoolean() ? 1f : 0f : written.isNumber() ? written.asFloat() : 0f;
        }
    }

    private JsonValue number(String name, String type) {
        switch (type) {
            case "float" -> {
                float[] one = {v[0]};
                return ImGui.dragFloat(name, one, 0.01f) ? new JsonValue((double) one[0]) : null;
            }
            case "int" -> {
                whole.set(Math.round(v[0]));
                return ImGui.inputInt(name, whole) ? new JsonValue((long) whole.get()) : null;
            }
            case "bool" -> {
                return ImGui.checkbox(name, v[0] != 0f) ? new JsonValue(v[0] == 0f) : null;
            }
            case "color" -> {
                return ImGui.colorEdit4(name, v) ? new JsonValue("#" + new Color(v[0], v[1], v[2], v[3])) : null;
            }
            case "vec2" -> {
                float[] two = {v[0], v[1]};
                return ImGui.dragFloat2(name, two, 0.01f) ? PrefabPanel.array(two) : null;
            }
            case "vec3" -> {
                float[] three = {v[0], v[1], v[2]};
                return ImGui.dragFloat3(name, three, 0.01f) ? PrefabPanel.array(three) : null;
            }
            default -> {
                return ImGui.dragFloat4(name, v, 0.01f) ? PrefabPanel.array(v) : null;
            }
        }
    }

    private void reset(String name) {
        if (ImGui.beginPopupContextItem("reset")) {
            ImGui.beginDisabled(document.param(name) == null);
            if (ImGui.menuItem("Back to the shader's value")) {
                changes.change("reset " + name, "Reset " + name, root -> MaterialDocument.withParam(root, name, null));
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
    }

    private JsonValue value(String key) {
        JsonValue written = MapDocument.value(document.content(), key);
        return written == null ? MaterialDocument.standard(key) : written;
    }

    private void set(String key, JsonValue value) {
        changes.change(key, "Change " + key, root -> MaterialDocument.with(root, key, value));
    }

    private void word(String key, List<String> words, String help) {
        String now = value(key).asString();
        if (ImGui.beginCombo(key, now)) {
            for (String each : words) {
                if (ImGui.selectable(each, each.equals(now)) && !each.equals(now)) {
                    set(key, new JsonValue(each));
                }
            }
            ImGui.endCombo();
        }
        ImGui.setItemTooltip(help);
    }

    private void flag(String key, String help) {
        boolean now = value(key).asBoolean();
        if (ImGui.checkbox(key, now)) {
            set(key, new JsonValue(!now));
        }
        ImGui.setItemTooltip(help);
    }

    // ---- What shows it ----

    /** A ball of 1 m, standing on the ground, white, with texture coordinates. */
    static MeshData ball(int around, int up) {
        MeshData out = new MeshData((around + 1) * (up + 1), around * up * 6, true);
        int n = 0;
        for (int y = 0; y <= up; y++) {
            double b = Math.PI * y / up;
            for (int x = 0; x <= around; x++, n++) {
                double a = 2.0 * Math.PI * x / around;
                vertex(out, n, (float) (Math.sin(b) * Math.sin(a)), (float) -Math.cos(b),
                        (float) (Math.sin(b) * Math.cos(a)), 0.5f, (float) x / around, 1f - (float) y / up);
            }
        }
        int i = 0;
        for (int y = 0; y < up; y++) {
            for (int x = 0; x < around; x++) {
                int a = y * (around + 1) + x;
                i = quad(out.indices, i, a, a + 1, a + around + 2, a + around + 1);
            }
        }
        return out;
    }

    static MeshData cube() {
        MeshData out = new MeshData(24, 36, true);
        int i = 0;
        for (int side = 0; side < 6; side++) {
            int axis = side / 2;
            float to = side % 2 == 0 ? 1f : -1f;
            for (int c = 0; c < 4; c++) {
                float s = (c == 1 || c == 2 ? 1f : -1f) * to;
                float t = c >= 2 ? 1f : -1f;
                int n = side * 4 + c;
                float x = axis == 0 ? to : axis == 1 ? t : s;
                float y = axis == 1 ? to : axis == 0 ? s : t;
                float z = axis == 2 ? to : axis == 0 ? t : s;
                vertex(out, n, x, y, z, 0.5f, s * to * 0.5f + 0.5f, 0.5f - t * 0.5f);
                out.normals[n * 3] = axis == 0 ? to : 0f;
                out.normals[n * 3 + 1] = axis == 1 ? to : 0f;
                out.normals[n * 3 + 2] = axis == 2 ? to : 0f;
            }
            i = quad(out.indices, i, side * 4, side * 4 + 1, side * 4 + 2, side * 4 + 3);
        }
        return out;
    }

    private static void vertex(MeshData out, int n, float x, float y, float z, float size, float u, float t) {
        float[] at = {x, y, z};
        for (int i = 0; i < 3; i++) {
            out.normals[n * 3 + i] = at[i];
            out.positions[n * 3 + i] = at[i] * size + (i == 1 ? size : 0f);
        }
        java.util.Arrays.fill(out.colours, n * 4, n * 4 + 4, 1f);
        out.uvs[n * 2] = u;
        out.uvs[n * 2 + 1] = t;
    }

    private static int quad(short[] out, int i, int a, int b, int c, int d) {
        for (int each : new int[] {a, b, c, a, c, d}) {
            out[i++] = (short) each;
        }
        return i;
    }
}
