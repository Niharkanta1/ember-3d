package dev.ember3d.terrain;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** What a {@code .terrain.json} says beside the numbers: the file of those, the layers and how they are drawn. */
final class TerrainStyle {

    static final int VERSION = 1;

    /** One of up to four, by the number of its weight. */
    static final class Layer {
        String name;
        String color = "#ffffff";
        String texture;
        float metres = 4f;
        String nav = "walk";
        String step;
        private Color ground;

        /** Its colour in linear light. */
        Color ground() {
            if (ground == null) {
                Color c = Color.valueOf(color);
                ground = new Color((float) Math.pow(c.r, 2.2), (float) Math.pow(c.g, 2.2), (float) Math.pow(c.b, 2.2),
                        1f);
            }
            return ground;
        }
    }

    /** Up to {@link #WATERS}. Places are metres from the terrain's middle, heights those of the terrain. */
    static final class Water {
        float height;
        String material;
        float fromX;
        float fromZ;
        /** x and z of each corner of its outline; null for a lake, which finds its shore from {@link #fromX}. */
        float[] shape;
        String nav = "water";
        float deep = 0.9f;
    }

    /** One of up to {@link #GRASSES} (F3-116). */
    static final class Grass {
        String name;
        String model;
        String material;
        String color = "#6f9a44";
        float height = 0.4f;
        float density = 4f;
        float small = 0.8f;
        float large = 1.2f;
        float sway = 1f;
        float slope = 45f;
        boolean wet;
        int[] tints = {0, 1, 2, 3, 4, 5, 6, 7};
    }

    /** One of up to {@link #TREES} (F3-116). */
    static final class Tree {
        String name;
        String model;
        String far;
        float farFrom = 50f;
        String material;
        float trunk = 0.25f;
        float height = 3f;
        float sink = 0.05f;
    }

    static final int WATERS = 16;
    static final int GRASSES = 8;
    static final int TREES = 16;
    private static final Set<String> KEYS = Set.of("version", "like", "data", "look", "bands", "layers", "steep",
            "paths", "waters", "plants", "grass", "trees", "editor");
    private static final Set<String> WATER_KEYS = Set.of("height", "material", "from", "shape", "nav", "deep");
    private static final Set<String> LAYER_KEYS = Set.of("name", "color", "texture", "metres", "nav", "step");
    private static final Set<String> GRASS_KEYS = Set.of("name", "model", "material", "color", "height", "density",
            "size", "sway", "slope", "wet", "tints");
    /** {@code size} and {@code spacing} are for the editor, which puts the trees. */
    private static final Set<String> TREE_KEYS = Set.of("name", "model", "far", "farFrom", "material", "trunk",
            "height",
            "sink", "size", "spacing");
    private static final Set<String> STEEP_KEYS = Set.of("layer", "from", "to");

    /** The asset with the numbers, of type {@code binary}. */
    String data;
    boolean pbr;
    float bands = 3f;
    final List<Layer> layers = new ArrayList<>();
    final List<Water> waters = new ArrayList<>();
    /** The asset with the plants, of type {@code binary}; null for none. */
    String plants;
    final List<Grass> grass = new ArrayList<>();
    /** The settings of grass and trees as text, to see whether others are different. */
    String growing;
    final List<Tree> trees = new ArrayList<>();
    /** The layer steep places take, or -1. */
    int steep = -1;
    float steepFrom = 35f;
    float steepTo = 45f;

    private final String where;
    private final List<String> problems;

    private TerrainStyle(String where, List<String> problems) {
        this.where = where;
        this.problems = problems;
    }

    /** Null, with the reason added, if it is no such file; what is wrong inside is reported and left as it would be. */
    static TerrainStyle read(Assets assets, String id, JsonValue json, List<String> problems) {
        if (json == null) {
            if (!"json".equals(assets.type(id)) || !assets.isLoaded(id)) {
                problems.add("'" + id + "' is no loaded terrain (type \"json\" in the manifest)");
                return null;
            }
            json = assets.get(id, JsonValue.class);
        }
        JsonValue version = json.isObject() ? get(json, "version") : null;
        if (version == null || !version.isLong() || version.asLong() != VERSION) {
            problems.add(id + ": a terrain needs \"version\": " + VERSION);
            return null;
        }
        TerrainStyle out = new TerrainStyle(id, problems);
        JsonValue like = get(json, "like");
        out.read(assets, like == null ? json : out.like(assets, like, json));
        return out;
    }

