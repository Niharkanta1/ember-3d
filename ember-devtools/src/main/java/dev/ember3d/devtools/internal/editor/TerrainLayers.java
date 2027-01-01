package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.devtools.internal.editor.LayerRules.Rule;
import imgui.ImGui;
import imgui.flag.ImGuiColorEditFlags;
import java.util.List;
import java.util.Locale;
import java.util.function.UnaryOperator;

/** The layers of the open terrain in its panel (F3-115): what they are, their rules, and what is painted. */
final class TerrainLayers {

    private static final String LAYERS = "layers";
    private static final List<String> NAV = List.of("walk", "block", "ignore", "water", "grass");

    private final TerrainEditor land;
    private final PrefabPanel texts;
    private final OpenFiles files;
    /** The layer that is painted, by its number. */
    int chosen;
    float noise = 0.4f;
    boolean byRules;

    private final float[] f1 = new float[1];
    private final float[] f2 = new float[2];
    private final float[] f3 = new float[3];

    TerrainLayers(TerrainEditor land, PrefabPanel texts, OpenFiles files) {
        this.land = land;
        this.texts = texts;
        this.files = files;
    }

    private JsonValue settings() {
        return land.state().settings;
    }

    List<String> names() {
        return TerrainPath.layers(settings());
    }

    private void set(String key, UnaryOperator<JsonValue> change) {
        land.edit(key, "Change the layers", g -> g.withSettings(change.apply(g.settings)));
    }

    private void set(int layer, String name, JsonValue value) {
        set("layer " + layer + " " + name,
                json -> EnvironmentDocument.withEntry(json, LAYERS, layer, name, value));
    }

    LayerRules rules() {
        TerrainState ground = land.state().under();
        return new LayerRules(ground, land::isWet);
    }

    /** Paints everything by the rules. */
    void fill() {
        LayerRules rules = rules();
        land.nextStep();
        land.edit("fill", "Fill by the rules", g -> rules.fill());
        land.nextStep();
    }

    /** What the Paint tool has beside the brush. */
    void paintSettings() {
        List<String> names = names();
        chosen = Math.min(chosen, names.size() - 1);
        for (int i = 0; i < names.size(); i++) {
            swatch(i, 18f);
            ImGui.sameLine();
            if (ImGui.radioButton(names.get(i) + "##paint" + i, !byRules && chosen == i)) {
                chosen = i;
                byRules = false;
            }
        }
        if (ImGui.radioButton("by the rules", byRules)) {
            byRules = true;
        }
        ImGui.setItemTooltip("Each place gets the layer that the rules below give it");
        f1[0] = noise;
        if (ImGui.sliderFloat("ragged edge", f1, 0f, 1f, "%.2f")) {
            noise = f1[0];
        }
    }

    private void swatch(int layer, float size) {
        JsonValue its = EnvironmentDocument.list(settings(), LAYERS).get(layer);
        String texture = its.getString("texture", null);
        if (texture == null || !files.picture(texture, size)) {
            colour(its.getString("color", "#ffffff"));
            ImGui.colorButton("##swatch" + layer, new float[] {f3[0], f3[1], f3[2], 1f}, ImGuiColorEditFlags.NoTooltip,
                    size, size);
        }
    }

    private void colour(String text) {
        try {
            Color c = Color.valueOf(text);
            f3[0] = c.r;
            f3[1] = c.g;
            f3[2] = c.b;
        } catch (RuntimeException e) {   // the problems of the terrain name it
            f3[0] = f3[1] = f3[2] = 1f;
        }
    }

