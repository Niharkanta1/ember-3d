package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.MeshData;
import dev.ember3d.core.Log;
import dev.ember3d.devtools.internal.editor.GraphCompiler.Problem;
import dev.ember3d.devtools.internal.editor.GraphTypes.Kind;
import dev.ember3d.devtools.internal.editor.GraphTypes.Type;
import dev.ember3d.devtools.internal.editor.ShaderGraph.Node;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.PostEffect;
import dev.ember3d.render.Renderer;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import imgui.flag.ImGuiCond;
import imgui.type.ImString;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/**
 * The open shader graph (F3-119): its ground of nodes, a panel with the chosen node's values, and a preview. What is
 * changed is compiled a moment later and seen at once, in the game's own materials too; after a mistake the last good
 * shader stays.
 */
final class GraphEditor {

    private static final Log LOG = Log.get("editor");
    static final String BALL = "editor.graph-ball";
    static final String CUBE = "editor.graph-cube";
    static final String PLANE = "editor.plane";
    static final String CLOTH = "editor.cloth";
    private static final String MATERIAL = "editor.graph";
    /** Seconds without a change before it is compiled, and the longest wait while something is dragged. */
    private static final float REST = 0.08f;
    private static final float LONGEST = 0.3f;
    /** Looks into pictures from which on a phone gets slow. */
    static final int MOST_READS = 4;
    /** About what the light of {@code ember.pbr} costs, counted as the nodes' steps are. */
    static final int PBR_COST = 90;
    private static final float LABEL_WIDTH = 110f;

    private final ShaderGraphDocument document;
    private final GraphTypes types;
    private final Assets assets;
    private final Renderer renderer;
    private final PrefabPanel texts;
    private final GraphCanvas.Changes changes;
    final GraphCanvas canvas;
    private final NodePictures pictures;
    private String on = BALL;
    private PostEffect effect;
    private ShaderGraph shown;       // the one that was compiled last
    private ShaderGraph waiting;
    private String shownText = "";
    private int generation = -1;
    private float rest;
    private float waited;
    private float time;
    private List<Problem> problems = List.of();
    private boolean again;
    private float compileMillis;
    private final ImString text = new ImString(300);
    private final ImString code = new ImString(4000);
    private int codeOf;
    private String codeWas;

    GraphEditor(ShaderGraphDocument document, GraphTypes types, Assets assets, Renderer renderer, PrefabPanel texts,
            GraphCanvas.Changes changes) {
        this.document = document;
        this.types = types;
        this.assets = assets;
        this.renderer = renderer;
        this.texts = texts;
        this.changes = changes;
        canvas = new GraphCanvas(types, changes);
        pictures = new NodePictures(assets);
        if (!document.content().post() && document.generated().vertex() != null
                && document.generated().vertex().text().contains("EMBER_VERTEX_OFFSET")) {
            on = document.generated().file().contains("sceneDepth") ? PLANE : CLOTH;
        }
    }

    ShaderGraphDocument document() {
        return document;
    }

    List<Problem> problems() {
        return problems;
    }

    /** Whether something is still to be compiled. */
    boolean isWaiting() {
        return shown != document.content();
    }

    float compileMillis() {
        return compileMillis;
    }

    // ---- The preview ----

    /** Makes the things that show the shader. */
    IntArray show(World world) {
        if (!assets.contains(BALL)) {
            assets.createModel(BALL, grey(MaterialEditor.ball(48, 24)));
            assets.createModel(CUBE, grey(MaterialEditor.cube()));
            assets.createModel(PLANE, grey(plane(4f, 4f, 48, 48, true)));
            assets.createModel(CLOTH, grey(plane(2f, 1.2f, 40, 24, false)));
        }
        IntArray out = new IntArray();
        boolean post = document.content().post();
        if (post) {   // something to see it on: near and far things
            out.add(thing(world, PLANE, null, 0f, -0.01f, 0f, 2f));
            for (int i = 0; i < 7; i++) {
                float z = 2.4f - i * 1.1f;
                out.add(thing(world, i % 2 == 0 ? CUBE : BALL, null,
                        (i % 3 - 1) * 1.3f, 0f, z, 1f));
            }
            return out;
        }
        material();
        out.add(thing(world, on, MATERIAL, 0f, on.equals(CLOTH) ? 0.4f : 0f, 0f, 1f));
        if (document.generated().file().contains("sceneDepth")) {   // something behind it
            out.add(thing(world, CUBE, null, 0.9f, -0.75f, 0.4f, 1f));
            out.add(thing(world, BALL, null, -0.9f, -0.6f, -0.5f, 1f));
            out.add(thing(world, PLANE, null, 0f, -0.9f, 0f, 1f));
        }
        return out;
    }