    /** The settings another terrain has, with those given here in their place (F3-183). */
    private JsonValue like(Assets assets, JsonValue like, JsonValue json) {
        String other = like.isString() ? like.asString() : null;
        if (other == null || !"json".equals(assets.type(other)) || !assets.isLoaded(other)) {
            problem("", "\"like\" must name another loaded terrain (was " + like + ")");
            return json;
        }
        JsonValue base = assets.get(other, JsonValue.class);
        if (get(base, "like") != null) {
            problem("", "'" + other + "' is itself like another; name that one");
            return json;
        }
        JsonValue out = copy(json);
        for (JsonValue v = base.child; v != null; v = v.next) {
            if (get(json, v.name) == null) {
                out.addChild(v.name, copy(v));
            }
        }
        return out;
    }

    private static JsonValue copy(JsonValue v) {
        JsonValue out = new JsonValue(v.type());
        if (v.isString()) {
            out.set(v.asString());
        } else if (v.isLong()) {
            out.set(v.asLong(), v.asString());
        } else if (v.isDouble()) {
            out.set(v.asDouble(), v.asString());
        } else if (v.isBoolean()) {
            out.set(v.asBoolean());
        }
        for (JsonValue c = v.child; c != null; c = c.next) {
            if (v.isObject()) {
                out.addChild(c.name, copy(c));
            } else {
                out.addChild(copy(c));
            }
        }
        return out;
    }

    private void read(Assets assets, JsonValue json) {
        known(json, KEYS, "");
        data = text(json, "data", null, "");
        if (data == null) {
            problem("", "\"data\" is needed: the ID of the .terrain file, of type \"binary\"");
        }
        String look = text(json, "look", "toon", "");
        pbr = look.equals("pbr");
        if (!pbr && !look.equals("toon")) {
            problem("", "\"look\" must be toon or pbr (was \"" + look + "\")");
        }
        bands = number(json, "bands", bands, 1f, 32f, "");
        JsonValue list = get(json, "layers");
        if (list != null && !list.isArray()) {
            problem("", "\"layers\" must be a list");
            list = null;
        }
        for (JsonValue v = list == null ? null : list.child; v != null; v = v.next) {
            String at = ", layer " + (layers.size() + 1);
            if (layers.size() == TerrainData.LAYERS) {
                problem("", "a terrain has up to " + TerrainData.LAYERS + " layers; the others are left out");
                break;
            }
            layers.add(layer(assets, v, at));
        }
        if (layers.isEmpty()) {
            Layer ground = new Layer();
            ground.name = "ground";
            ground.color = "#7a9a58";
            layers.add(ground);
        }
        JsonValue paths = get(json, "paths");   // for the editor: the samples have them already
        if (paths != null && !paths.isArray()) {
            problem("", "\"paths\" must be a list");
        }
        list = get(json, "waters");
        if (list != null && !list.isArray()) {
            problem("", "\"waters\" must be a list");
            list = null;
        }
        for (JsonValue v = list == null ? null : list.child; v != null; v = v.next) {
            if (waters.size() == WATERS) {
                problem("", "a terrain has up to " + WATERS + " waters; the others are left out");
                break;
            }
            Water water = water(assets, v, ", water " + (waters.size() + 1));
            if (water != null) {
                waters.add(water);
            }
        }
        plants = text(json, "plants", null, "");
        growing = get(json, "grass") + "/" + get(json, "trees");
        list = kinds(json, "grass");
        for (JsonValue v = list == null ? null : list.child; v != null; v = v.next) {
            if (grass.size() == GRASSES) {
                problem("", "a terrain has up to " + GRASSES + " kinds of grass; the others are left out");
                break;
            }
            grass.add(grass(assets, v, ", grass " + (grass.size() + 1)));
        }
        list = kinds(json, "trees");
        for (JsonValue v = list == null ? null : list.child; v != null; v = v.next) {
            if (trees.size() == TREES) {
                problem("", "a terrain has up to " + TREES + " kinds of trees; the others are left out");
                break;
            }
            Tree tree = tree(assets, v, ", trees " + (trees.size() + 1));
            if (tree != null) {
                trees.add(tree);
            }
        }
        JsonValue s = get(json, "steep");
        if (s != null) {
            known(s, STEEP_KEYS, ", steep");
            String name = text(s, "layer", null, ", steep");
            steep = find(name);
            if (steep < 0) {
                problem(", steep", "\"layer\" must name one of the layers (was \"" + name + "\")");
            }
            steepFrom = number(s, "from", steepFrom, 0f, 90f, ", steep");
            steepTo = Math.max(steepFrom + 1f, number(s, "to", Math.max(steepTo, steepFrom + 5f), 0f, 95f, ", steep"));
        }
    }

