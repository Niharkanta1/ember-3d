package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.debug.DebugOverlay;
import dev.ember3d.devtools.internal.Tones;
import dev.ember3d.devtools.internal.editor.PlantState.Tree;
import dev.ember3d.devtools.internal.editor.Scatter.Kind;
import dev.ember3d.devtools.internal.editor.Scatter.Place;
import imgui.ImGui;
import imgui.flag.ImGuiCol;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** Grass, trees and prefabs on the open terrain (F3-116): their brushes, their kinds and the rules of each. */
final class TerrainPlanting {

    /** What a phone of today draws at 60 frames a second beside a landscape. */
    private static final int PHONE_TUFTS = 6000;
    private static final int PHONE_TREES = 150;
    private static final int MOST_TREES = 100_000;
    private static final int MOST_OBJECTS = 2000;
    private static final Color NEW = new Color(0.4f, 1f, 0.6f, 1f);
    private static final Color GONE = new Color(1f, 0.4f, 0.35f, 1f);

    enum What {
        GRASS("grass", "grass", 8),
        TREES("trees", "tree", 16),
        OBJECTS("objects", "prefab", 16);

        final String key;
        final String one;
        final int most;

        What(String key, String one, int most) {
            this.key = key;
            this.one = one;
            this.most = most;
        }
    }

    private final TerrainEditor land;
    private final PrefabPanel texts;
    private final Set<String> off = new HashSet<>();   // the kinds that are not painted, with their What
    private float grassDensity = 1f;
    private float density = 0.6f;
    private boolean single;
    private int seed = 1;

    // of the stroke that is being made
    private What what;
    private boolean takes;
    private PlantGround ground;
    private List<Kind> kinds;
    private PlantState plants;
    private final List<float[]> values = new ArrayList<>();   // of the grass kinds
    private final List<Placed> placed = new ArrayList<>();
    private final Set<Integer> removed = new LinkedHashSet<>();
    private final List<Placed> there = new ArrayList<>();     // objects of the map

    private final float[] f1 = new float[1];
    private final float[] f2 = new float[2];
    private final int[] i1 = new int[1];

    /** An object, from the corner. @param number in the map, or -1 for a new one */
    record Placed(String prefab, float x, float z, float spacing, int number, JsonValue json) {
    }

    TerrainPlanting(TerrainEditor land, PrefabPanel texts) {
        this.land = land;
        this.texts = texts;
    }

    // ---- The settings ----

    private JsonValue settings() {
        return land.state().settings;
    }

    static List<JsonValue> list(JsonValue settings, What what) {
        if (what != What.OBJECTS) {
            return EnvironmentDocument.list(settings, what.key);
        }
        JsonValue editor = settings.get(TerrainDocument.EDITOR);
        return editor == null ? List.of() : EnvironmentDocument.list(editor, what.key);
    }

    static JsonValue withList(JsonValue settings, What what, UnaryOperator<List<JsonValue>> change) {
        if (what != What.OBJECTS) {
            return EnvironmentDocument.withList(settings, what.key, change);
        }
        JsonValue editor = settings.get(TerrainDocument.EDITOR);
        return PrefabPanel.with(settings, TerrainDocument.EDITOR, EnvironmentDocument.withList(
                editor == null ? new JsonValue(JsonValue.ValueType.object) : editor, what.key, change));
    }

    static String name(What what, JsonValue kind) {
        return kind.getString(what == What.OBJECTS ? "prefab" : "name", "");
    }

    static String ruleKey(What what, String name) {
        return what.key + " " + name;
    }

    private void set(String key, UnaryOperator<JsonValue> change) {
        land.editSettings("plants " + key, "Change what grows", change);
    }

    private void set(What of, int index, String key, JsonValue value) {
        set(of.key + index + key, json -> withList(json, of, all -> {
            all.set(index, PrefabPanel.with(all.get(index), key, value));
            return all;
        }));
    }