    private int thing(World world, String model, String material, float x, float y, float z, float size) {
        int entity = world.create();
        world.setName(entity, material == null ? model : document.id());
        Transform t = world.add(entity, new Transform());
        t.teleport(x, y, z);
        t.scale.set(size, size, size);
        Model its = new Model(model);
        its.material = material;
        world.add(entity, its);
        return entity;
    }

    /** The settings of a material that shows the shader as it is meant: see-through or not, both sides or one. */
    JsonValue materialJson(String shader) {
        ShaderGraph graph = document.content();
        Node result = graph.output();
        boolean alpha = graph.into(result.id(), "alpha") != null || result.values().containsKey("alpha");
        boolean cut = graph.into(result.id(), "cutoff") != null || result.values().containsKey("cutoff");
        boolean thin = graph.nodes().stream().anyMatch(n -> n.type().equals("side") || n.type().equals("face.normal"));
        return new JsonReader().parse("{ \"version\": 1, \"shader\": \"" + shader + "\""
                + (alpha && !cut ? ", \"blend\": \"alpha\"" + (graph.light().equals("none") ? "" : ", \"depthWrite\": "
                + "false") : "") + (thin || alpha && cut ? ", \"cull\": \"none\"" : "") + " }");
    }

    private void material() {
        try {
            renderer.materials().preview(MATERIAL, materialJson(document.id()));
        } catch (IllegalArgumentException e) {   // no shader yet: it shows when there is a good one
            LOG.debug(e.getMessage());
        }
    }

    /** Compiles what has changed. Once per frame, before the world is drawn. */
    void follow(float seconds) {
        time += seconds;
        ShaderGraph now = document.content();
        boolean reloaded = generation != assets.generation();
        if (now != waiting) {
            waiting = now;
            rest = 0f;
        }
        if (shown != now || reloaded) {
            rest += seconds;
            waited += seconds;
            if (shown == null || reloaded || rest >= REST || waited >= LONGEST) {
                compile(now);
                generation = assets.generation();
                waited = 0f;
            }
        }
        pictures.draw(time);
    }

    private void compile(ShaderGraph now) {
        shown = now;
        long begin = System.nanoTime();
        GraphCompiler.Generated made = document.generated();
        List<Problem> found = new ArrayList<>(made.problems());
        String all = made.file() + made.fragment().text() + (made.vertex() == null ? "" : made.vertex().text());
        if (found.isEmpty()) {
            Map<String, String> glsl = new TreeMap<>();
            glsl.put(GraphCompiler.fragmentId(document.name()), made.fragment().text());
            if (made.vertex() != null) {
                glsl.put(GraphCompiler.vertexId(document.name()), made.vertex().text());
            }
            found.addAll(GraphCompiler.problems(renderer.materials().previewShader(document.id(),
                    new JsonReader().parse(made.file()), glsl), made, now, document.name(), types));
            if (found.isEmpty()) {
                pictures.show(new GraphCompiler(types).pictures(now));
                if (now.post()) {
                    if (effect == null) {
                        effect = renderer.postEffects().add(document.id());
                    }
                } else {
                    material();
                }
                again |= shownText.contains("sceneDepth") != all.contains("sceneDepth");
                shownText = all;
            }
        }
        problems = List.copyOf(found);
        canvas.wrong(problems);
        compileMillis = (System.nanoTime() - begin) / 1e6f;
    }

    /** Whether the things that show it must be made again. */
    boolean isAgain() {
        boolean out = again;
        again = false;
        return out;
    }

    /** @param keepShowing the game's materials go on with the unsaved shader */
    void leave(boolean keepShowing) {
        if (effect != null) {
            renderer.postEffects().remove(effect);
            effect = null;
        }
        renderer.materials().preview(MATERIAL, null);
        if (!keepShowing) {
            renderer.materials().previewShader(document.id(), null, Map.of());
        }
        pictures.dispose();
    }

    void on(String model) {
        on = model;
        again = true;
    }