    void draw() {
        List<JsonValue> all = EnvironmentDocument.list(settings(), LAYERS);
        String look = settings().getString("look", "toon");
        if (ImGui.beginCombo("look", look)) {
            for (String each : List.of("toon", "pbr")) {
                if (ImGui.selectable(each, each.equals(look))) {
                    set("look", json -> PrefabPanel.with(json, "look", new JsonValue(each)));
                }
            }
            ImGui.endCombo();
        }
        for (int i = 0; i < all.size(); i++) {
            ImGui.pushID("layer" + i);
            swatch(i, 18f);
            ImGui.sameLine();
            if (ImGui.treeNode("one", all.get(i).getString("name", "layer " + (i + 1)))) {
                layer(all, i);
                ImGui.treePop();
            }
            ImGui.popID();
        }
        ImGui.beginDisabled(all.size() >= LayerPaint.LAYERS);
        if (ImGui.button("Add a layer")) {
            String name = "layer " + (all.size() + 1);
            set("add", json -> EnvironmentDocument.withList(json, LAYERS, list -> {
                JsonValue made = new JsonValue(JsonValue.ValueType.object);
                made.addChild("name", new JsonValue(name));
                made.addChild("color", new JsonValue("#b0a890"));
                made.addChild("metres", new JsonValue(4L));
                list.add(made);
                return list;
            }));
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("Up to four");
        ImGui.sameLine();
        if (ImGui.button("Fill by the rules")) {
            fill();
        }
        ImGui.setItemTooltip("Paints everything anew: the first layer lies everywhere, and each further one with\n"
                + "a rule covers those before it. What was painted by hand is painted over.");
        steep(all);
    }

    private void layer(List<JsonValue> all, int i) {
        JsonValue its = all.get(i);
        String name = its.getString("name", "layer " + (i + 1));
        String typed = texts.text("terrain layer " + i, "name", name);
        if (typed != null && !typed.isBlank() && !names().contains(typed.trim()) && isFree()) {
            rename(i, name, typed.trim());
        }
        colour(its.getString("color", "#ffffff"));
        if (ImGui.colorEdit3("colour", f3)) {
            set(i, "color", new JsonValue(String.format(Locale.ROOT, "#%02x%02x%02x", Math.round(f3[0] * 255f),
                    Math.round(f3[1] * 255f), Math.round(f3[2] * 255f))));
        }
        ImGui.pushID("texture");
        String picture = texts.pick("terrain texture " + i, "texture", its.getString("texture", ""), "texture", null,
                () -> { });
        ImGui.popID();
        if (picture != null) {
            set(i, "texture", picture.isBlank() ? null : new JsonValue(picture.trim()));
        }
        f1[0] = its.getFloat("metres", 4f);
        if (ImGui.dragFloat("metres wide", f1, 0.05f, 0.1f, 1000f, "%.1f")) {
            set(i, "metres", new JsonValue(Math.max(0.1f, f1[0])));
        }
        ImGui.setItemTooltip("How much ground the texture covers");
        String step = texts.text("terrain step " + i, "step sound", its.getString("step", ""));
        if (step != null) {
            set(i, "step", step.isBlank() ? null : new JsonValue(step.trim()));
        }
        ImGui.setItemTooltip("A name for the game: Terrain.layerStep");
        String nav = its.getString("nav", "walk");
        if (ImGui.beginCombo("navmesh", nav)) {
            for (String each : NAV) {
                if (ImGui.selectable(each, each.equals(nav))) {
                    set(i, "nav", each.equals("walk") ? null : new JsonValue(each));
                }
            }
            ImGui.endCombo();
        }
        if (i > 0) {
            rule(name);
        } else {
            ImGui.textDisabled("By the rules, the first layer lies everywhere.");
        }
        ImGui.beginDisabled(i == 0);
        if (ImGui.smallButton("Up")) {
            if (isFree()) {
                order(i, i - 1);
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(i == all.size() - 1);
        if (ImGui.smallButton("Down")) {
            if (isFree()) {
                order(i, i + 1);
            }
        }
        ImGui.endDisabled();
        ImGui.sameLine();
        ImGui.beginDisabled(all.size() == 1);
        if (ImGui.smallButton("Remove") && isFree()) {
            remove(i);
        }
        ImGui.endDisabled();
        ImGui.setItemTooltip("The first layer takes its place on the ground");
    }

    /** In a land, the pieces that are not open have what is painted by the layers' numbers and names (F3-184). */
    private boolean isFree() {
        if (land.isPart()) {
            land.say("Other pieces of the land have this layer too: its name and place can only change while all "
                    + "pieces are open, in a land of up to 3 x 3");
        }
        return !land.isPart();
    }

    void rename(int layer, String from, String to) {
        set("rename", json -> {
            JsonValue out = EnvironmentDocument.withEntry(json, LAYERS, layer, "name", new JsonValue(to));
            if (from.equals(steepLayer(json))) {
                out = EnvironmentDocument.with(out, "steep", "layer", new JsonValue(to));
            }
            List<TerrainPath> paths = TerrainPath.of(json);
            if (!paths.isEmpty()) {
                out = TerrainPath.with(out, paths.stream().map(p -> !p.layer().equals(from) ? p
                        : new TerrainPath(to, p.width(), p.ease(), p.points())).toList());
            }
            out = PlantRule.renamedLayer(out, from, to);
            JsonValue rule = LayerRules.rule(json, from);
            return rule == null ? out : LayerRules.with(LayerRules.with(out, from, null), to, Rule.of(rule));
        });
    }

    private static String steepLayer(JsonValue json) {
        JsonValue its = json.get("steep");
        return its == null ? null : its.getString("layer", null);
    }

    /** Puts a layer at another place; what is painted looks the same. */
    void order(int layer, int to) {
        int[] from = new int[names().size()];
        for (int i = 0; i < from.length; i++) {
            from[i] = i == layer ? to : i == to ? layer : i;
        }
        land.nextStep();
        land.edit("order", "Order the layers", g -> g.layers(from)
                .withSettings(EnvironmentDocument.moved(g.settings, LAYERS, layer, to - layer)));
        chosen = to;
    }

    void remove(int layer) {
        String name = names().get(layer);
        int[] from = new int[names().size() - 1];
        for (int i = 0; i < from.length; i++) {
            from[i] = i < layer ? i : i + 1;
        }
        land.nextStep();
        land.edit("remove", "Remove a layer", g -> {
            JsonValue json = EnvironmentDocument.withList(g.settings, LAYERS, list -> {
                list.remove(layer);
                return list;
            });
            json = name.equals(steepLayer(json)) ? PrefabPanel.with(json, "steep", null) : json;
            return g.layers(from).withSettings(PlantRule.renamedLayer(LayerRules.with(json, name, null), name, null));
        });
        chosen = 0;
    }

    /** Gives a layer the rule that it lies at water. */
    void nearWater(int layer, float metres) {
        String name = names().get(layer);
        set("rule " + name, json -> LayerRules.with(json, name, new Rule(Rule.ALL.low(), Rule.ALL.high(), 0f, 90f,
                0.3f, metres)));
    }

    private void rule(String layer) {
        JsonValue its = LayerRules.rule(settings(), layer);
        if (ImGui.checkbox("rule", its != null)) {
            set("rule " + layer, json -> LayerRules.with(json, layer, its != null ? null : Rule.ALL));
            return;
        }
        ImGui.setItemTooltip("Where Fill by the rules puts it");
        if (its == null) {
            return;
        }
        Rule r = Rule.of(its);
        Rule next = r;
        f2[0] = r.low();
        f2[1] = r.high();
        if (ImGui.dragFloat2("heights, m", f2, 0.2f, -1000f, 1000f, "%.1f")) {
            next = new Rule(f2[0], f2[1], r.flat(), r.steep(), r.noise(), r.water());
        }
        f2[0] = r.flat();
        f2[1] = r.steep();
        if (ImGui.dragFloat2("slopes, degrees", f2, 0.3f, 0f, 90f, "%.0f")) {
            next = new Rule(r.low(), r.high(), f2[0], f2[1], r.noise(), r.water());
        }
        f1[0] = r.water();
        if (ImGui.dragFloat("up to m from water", f1, 0.05f, 0f, 200f, r.water() <= 0f ? "anywhere" : "%.1f")) {
            next = new Rule(r.low(), r.high(), r.flat(), r.steep(), r.noise(), f1[0]);
        }
        f1[0] = r.noise();
        if (ImGui.sliderFloat("ragged", f1, 0f, 1f, "%.2f")) {
            next = new Rule(r.low(), r.high(), r.flat(), r.steep(), f1[0], r.water());
        }
        if (next != r) {
            Rule now = next;
            set("rule " + layer, json -> LayerRules.with(json, layer, now));
        }
    }

    private void steep(List<JsonValue> all) {
        ImGui.separatorText("Steep ground, always");
        String now = steepLayer(settings());
        if (ImGui.beginCombo("looks like", now == null ? "what is painted" : now)) {
            if (ImGui.selectable("what is painted", now == null)) {
                set("steep", json -> PrefabPanel.with(json, "steep", null));
            }
            for (JsonValue each : all) {
                String name = each.getString("name", "");
                if (ImGui.selectable(name, name.equals(now))) {
                    set("steep", json -> EnvironmentDocument.with(json, "steep", "layer", new JsonValue(name)));
                }
            }
            ImGui.endCombo();
        }
        if (now == null) {
            return;
        }
        JsonValue its = settings().get("steep");
        f2[0] = its.getFloat("from", 35f);
        f2[1] = its.getFloat("to", 45f);
        if (ImGui.dragFloat2("from, fully at", f2, 0.2f, 0f, 90f, "%.0f")) {
            float from = f2[0];
            float to = Math.max(from + 1f, f2[1]);
            set("steep degrees", json -> EnvironmentDocument.with(EnvironmentDocument.with(json, "steep", "from",
                    new JsonValue(from)), "steep", "to", new JsonValue(to)));
        }
    }
}