    /** The kinds that are ticked. */
    private List<Kind> chosen(What of) {
        List<Kind> out = new ArrayList<>();
        for (JsonValue v : list(settings(), of)) {
            String name = name(of, v);
            if (!off.contains(ruleKey(of, name))) {
                JsonValue size = v.get("size");
                out.add(new Kind(name, v.getFloat("weight", 1f), v.getFloat("spacing", of == What.OBJECTS ? 3f : 4f),
                        size == null ? 0.8f : size.getFloat(0), size == null ? 1.2f : size.getFloat(1),
                        of == What.TREES ? v.getFloat("trunk", 0.25f) : of == What.OBJECTS ? v.getFloat("wide", 0.5f)
                                : 0f, PlantRule.in(settings(), ruleKey(of, name))));
            }
        }
        return out;
    }

    // ---- Strokes ----

    /** Begins a stroke. @param takes whether it takes away */
    void begin(What what, boolean takes) {
        this.what = what;
        this.takes = takes;
        kinds = chosen(what);
        plants = land.state().plants;
        if (kinds.isEmpty()) {
            land.say(list(settings(), what).isEmpty() ? "Add a kind first" : "Tick what is to be painted");
        }
        ground = land.plantGround();
        values.clear();
        placed.clear();
        removed.clear();
        there.clear();
        if (what == What.GRASS) {
            kinds.forEach(kind -> values.add(plants.grass(kind.name())));
        } else if (what == What.OBJECTS) {
            there.addAll(land.objects());
        }
    }

    boolean isWorking() {
        return ground != null;
    }

    /** One dab. @param part 0 to 1, how much of the way grass goes with it */
    void dab(HeightBrush brush, float x, float z, float part) {
        switch (what) {
            case GRASS -> grass(brush, x, z, part);
            case TREES -> trees(brush, x, z);
            default -> objects(brush, x, z);
        }
    }

    /** Shows what the dabs have made. */
    void show() {
        PlantState now = plants;
        if (what != What.OBJECTS) {
            land.editPlants(land.key(), takes ? "Take " + what.key + " away" : "Plant " + what.key, before -> now);
        }
    }

    private void grass(HeightBrush brush, float x, float z, float part) {
        int x0 = Math.max(0, (int) Math.floor(x - brush.radius()));
        int z0 = Math.max(0, (int) Math.floor(z - brush.radius()));
        int x1 = Math.min(plants.width - 1, (int) Math.ceil(x + brush.radius()));
        int z1 = Math.min(plants.depth - 1, (int) Math.ceil(z + brush.radius()));
        for (int k = 0; k < kinds.size(); k++) {
            Kind kind = kinds.get(k);
            float[] its = values.get(k);
            float most = takes ? 0f : grassDensity * 255f;
            for (int iz = z0; iz <= z1; iz++) {
                for (int ix = x0; ix <= x1; ix++) {
                    float w = brush.weight(ix + 0.5f - x, iz + 0.5f - z);
                    int at = iz * plants.width + ix;
                    if (w > 0f && (takes || its[at] < most
                            && ground.fits(kind.rule(), ix + 0.5f, iz + 0.5f, 0f, kind.name().hashCode()))) {
                        its[at] += (most - its[at]) * Math.min(1f, w * part * 2f);
                    }
                }
            }
            plants = plants.withGrass(kind.name(), its, x0, z0, x1, z1);
        }
    }