    /** On white nothing that glows would be seen. */
    private static MeshData grey(MeshData mesh) {
        for (int i = 0; i < mesh.colours.length; i++) {
            mesh.colours[i] = i % 4 == 3 ? 1f : 0.45f;
        }
        return mesh;
    }

    private static MeshData plane(float wide, float high, int across, int up, boolean lies) {
        MeshData out = new MeshData((across + 1) * (up + 1), across * up * 6, true);
        int n = 0;
        for (int j = 0; j <= up; j++) {
            for (int i = 0; i <= across; i++, n++) {
                float u = (float) i / across;
                float v = (float) j / up;
                out.positions[n * 3] = (u - 0.5f) * wide;
                out.positions[n * 3 + 1] = lies ? 0f : v * high;
                out.positions[n * 3 + 2] = lies ? (0.5f - v) * high : 0f;
                out.normals[n * 3 + (lies ? 1 : 2)] = 1f;
                java.util.Arrays.fill(out.colours, n * 4, n * 4 + 4, 1f);
                out.uvs[n * 2] = u;
                out.uvs[n * 2 + 1] = 1f - v;
            }
        }
        int k = 0;
        for (int j = 0; j < up; j++) {
            for (int i = 0; i < across; i++) {
                int a = j * (across + 1) + i;
                for (int each : new int[] {a, a + 1, a + across + 2, a, a + across + 2, a + across + 1}) {
                    out.indices[k++] = (short) each;
                }
            }
        }
        return out;
    }

    // ---- The panels ----

    /** Draws both. @return the name of a material to make with it, or null */
    String draw(boolean panel) {
        canvas.draw(document.content(), pictures, this::cost);
        String material = null;
        if (!panel) {
            return null;
        }
        ImGui.setNextWindowPos(10f, 390f, ImGuiCond.FirstUseEver);
        ImGui.setNextWindowSize(360f, 420f, ImGuiCond.FirstUseEver);
        if (ImGui.begin("Shader###editorComponents")) {
            texts.beginTexts();
            ImGui.pushItemWidth(Math.max(80f, ImGui.getContentRegionAvailX() - LABEL_WIDTH));
            mistakes();
            Node node = document.content().node(canvas.node());
            Type type = node == null ? null : types.find(node.type());
            if (type == null) {
                whole();
                material = newMaterial();
            } else {
                node(node, type);
            }
            ImGui.popItemWidth();
            texts.endTexts();
        }
        ImGui.end();
        return material;
    }

    private void cost() {
        GraphCompiler.Generated made = document.generated();
        boolean much = made.reads() > MOST_READS || made.cost() > PBR_COST;
        String shownCost = made.reads() + " picture" + (made.reads() == 1 ? "" : "s") + ", " + made.cost() + " steps";
        if (much) {
            ImGui.textColored(1f, 0.7f, 0.3f, 1f, shownCost);
        } else {
            ImGui.textDisabled(shownCost);
        }
        ImGui.setItemTooltip((much ? "This is much for a phone.\n" : "") + "How often each point looks into a picture "
                + "(up to " + MOST_READS + " is fine on a phone), and about how\nmany simple steps the nodes take; the "
                + "light of ember.pbr counts as about " + PBR_COST + ". An estimate.");
    }

    private void mistakes() {
        for (Problem each : problems) {
            ImGui.pushStyleColor(ImGuiCol.Text, 1f, 0.4f, 0.4f, 1f);
            Node node = document.content().node(each.node());
            Type type = node == null ? null : types.find(node.type());
            ImGui.textWrapped((type == null ? "" : type.title() + ": ") + each.text());
            ImGui.popStyleColor();
            if (node != null && ImGui.isItemClicked()) {
                canvas.choose(node.id());
            }
        }
        if (!problems.isEmpty()) {
            ImGui.textDisabled("The last good shader is shown.");
            ImGui.separator();
        }
    }

    private void whole() {
        ShaderGraph graph = document.content();
        if (graph.post()) {
            ImGui.textDisabled("A post effect");
        } else {
            preview();
            if (ImGui.beginCombo("light", light(graph.light()))) {
                for (String each : ShaderGraph.LIGHTS) {
                    if (ImGui.selectable(light(each), each.equals(graph.light())) && !each.equals(graph.light())) {
                        changes.change("light", "Change the light", g -> g.lit(each));
                        changes.done();
                    }
                }
                ImGui.endCombo();
            }
            ImGui.setItemTooltip("how light falls on it");
        }
        ImGui.separatorText("Settings of its materials");
        if (graph.params(types).isEmpty()) {
            ImGui.textWrapped("None yet. \"Number setting\", \"Colour setting\" and \"Picture setting\" are nodes "
                    + "whose value each material has for itself.");
        }
        for (Map.Entry<String, Node> each : graph.params(types).entrySet()) {
            ImGui.pushID(each.getValue().id());
            values(each.getValue(), types.get(each.getValue().type()), each.getKey());
            ImGui.popID();
        }
    }