    private Layer layer(Assets assets, JsonValue v, String at) {
        Layer out = new Layer();
        known(v, LAYER_KEYS, at);
        out.name = text(v, "name", "layer " + (layers.size() + 1), at);
        if (find(out.name) >= 0) {
            problem(at, "another layer is called \"" + out.name + "\"");
        }
        out.color = text(v, "color", out.color, at);
        if (!out.color.matches("#[0-9a-fA-F]{6}")) {
            problem(at, "\"color\" must be \"#rrggbb\" (was \"" + out.color + "\")");
            out.color = "#ffffff";
        }
        out.texture = text(v, "texture", null, at);
        if (out.texture != null && (!"texture".equals(assets.type(out.texture)) || !assets.isLoaded(out.texture))) {
            problem(at, "'" + out.texture + "' is no loaded texture");
            out.texture = null;
        }
        out.metres = number(v, "metres", out.metres, 0.1f, 1000f, at);
        out.nav = text(v, "nav", out.nav, at);
        out.step = text(v, "step", null, at);
        return out;
    }

    /** Null, with the reason added, if it has no place. */
    private Water water(Assets assets, JsonValue v, String at) {
        Water out = new Water();
        known(v, WATER_KEYS, at);
        out.height = number(v, "height", 0f, -10_000f, 10_000f, at);
        out.material = text(v, "material", null, at);
        if (out.material != null && !"material".equals(assets.type(out.material))) {
            problem(at, "'" + out.material + "' is no material");
            out.material = null;
        }
        out.nav = text(v, "nav", out.nav, at);
        out.deep = number(v, "deep", out.deep, 0f, 10_000f, at);
        JsonValue shape = get(v, "shape");
        JsonValue from = get(v, "from");
        if (shape != null && shape.isArray() && shape.size >= 3) {
            out.shape = new float[shape.size * 2];
            int i = 0;
            for (JsonValue p = shape.child; p != null; p = p.next) {
                if (!isPlace(p)) {
                    problem(at, "\"shape\" must be a list of places [x, z]");
                    return null;
                }
                out.shape[i++] = p.getFloat(0);
                out.shape[i++] = p.getFloat(1);
            }
        } else if (isPlace(from)) {
            out.fromX = from.getFloat(0);
            out.fromZ = from.getFloat(1);
        } else {
            problem(at, "it needs \"from\": [x, z], or a \"shape\" of three places or more");
            return null;
        }
        return out;
    }

    private JsonValue kinds(JsonValue json, String key) {
        JsonValue list = get(json, key);
        if (list != null && !list.isArray()) {
            problem("", "\"" + key + "\" must be a list");
            return null;
        }
        return list;
    }

    private Grass grass(Assets assets, JsonValue v, String at) {
        Grass out = new Grass();
        known(v, GRASS_KEYS, at);
        out.name = text(v, "name", "grass " + (grass.size() + 1), at);
        if (grass.stream().anyMatch(g -> g.name.equals(out.name))) {
            problem(at, "another kind is called \"" + out.name + "\"");
        }
        out.model = asset(assets, v, "model", at);
        out.material = asset(assets, v, "material", at);
        out.color = text(v, "color", out.color, at);
        if (!out.color.matches("#[0-9a-fA-F]{6}")) {
            problem(at, "\"color\" must be \"#rrggbb\" (was \"" + out.color + "\")");
            out.color = "#6f9a44";
        }
        out.height = number(v, "height", out.height, 0.02f, 5f, at);
        out.density = number(v, "density", out.density, 0.05f, 32f, at);
        out.sway = number(v, "sway", out.sway, 0f, 1f, at);
        out.slope = number(v, "slope", out.slope, 0f, 90f, at);
        JsonValue wet = get(v, "wet");
        out.wet = wet != null && wet.isBoolean() && wet.asBoolean();
        JsonValue size = get(v, "size");
        if (isPlace(size) && size.getFloat(0) >= 0.5f && size.getFloat(1) >= size.getFloat(0)
                && size.getFloat(1) <= 1.5f) {
            out.small = size.getFloat(0);
            out.large = size.getFloat(1);
        } else if (size != null) {
            problem(at, "\"size\" must be [smallest, largest], from 0.5 to 1.5");
        }
        JsonValue tints = get(v, "tints");
        if (tints != null) {
            boolean good = tints.isArray() && tints.size > 0;
            for (JsonValue t = tints.child; good && t != null; t = t.next) {
                good = t.isNumber() && t.asInt() >= 0 && t.asInt() < 8;
            }
            if (good) {
                out.tints = tints.asIntArray();
            } else {
                problem(at, "\"tints\" must be a list of numbers from 0 to 7");
            }
        }
        return out;
    }