    private boolean isChosen(String name) {
        for (Kind kind : kinds) {
            if (kind.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private void trees(HeightBrush brush, float x, float z) {
        float hx = land.state().sizeX() / 2f;
        float hz = land.state().sizeZ() / 2f;
        if (takes) {
            plants = plants.withTrees(List.of(), t -> isChosen(t.kind())
                    && brush.weight(t.x() + hx - x, t.z() + hz - z) > 0f);
            return;
        }
        if (single) {
            return;
        }
        plants = plants.withTrees(grow(brush, x, z), t -> false);
    }

    private List<Tree> grow(HeightBrush brush, float x, float z) {
        TerrainState s = land.state();
        float hx = s.sizeX() / 2f;
        float hz = s.sizeZ() / 2f;
        List<Tree> made = new ArrayList<>();
        Spacing spacing = new Spacing(plants, settings());
        Scatter.over(s, ground, kinds, seed, density, brush, x, z, (px, pz, kind) -> {
            for (int i = made.size() - 1; i >= 0; i--) {
                Tree t = made.get(i);
                float apart = spacing.between(t.kind(), kind.spacing());
                if (Math.hypot(t.x() + hx - px, t.z() + hz - pz) < apart) {
                    return false;
                }
            }
            return plants.trees() + made.size() < MOST_TREES && spacing.free(px - hx, pz - hz, kind.spacing());
        }, p -> made.add(new Tree(p.kind().name(), p.x() - hx, p.z() - hz, p.turn(), p.size())));
        return made;
    }

    /** How far trees stand from each other: half of what each of the two wants. */
    private static final class Spacing {
        private final PlantState plants;
        private final Map<String, Float> own = new HashMap<>();
        private float most = 1f;

        Spacing(PlantState plants, JsonValue settings) {
            this.plants = plants;
            for (JsonValue v : list(settings, What.TREES)) {
                own.put(name(What.TREES, v), v.getFloat("spacing", 4f));
                most = Math.max(most, v.getFloat("spacing", 4f));
            }
        }

        float between(String kind, float spacing) {
            return (own.getOrDefault(kind, 2f) + spacing) / 2f;
        }

        boolean free(float x, float z, float spacing) {
            boolean[] out = {true};
            plants.near(x, z, (most + spacing) / 2f, t -> out[0] &= Math.hypot(t.x() - x, t.z() - z)
                    >= between(t.kind(), spacing));
            return out[0];
        }
    }

    /** A click with "one by one": a tree just there, whatever the rules say. */
    void one(float x, float z) {
        if (what != What.TREES || !single || takes || kinds.isEmpty()) {
            return;
        }
        Kind kind = kinds.get(0);
        int n = plants.trees() * 7919;
        float turn = Math.floorMod(n, 360);
        float size = kind.small() + (kind.large() - kind.small()) * Math.floorMod(n, 101) / 100f;
        plants = plants.withTrees(List.of(new Tree(kind.name(), x - land.state().sizeX() / 2f,
                z - land.state().sizeZ() / 2f, turn, size)), t -> false);
        show();
    }

    private void objects(HeightBrush brush, float x, float z) {
        if (takes) {
            for (Placed p : there) {
                if (isChosen(p.prefab()) && brush.weight(p.x() - x, p.z() - z) > 0f) {
                    removed.add(p.number());
                }
            }
            return;
        }
        int before = placed.size();
        scatterObjects(brush, x, z);
        if (placed.size() > before) {
            land.preview(placed.subList(before, placed.size()));
        }
    }

    private void scatterObjects(HeightBrush brush, float x, float z) {
        TerrainState s = land.state();
        List<JsonValue> says = list(settings(), What.OBJECTS);
        Scatter.over(s, ground, kinds, seed, density, brush, x, z, (px, pz, kind) -> placed.size() < MOST_OBJECTS
                && free(there, px, pz, kind.spacing()) && free(placed, px, pz, kind.spacing()), p -> {
                    JsonValue its = says.stream().filter(v -> name(What.OBJECTS, v).equals(p.kind().name())).findFirst()
                            .orElseThrow();
                    placed.add(new Placed(p.kind().name(), p.x(), p.z(), p.kind().spacing(), -1, object(s, its, p)));
                });
    }

    private static boolean free(List<Placed> others, float x, float z, float spacing) {
        for (Placed p : others) {
            if (Math.hypot(p.x() - x, p.z() - z) < (p.spacing() + spacing) / 2f) {
                return false;
            }
        }
        return true;
    }

    /** The object as a map has it, its place from the corner. */
    static JsonValue object(TerrainState s, JsonValue says, Place p) {
        float dx = (s.ground(p.x() + 0.5f, p.z()) - s.ground(p.x() - 0.5f, p.z()));
        float dz = (s.ground(p.x(), p.z() + 0.5f) - s.ground(p.x(), p.z() - 0.5f));
        Vector3 up = new Vector3(-dx, 1f, -dz).nor();
        Quaternion lean = new Quaternion().slerp(new Quaternion().setFromCross(Vector3.Y, up),
                Math.max(0f, Math.min(1f, says.getFloat("tilt", 0f))));
        Quaternion turn = lean.mul(new Quaternion(Vector3.Y, says.getBoolean("turn", true) ? p.turn() : 0f));
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("prefab", new JsonValue(p.kind().name()));
        out.addChild("position", PrefabPanel.array(p.x(), s.ground(p.x(), p.z()) - says.getFloat("sink", 0f)
                * p.size(), p.z()));
        out.addChild("rotation", PrefabPanel.array(turn.getYaw(), turn.getPitch(), turn.getRoll()));
        out.addChild("scale", new JsonValue((double) p.size()));
        return out;
    }

    void end(boolean keep) {
        if (what == What.OBJECTS && keep) {
            land.finishObjects(placed, removed);
        }
        stop();
    }

    void stop() {
        ground = null;
        plants = null;
        values.clear();
        placed.clear();
        removed.clear();
        there.clear();
    }

    /** Plants the ticked kinds everywhere by their rules; their grass and trees of before go, objects stay. */
    void fill(What of) {
        begin(of, false);
        if (kinds.isEmpty()) {
            stop();
            return;
        }
        land.nextStep();
        if (of == What.GRASS) {
            for (Kind kind : kinds) {
                float[] its = new float[plants.width * plants.depth];
                for (int i = 0; i < its.length; i++) {
                    its[i] = ground.fits(kind.rule(), i % plants.width + 0.5f, i / plants.width + 0.5f, 0f,
                            kind.name().hashCode()) ? grassDensity * 255f : 0f;
                }
                plants = plants.withGrass(kind.name(), its, 0, 0, plants.width - 1, plants.depth - 1);
            }
            show();
        } else if (of == What.TREES) {
            plants = plants.withTrees(List.of(), t -> isChosen(t.kind()));
            plants = plants.withTrees(growAll(), t -> false);
            show();
        } else {
            scatterObjects(null, 0f, 0f);
            land.finishObjects(placed, removed);
            if (placed.size() >= MOST_OBJECTS) {
                land.say("It stopped at " + MOST_OBJECTS + " objects");
            }
        }
        stop();
        land.nextStep();
    }

    /** In parts, so that looking for neighbours stays quick. */
    private List<Tree> growAll() {
        PlantState was = plants;
        TerrainState s = land.state();
        int wide = PlantState.SIZE;
        for (float z = wide / 2f; z < s.sizeZ() + wide / 2f; z += wide) {
            for (float x = wide / 2f; x < s.sizeX() + wide / 2f; x += wide) {
                plants = plants.withTrees(grow(new HeightBrush(wide / 2f, 0.999f, true), x, z), t -> false);
            }
        }
        List<Tree> out = new ArrayList<>();
        Set<Tree> before = new HashSet<>();
        was.each(before::add);
        plants.each(t -> {
            if (!before.contains(t)) {
                out.add(t);
            }
        });
        plants = was;
        return out;
    }

    /** Takes all grass and trees off water, paths and buildings, unless their rule wants them there. */
    void clear() {
        PlantGround places = land.plantGround();
        TerrainState s = land.state();
        PlantState out = s.plants;
        for (JsonValue v : list(settings(), What.GRASS)) {
            PlantRule rule = keepsClear(What.GRASS, name(What.GRASS, v));
            if (rule == null) {
                continue;
            }
            float[] its = out.grass(name(What.GRASS, v));
            for (int i = 0; i < its.length; i++) {
                its[i] = its[i] > 0f && places.fits(rule, i % out.width + 0.5f, i / out.width + 0.5f, 0f, 0) ? its[i]
                        : 0f;
            }
            out = out.withGrass(name(What.GRASS, v), its, 0, 0, out.width - 1, out.depth - 1);
        }
        for (JsonValue v : list(settings(), What.TREES)) {
            String name = name(What.TREES, v);
            PlantRule rule = keepsClear(What.TREES, name);
            float trunk = v.getFloat("trunk", 0.25f);
            if (rule != null) {
                out = out.withTrees(List.of(), t -> t.kind().equals(name) && !places.fits(rule,
                        t.x() + s.sizeX() / 2f, t.z() + s.sizeZ() / 2f, trunk * t.size(), 0));
            }
        }
        PlantState now = out;
        land.nextStep();
        land.editPlants(land.key(), "Clear paths and water", before -> now);
        land.nextStep();
    }

    /** A rule that only looks at water, paths and buildings; null for a kind that may be anywhere. */
    private PlantRule keepsClear(What of, String name) {
        PlantRule its = PlantRule.in(settings(), ruleKey(of, name));
        return its.anywhere() ? null : new PlantRule(List.of(), -1e6f, 1e6f, 0f, 90f, 0f, PlantRule.FAR, its.paths(),
                0f, false);
    }

    // ---- Lines in the scene ----

    void shapes(DebugOverlay debug) {
        if (what != What.OBJECTS || ground == null) {
            return;
        }
        for (Placed p : placed) {
            cross(debug, p, NEW);
        }
        for (Placed p : there) {
            if (removed.contains(p.number())) {
                cross(debug, p, GONE);
            }
        }
    }

    private void cross(DebugOverlay debug, Placed p, Color colour) {
        land.dot(debug, p.x() - land.state().sizeX() / 2f, p.z() - land.state().sizeZ() / 2f, colour);
    }

    // ---- The panel ----

    /** For the scripted checks and tests. */
    void set(float grassDensity, float density, boolean single, int seed) {
        this.grassDensity = grassDensity;
        this.density = density;
        this.single = single;
        this.seed = seed;
    }

    boolean isSingle() {
        return single;
    }

    void draw(What of) {
        List<JsonValue> all = list(settings(), of);
        if (of == What.OBJECTS && land.host() == null) {
            ImGui.textWrapped("Objects are put into a map: open the terrain from its map (Tab).");
        }
        f1[0] = of == What.GRASS ? grassDensity : density;
        if (ImGui.sliderFloat("density", f1, 0.02f, 1f, "%.2f")) {
            if (of == What.GRASS) {
                grassDensity = f1[0];
            } else {
                density = f1[0];
            }
        }
        ImGui.setItemTooltip(of == What.GRASS ? "1 is as thick as the kind says"
                : "1 puts one wherever the spacing lets it. Painting twice does not make it fuller");
        if (of != What.GRASS) {
            i1[0] = seed;
            if (ImGui.dragInt("seed", i1)) {
                seed = i1[0];
            }
            ImGui.setItemTooltip("Another number takes other places");
        }
        if (of == What.TREES && ImGui.checkbox("one by one", single)) {
            single = !single;
        }
        if (of == What.TREES) {
            ImGui.setItemTooltip("A click puts one tree of the first ticked kind just there, whatever its rule says");
        }
        ImGui.separatorText("Kinds");
        for (int i = 0; i < all.size(); i++) {
            ImGui.pushID(of.key + i);
            String name = name(of, all.get(i));
            String key = ruleKey(of, name);
            if (ImGui.checkbox("##on", !off.contains(key)) && !off.remove(key)) {
                off.add(key);
            }
            ImGui.setItemTooltip("Painted, erased and filled when ticked");
            ImGui.sameLine();
            if (ImGui.treeNode("kind", name.isEmpty() ? "(choose)" : name)) {
                kind(of, i, all.get(i), name);
                ImGui.treePop();
            }
            ImGui.popID();
        }
        ImGui.beginDisabled(all.size() >= of.most);
        if (of == What.GRASS) {
            if (ImGui.button("Add grass")) {
                add(of, "grass", null);
            }
        } else {
            String asset = texts.pick("add " + of.key, of == What.TREES ? "add a tree" : "add a prefab", "",
                    of == What.TREES ? "model" : "prefab", null, () -> { });
            if (asset != null && !asset.isBlank()) {
                add(of, asset.trim(), asset.trim());
            }
        }
        ImGui.endDisabled();
        if (ImGui.button(of == What.OBJECTS ? "Put them by the rules" : "Fill by the rules")) {
            fill(of);
        }
        ImGui.setItemTooltip(of == What.OBJECTS ? "The ticked prefabs, over the whole terrain"
                : "The ticked kinds, over the whole terrain; what was painted of them goes");
        if (of != What.OBJECTS) {
            ImGui.sameLine();
            if (ImGui.button("Clear paths and water")) {
                clear();
            }
            ImGui.setItemTooltip("Takes grass and trees off paths, water and buildings that came later");
        }
        counts();
    }

    /** Adds a kind. @param asset the model of a tree or the prefab */
    void add(What of, String wanted, String asset) {
        set("add", json -> withList(json, of, all -> {
            JsonValue made = new JsonValue(JsonValue.ValueType.object);
            if (of == What.OBJECTS) {
                if (all.stream().anyMatch(v -> name(of, v).equals(asset))) {
                    return all;
                }
                made.addChild("prefab", new JsonValue(asset));
            } else {
                String stem = wanted.substring(wanted.lastIndexOf('.') + 1);
                String name = stem;
                for (int n = 2; used(all, of, name); n++) {
                    name = stem + " " + n;
                }
                made.addChild("name", new JsonValue(name));
                if (asset != null) {
                    made.addChild("model", new JsonValue(asset));
                }
            }
            all.add(made);
            return all;
        }));
        land.nextStep();
    }

    private static boolean used(List<JsonValue> all, What of, String name) {
        return all.stream().anyMatch(v -> name(of, v).equals(name));
    }

    private void kind(What of, int i, JsonValue its, String name) {
        if (of != What.OBJECTS) {
            String typed = texts.text(of.key + " name " + i, "name", name);
            if (typed != null && !typed.isBlank() && !used(list(settings(), of), of, typed.trim())
                    && isFree()) {
                rename(of, i, name, typed.trim());
            }
        }
        if (of != What.OBJECTS) {
            asset(of, i, its, "model", "model");
            asset(of, i, its, "material", "material");
        }
        if (of == What.GRASS) {
            grassKind(i, its);
        } else {
            number(of, i, its, "spacing", "metres apart", 4f - (of == What.OBJECTS ? 1f : 0f), 0.05f, 0.3f, 200f);
            sizes(of, i, its, 0.05f, 20f);
        }
        if (of == What.TREES) {
            number(of, i, its, "trunk", "trunk radius, m", 0.25f, 0.01f, 0f, 20f);
            ImGui.setItemTooltip("Solid for characters, bodies and guards; 0 for a bush one walks through");
            number(of, i, its, "height", "solid up to, m", 3f, 0.05f, 0.1f, 100f);
            number(of, i, its, "sink", "into the ground, m", 0.05f, 0.01f, 0f, 10f);
            asset(of, i, its, "far", "model");
            ImGui.setItemTooltip("A simpler model for trees far away");
            if (its.has("far")) {
                number(of, i, its, "farFrom", "far from, m", 50f, 0.5f, 1f, 10_000f);
            }
        } else if (of == What.OBJECTS) {
            number(of, i, its, "weight", "how often", 1f, 0.02f, 0f, 100f);
            number(of, i, its, "wide", "half as wide, m", 0.5f, 0.02f, 0f, 50f);
            ImGui.setItemTooltip("How far it keeps from paths, water and buildings");
            number(of, i, its, "tilt", "tilt to the slope", 0f, 0.01f, 0f, 1f);
            number(of, i, its, "sink", "into the ground, m", 0f, 0.01f, -10f, 10f);
            boolean turn = its.getBoolean("turn", true);
            if (ImGui.checkbox("turned at random", turn)) {
                set(of, i, "turn", turn ? new JsonValue(false) : null);
            }
        }
        rule(of, name, i);
        if (ImGui.smallButton("Remove") && (of == What.OBJECTS || isFree())) {
            remove(of, i, name);
        }
        if (of == What.GRASS && i > 0) {
            ImGui.sameLine();
            if (ImGui.smallButton("Up")) {
                set("order", json -> EnvironmentDocument.moved(json, of.key, i, -1));
                land.nextStep();
            }
            ImGui.setItemTooltip("Slow devices only draw the first kinds");
        }
    }

    private void asset(What of, int i, JsonValue its, String key, String type) {
        ImGui.pushID(key);
        String next = texts.pick("plant " + of.key + key + i, key.equals("far") ? "far model" : key,
                its.getString(key, ""), type, null, () -> { });
        ImGui.popID();
        if (next != null && !(next.isBlank() && of == What.TREES && key.equals("model"))) {
            set(of, i, key, next.isBlank() ? null : new JsonValue(next.trim()));
        }
    }

    private void grassKind(int i, JsonValue its) {
        if (its.getString("material", null) == null) {
            Color c;
            try {
                c = Color.valueOf(its.getString("color", "#6f9a44"));
            } catch (RuntimeException e) {   // the problems of the terrain name it
                c = Color.WHITE;
            }
            float[] f3 = {c.r, c.g, c.b};
            if (ImGui.colorEdit3("colour", f3)) {
                set(What.GRASS, i, "color", new JsonValue(String.format(Locale.ROOT, "#%02x%02x%02x",
                        Math.round(f3[0] * 255f), Math.round(f3[1] * 255f), Math.round(f3[2] * 255f))));
            }
        }
        number(What.GRASS, i, its, "density", "tufts a square metre", 4f, 0.05f, 0.05f, 32f);
        number(What.GRASS, i, its, "height", "height, m", 0.4f, 0.01f, 0.02f, 5f);
        ImGui.setItemTooltip("Of the built-in tuft; a model has its own");
        sizes(What.GRASS, i, its, 0.5f, 1.5f);
        number(What.GRASS, i, its, "sway", "sways", 1f, 0.01f, 0f, 1f);
    }

    private void number(What of, int i, JsonValue its, String key, String label, float standard, float speed,
            float least, float most) {
        f1[0] = its.getFloat(key, standard);
        if (ImGui.dragFloat(label, f1, speed, least, most, "%.2f")) {
            set(of, i, key, new JsonValue(Math.max(least, Math.min(most, Math.round(f1[0] * 1000f) / 1000f))));
        }
    }

    private void sizes(What of, int i, JsonValue its, float least, float most) {
        JsonValue size = its.get("size");
        f2[0] = size == null ? 0.8f : size.getFloat(0);
        f2[1] = size == null ? 1.2f : size.getFloat(1);
        if (ImGui.dragFloat2("smallest, largest", f2, 0.01f, least, most, "%.2f")) {
            float small = Math.max(least, Math.min(most, f2[0]));
            set(of, i, "size", TerrainPath.place(small, Math.max(small, Math.min(most, f2[1]))));
        }
    }

    private void rule(What of, String name, int i) {
        String key = ruleKey(of, name);
        PlantRule r = PlantRule.in(settings(), key);
        PlantRule next = r;
        ImGui.textDisabled("Where it may be");
        for (String layer : land.layers().names()) {
            boolean on = r.layers().isEmpty() || r.layers().contains(layer);
            if (ImGui.checkbox(layer + "##on layer", on)) {
                List<String> layers = new ArrayList<>(r.layers().isEmpty() ? land.layers().names() : r.layers());
                if (on) {
                    layers.remove(layer);
                } else {
                    layers.add(layer);
                }
                next = r.withLayers(layers.size() == land.layers().names().size() || layers.isEmpty() ? List.of()
                        : layers);
            }
            ImGui.sameLine();
        }
        ImGui.newLine();
        f2[0] = r.low();
        f2[1] = r.high();
        if (ImGui.dragFloat2("heights, m", f2, 0.2f, -1000f, 1000f, "%.1f")) {
            next = new PlantRule(r.layers(), f2[0], f2[1], r.flat(), r.steep(), r.waterFrom(), r.waterTo(), r.paths(),
                    r.patches(), r.anywhere());
        }
        f2[0] = r.flat();
        f2[1] = r.steep();
        if (ImGui.dragFloat2("slopes, degrees", f2, 0.3f, 0f, 90f, "%.0f")) {
            next = new PlantRule(r.layers(), r.low(), r.high(), f2[0], f2[1], r.waterFrom(), r.waterTo(), r.paths(),
                    r.patches(), r.anywhere());
        }
        f2[0] = r.waterFrom();
        f2[1] = r.waterTo();
        if (ImGui.dragFloat2("m from water", f2, 0.1f, 0f, PlantRule.FAR, "%.1f")) {
            next = new PlantRule(r.layers(), r.low(), r.high(), r.flat(), r.steep(), f2[0], f2[1], r.paths(),
                    r.patches(), r.anywhere());
        }
        ImGui.setItemTooltip("At least and at most. " + (int) PlantRule.FAR + " is anywhere");
        f1[0] = r.paths();
        if (ImGui.dragFloat("m from paths", f1, 0.05f, 0f, 30f, "%.1f")) {
            next = new PlantRule(r.layers(), r.low(), r.high(), r.flat(), r.steep(), r.waterFrom(), r.waterTo(), f1[0],
                    r.patches(), r.anywhere());
        }
        f1[0] = r.patches();
        if (ImGui.sliderFloat("in patches", f1, 0f, 1f, "%.2f")) {
            next = new PlantRule(r.layers(), r.low(), r.high(), r.flat(), r.steep(), r.waterFrom(), r.waterTo(),
                    r.paths(), f1[0], r.anywhere());
        }
        ImGui.setItemTooltip("0 grows everywhere, 1 only in a few places");
        if (ImGui.checkbox("also in water, on paths, in buildings", r.anywhere())) {
            next = new PlantRule(r.layers(), r.low(), r.high(), r.flat(), r.steep(), r.waterFrom(), r.waterTo(),
                    r.paths(), r.patches(), !r.anywhere());
        }
        if (next != r) {
            rule(of, i, name, next);
        }
    }

    void rule(What of, int i, String name, PlantRule rule) {
        set("rule " + of.key + i, json -> {
            JsonValue out = PlantRule.with(json, ruleKey(of, name), rule);
            return of != What.GRASS ? out : withList(out, of, all -> {   // games leave out grass under water
                all.set(i, PrefabPanel.with(all.get(i), "wet", rule.anywhere() ? new JsonValue(true) : null));
                return all;
            });
        });
    }

    /** In a land, plants of this kind may grow on pieces that are not open (F3-184). */
    private boolean isFree() {
        if (land.isPart()) {
            land.say("It may grow on other pieces of the land: its name can only change, and it can only go, while all "
                    + "pieces are open, in a land of up to 3 x 3");
        }
        return !land.isPart();
    }

    void rename(What of, int i, String from, String to) {
        land.nextStep();
        land.edit(land.key(), "Rename " + from, g -> {
            JsonValue json = withList(g.settings, of, all -> {
                all.set(i, PrefabPanel.with(all.get(i), "name", new JsonValue(to)));
                return all;
            });
            PlantRule rule = PlantRule.in(json, ruleKey(of, from));
            json = PlantRule.with(PlantRule.with(json, ruleKey(of, from), null), ruleKey(of, to), rule);
            return g.withSettings(json).withPlants(g.plants.renamed(of == What.GRASS, from, to));
        });
        land.nextStep();
    }

    void remove(What of, int i, String name) {
        land.nextStep();
        land.edit(land.key(), "Remove " + name, g -> {
            JsonValue json = withList(g.settings, of, all -> {
                all.remove(i);
                return all;
            });
            json = PlantRule.with(json, ruleKey(of, name), null);
            return g.withSettings(json).withPlants(of == What.OBJECTS ? g.plants
                    : g.plants.renamed(of == What.GRASS, name, null));
        });
        land.nextStep();
    }

    private void counts() {
        PlantState p = land.state().plants;
        ImGui.separatorText("On a phone");
        ImGui.text(p.trees() + " trees, " + land.objectCount() + " objects in the map");
        Vector3 at = land.under();
        if (at == null) {
            ImGui.textDisabled("Point at the ground to see what is drawn there");
            return;
        }
        int tufts = phoneTufts(at.x, at.z);
        int[] near = new int[1];
        p.near(at.x - p.width / 2f, at.z - p.depth / 2f, 60f, t -> near[0]++);
        count("Tufts near the mouse", tufts, PHONE_TUFTS);
        count("Trees near the mouse", near[0], PHONE_TREES);
    }

    private static void count(String label, int now, int most) {
        String text = label + ": " + now + " of " + most;
        if (now > most) {
            Tones.PROBLEM.push();
            ImGui.textWrapped(text);
            ImGui.popStyleColor();
        } else {
            ImGui.textWrapped(text);
        }
    }

    /** What the middle quality level draws there: two kinds, half as thick, up to 18 m away. */
    int phoneTufts(float x, float z) {
        PlantState p = land.state().plants;
        List<JsonValue> all = list(settings(), What.GRASS);
        float sum = 0f;
        for (int k = 0; k < Math.min(2, all.size()); k++) {
            String name = name(What.GRASS, all.get(k));
            float thick = all.get(k).getFloat("density", 4f) / 255f * 0.5f;
            for (int iz = Math.max(0, (int) z - 18); iz <= Math.min(p.depth - 1, z + 18); iz++) {
                for (int ix = Math.max(0, (int) x - 18); ix <= Math.min(p.width - 1, x + 18); ix++) {
                    sum += Math.hypot(ix - x, iz - z) > 18f ? 0f : p.grass(name, ix, iz) * thick;
                }
            }
        }
        return Math.round(sum);
    }
}