    private static String light(String light) {
        return light.equals("pbr") ? "as ember.pbr" : light.equals("toon") ? "cartoon, as ember.toon" : "none";
    }

    private void preview() {
        String next = null;
        for (String[] each : new String[][] {{"ball", BALL}, {"cube", CUBE},
                {"plane", PLANE}, {"cloth", CLOTH}}) {
            if (ImGui.radioButton(each[0], on.equals(each[1]))) {
                next = each[1];
            }
            ImGui.sameLine();
        }
        ImGui.newLine();
        ImGui.pushID("on");
        String model = texts.pick("graph on", "model", on.startsWith("editor.") ? "" : on, "model", null, () -> { });
        ImGui.popID();
        if (model != null && !model.isBlank() && assets.contains(model) && assets.isLoaded(model)) {
            next = model;
        }
        if (next != null && !next.equals(on)) {
            on(next);
        }
    }

    private String newMaterial() {
        if (document.content().post()) {
            ImGui.textWrapped("A saved post effect can be added in an environment, or by code with "
                    + "postEffects().add(\"" + document.id() + "\").");
            return null;
        }
        String made = null;
        ImGui.beginDisabled(document.unsaved());
        if (ImGui.button("New material with it")) {
            text.set(document.name());
            ImGui.openPopup("newMaterialOfGraph");
        }
        ImGui.endDisabled();
        if (document.unsaved()) {
            ImGui.sameLine();
            ImGui.textDisabled("save it first");
        }
        if (ImGui.beginPopup("newMaterialOfGraph")) {
            ImGui.setNextItemWidth(200f);
            ImGui.inputTextWithHint("##name", "name", text);
            String name = text.get().trim();
            String wrong = !name.matches("[a-z][a-z0-9-]*") ? "small letters, digits and -"
                    : assets.contains("material." + name) ? "material." + name + " exists" : null;
            ImGui.textDisabled(wrong != null ? wrong : "material." + name);
            ImGui.beginDisabled(wrong != null);
            if (ImGui.button("Create")) {
                made = name;
                ImGui.closeCurrentPopup();
            }
            ImGui.endDisabled();
            ImGui.endPopup();
        }
        return made;
    }

    // ---- The chosen node ----

    private void node(Node node, Type type) {
        ImGui.separatorText(type.title());
        ImGui.textWrapped(type.help());
        ImGui.pushID(node.id());
        if (type.isParam()) {
            word(node, "name", "name", "small letter first; what materials and code call it");
        }
        if (!type.choices().isEmpty()) {
            String now = node.word("choice").isEmpty() ? type.choices().keySet().iterator().next()
                    : node.word("choice");
            if (ImGui.beginCombo("kind", now)) {
                for (String each : type.choices().keySet()) {
                    if (ImGui.selectable(each, each.equals(now)) && !each.equals(now)) {
                        change(node.id(), "choice", "Choose " + each, n -> n.with("choice", each));
                        changes.done();
                    }
                }
                ImGui.endCombo();
            }
        }
        if (type.isCode()) {
            code(node);
        }
        values(node, type, null);
        ImGui.popID();
    }

    /** @param label in place of "value", for the list of settings */
    private void values(Node node, Type type, String label) {
        if ("texture".equals(type.param())) {
            String id = texts.pick("graph picture " + node.id(), label == null ? "picture" : label,
                    node.word("texture"), "texture", null, () -> { });
            if (id != null) {
                change(node.id(), "texture", "Choose a picture", n -> n.with("texture", id.isBlank() ? null
                        : id.trim()));
                changes.done();
            }
            return;
        }
        for (GraphTypes.In in : ShaderGraph.inputs(type, node)) {
            if (in.kind() == Kind.TEXTURE) {
                continue;
            }
            if (document.content().into(node.id(), in.name()) != null) {
                ImGui.textDisabled(in.name() + ": from a node");
                continue;
            }
            if (label == null || in.name().equals("value")) {
                value(node, in, label != null ? label : in.name());
            }
        }
    }