    /** Null, with the reason added, if it has no model. */
    private Tree tree(Assets assets, JsonValue v, String at) {
        Tree out = new Tree();
        known(v, TREE_KEYS, at);
        out.name = text(v, "name", "tree " + (trees.size() + 1), at);
        if (trees.stream().anyMatch(t -> t.name.equals(out.name))) {
            problem(at, "another kind is called \"" + out.name + "\"");
        }
        out.model = asset(assets, v, "model", at);
        if (out.model == null) {
            problem(at, "\"" + out.name + "\" needs a \"model\"");
            return null;
        }
        out.far = asset(assets, v, "far", at);
        out.farFrom = number(v, "farFrom", out.farFrom, 1f, 10_000f, at);
        out.material = asset(assets, v, "material", at);
        out.trunk = number(v, "trunk", out.trunk, 0f, 20f, at);
        out.height = number(v, "height", out.height, 0.1f, 100f, at);
        out.sink = number(v, "sink", out.sink, 0f, 10f, at);
        return out;
    }

    /** The ID of a model or material, or null. */
    private String asset(Assets assets, JsonValue v, String key, String at) {
        String id = text(v, key, null, at);
        String type = key.equals("material") ? key : "model";
        if (id != null && !type.equals(assets.type(id))) {
            problem(at, "'" + id + "' is no " + type);
            return null;
        }
        return id;
    }

    private static boolean isPlace(JsonValue v) {
        return v != null && v.isArray() && v.size == 2 && v.get(0).isNumber() && v.get(1).isNumber();
    }

    /** What a water without a material of its own is drawn with. */
    static JsonValue waterMaterial() {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("version", new JsonValue(1));
        out.addChild("shader", new JsonValue("ember.water"));
        out.addChild("blend", new JsonValue("alpha"));
        out.addChild("depthWrite", new JsonValue(false));
        out.addChild("queue", new JsonValue(1));
        return out;
    }

    int find(String name) {
        for (int i = 0; i < layers.size(); i++) {
            if (layers.get(i).name.equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * The material that draws it, as a {@code .material.json} would say it.
     *
     * @param lines metres between lines of equal height, 0 for none
     * @param tooSteep degrees from which the ground is marked, 0 for none
     */
    JsonValue material(float lines, float tooSteep) {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild("version", new JsonValue(1));
        out.addChild("shader", new JsonValue(pbr ? "ember.terrain_pbr" : "ember.terrain"));
        JsonValue params = new JsonValue(JsonValue.ValueType.object);
        float[] metres = {4f, 4f, 4f, 4f};
        for (int i = 0; i < layers.size(); i++) {
            Layer layer = layers.get(i);
            params.addChild("color" + i, new JsonValue(layer.color));
            if (layer.texture != null) {
                params.addChild("layer" + i, new JsonValue(layer.texture));
            }
            metres[i] = layer.metres;
        }
        params.addChild("metres", list(metres));
        if (steep >= 0) {
            params.addChild("steep", list(steep + 1f, 1f - cos(steepFrom), 1f - cos(steepTo), 0f));
        }
        if (lines > 0f || tooSteep > 0f) {
            params.addChild("guides", list(lines, tooSteep > 0f ? 1f - cos(tooSteep) : 0f, 0f, 0f));
        }
        if (!pbr) {
            params.addChild("bands", new JsonValue(bands));
        }
        out.addChild("params", params);
        return out;
    }

    private static float cos(float degrees) {
        return (float) Math.cos(Math.toRadians(degrees));
    }

    private static JsonValue list(float... numbers) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        for (float number : numbers) {
            out.addChild(new JsonValue(number));
        }
        return out;
    }

    private void problem(String at, String text) {
        problems.add(where + at + ": " + text);
    }

    /** {@code JsonValue.get} ignores case. */
    private static JsonValue get(JsonValue json, String key) {
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (key.equals(v.name)) {
                return v;
            }
        }
        return null;
    }

    private void known(JsonValue json, Set<String> keys, String at) {
        if (!json.isObject()) {
            problem(at, "must be an object ({ ... })");
            return;
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!keys.contains(v.name)) {
                problem(at, "unknown key \"" + v.name + "\"");
            }
        }
    }

    private String text(JsonValue json, String key, String fallback, String at) {
        JsonValue v = get(json, key);
        if (v == null) {
            return fallback;
        }
        if (!v.isString() || v.asString().isBlank()) {
            problem(at, "\"" + key + "\" must be text");
            return fallback;
        }
        return v.asString();
    }

    private float number(JsonValue json, String key, float fallback, float least, float most, String at) {
        JsonValue v = get(json, key);
        if (v == null) {
            return fallback;
        }
        if (!v.isNumber() || !(v.asFloat() >= least) || !(v.asFloat() <= most)) {
            problem(at, "\"" + key + "\" must be a number from " + least + " to " + most);
            return fallback;
        }
        return v.asFloat();
    }
}