    private void value(Node node, GraphTypes.In in, String label) {
        List<Float> own = node.values().get(in.name());
        if (own == null && in.builtIn() != null) {
            boolean[] set = {false};
            if (ImGui.checkbox(label + (in.isModels() ? ": the model's own" : ": the usual"), !set[0])) {
                put(node, in, java.util.Collections.nCopies(Math.max(1, in.kind().size), in.isModels()
                        && in.kind() != Kind.THREE ? 0.5f : 1f));
                changes.done();
            }
            ImGui.setItemTooltip("Take the tick away to give it a value here, or lead a line to it");
            return;
        }
        List<Float> now = own != null ? own : in.standard();
        int size = in.kind() == Kind.ANY ? Math.max(1, now.size()) : in.kind().size;
        float[] v = new float[Math.max(4, size)];
        for (int i = 0; i < size; i++) {
            v[i] = now.isEmpty() ? 0f : now.get(Math.min(i, now.size() - 1));
        }
        float step = 0.01f;
        boolean changed = switch (size) {
            case 1 -> ImGui.dragFloat(label, v, step);
            case 2 -> ImGui.dragFloat2(label, v, step);
            case 3 -> in.kind() == Kind.COLOR ? ImGui.colorEdit3(label, v) : ImGui.dragFloat3(label, v, step);
            default -> ImGui.dragFloat4(label, v, step);
        };
        if (changed) {
            List<Float> next = new ArrayList<>();
            for (int i = 0; i < size; i++) {
                next.add(Math.round(v[i] * 10_000f) / 10_000f);
            }
            put(node, in, next);
        }
        if (own != null && ImGui.beginPopupContextItem("reset " + in.name())) {
            if (ImGui.menuItem("Back to the usual")) {
                put(node, in, null);
            }
            ImGui.endPopup();
        }
    }

    private void put(Node node, GraphTypes.In in, List<Float> value) {
        change(node.id(), in.name(), "Change " + in.name(), n -> n.with(in.name(), value));
    }

    /** Text that counts when it is ended: half a name is a mistake. */
    private void word(Node node, String key, String label, String help) {
        text.set(node.word(key));
        ImGui.inputText(label, text);
        ImGui.setItemTooltip(help);
        String now = text.get().trim();
        if (ImGui.isItemDeactivatedAfterEdit() && !now.equals(node.word(key))) {
            change(node.id(), key, "Change " + label, n -> n.with(key, now.isEmpty() ? null : now));
            changes.done();
        }
    }

    private void code(Node node) {
        word(node, "title", "title", "what the node is called on the ground");
        word(node, "inputs", "inputs", "names with their types, such as: a float, place vec2, tint color.\n"
                + "Types: float vec2 vec3 vec4 color");
        String output = node.word("output").isEmpty() ? "float" : node.word("output");
        if (ImGui.beginCombo("gives", Kind.of(output).title)) {
            for (Kind each : List.of(Kind.NUMBER, Kind.TWO, Kind.THREE, Kind.FOUR, Kind.COLOR)) {
                if (ImGui.selectable(each.title, each.word().equals(output))) {
                    change(node.id(), "output", "Change what it gives", n -> n.with("output", each.word()));
                    changes.done();
                }
            }
            ImGui.endCombo();
        }
        if (codeOf != node.id() || !node.word("code").equals(codeWas)) {
            codeOf = node.id();
            codeWas = node.word("code");
            code.set(codeWas);
        }
        ImGui.textDisabled("GLSL that returns the result");
        if (ImGui.inputTextMultiline("##code", code, ImGui.getContentRegionAvailX(), 12f * ImGui.getTextLineHeight())) {
            String now = code.get();
            codeWas = now;
            change(node.id(), "code", "Write code", n -> n.with("code", now));
        }
        ImGui.setItemTooltip("It can use its inputs, u_time, u_<setting> and the engine's functions, such as\n"
                + "ember_valueNoise(vec2), ember_valueNoise3(vec3) and ember_fbm(vec2)");
    }

    void change(int node, String key, String label, UnaryOperator<Node> change) {
        changes.change("node " + node + " " + key, label, graph -> {
            Node now = graph.node(node);
            return now == null ? graph : graph.with(change.apply(now)).tidy(types);
        });
    }
}
