package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.util.Arrays;
import java.util.List;

/**
 * Which layer a place gets by its height, slope and water (F3-115). The first layer lies everywhere; each further one
 * with a rule covers those before it where the rule fits. Kept in the terrain's settings, for the editor only.
 */
final class LayerRules {

    static final String KEY = "rules";

    /**
     * Where one layer goes.
     *
     * @param noise 0 to 1, how ragged its borders are
     * @param water metres from water up to which it goes, 0 for anywhere
     */
    record Rule(float low, float high, float flat, float steep, float noise, float water) {

        static final Rule ALL = new Rule(-1000f, 1000f, 0f, 90f, 0.3f, 0f);

        static Rule of(JsonValue v) {
            JsonValue h = v.get("height");
            JsonValue s = v.get("slope");
            return new Rule(h == null ? ALL.low : h.getFloat(0), h == null ? ALL.high : h.getFloat(1),
                    s == null ? ALL.flat : s.getFloat(0), s == null ? ALL.steep : s.getFloat(1),
                    v.getFloat("noise", 0f), v.getFloat("water", 0f));
        }

        JsonValue json() {
            JsonValue out = new JsonValue(JsonValue.ValueType.object);
            if (low != ALL.low || high != ALL.high) {
                out.addChild("height", TerrainPath.place(low, high));
            }
            if (flat != ALL.flat || steep != ALL.steep) {
                out.addChild("slope", TerrainPath.place(flat, steep));
            }
            out.addChild("noise", new JsonValue(Math.round(noise * 100f) / 100f));
            if (water > 0f) {
                out.addChild("water", new JsonValue(water));
            }
            return out;
        }
    }

    /** Whether there is water at a sample. */
    interface Wet {
        boolean at(int x, int z);
    }

    private final TerrainState ground;
    private final Rule[] rules = new Rule[LayerPaint.LAYERS];
    private float[] toWater;

    LayerRules(TerrainState ground, Wet wet) {
        this.ground = ground;
        boolean near = false;
        List<String> names = TerrainPath.layers(ground.settings);
        for (int i = 0; i < Math.min(rules.length, names.size()); i++) {
            JsonValue its = rule(ground.settings, names.get(i));
            rules[i] = its == null ? null : Rule.of(its);
            near |= rules[i] != null && rules[i].water > 0f;
        }
        if (near) {
            toWater = distances(ground, wet);
        }
    }

    /** What the settings say about a layer, or null. */
    static JsonValue rule(JsonValue settings, String layer) {
        JsonValue its = settings.get(TerrainDocument.EDITOR);
        its = its == null ? null : its.get(KEY);
        return its == null ? null : MapDocument.value(its, layer);
    }

    /** Settings with another rule for a layer; null takes it away. */
    static JsonValue with(JsonValue settings, String layer, Rule rule) {
        JsonValue out = PrefabDocument.copy(settings);
        JsonValue editor = out.get(TerrainDocument.EDITOR);
        if (editor == null) {
            editor = new JsonValue(JsonValue.ValueType.object);
            out.addChild(TerrainDocument.EDITOR, editor);
        }
        JsonValue all = editor.get(KEY);
        if (all == null) {
            all = new JsonValue(JsonValue.ValueType.object);
            editor.addChild(KEY, all);
        }
        JsonValue old = MapDocument.value(all, layer);
        if (old != null) {
            old.remove();
        }
        if (rule != null) {
            all.addChild(layer, rule.json());
        }
        return out;
    }

    /** Metres to the next water of every sample, near enough: along rows, columns and diagonals. */
    static float[] distances(TerrainState ground, Wet wet) {
        int side = ground.cellsX + 1;
        int deep = ground.cellsZ + 1;
        float[] out = new float[side * deep];
        for (int i = 0; i < out.length; i++) {
            out[i] = wet.at(i % side, i / side) ? 0f : 1e6f;
        }
        float s = ground.spacing;
        for (int pass = 0; pass < 2; pass++) {
            int by = pass == 0 ? -1 : 1;
            for (int k = 0; k < out.length; k++) {
                int i = pass == 0 ? k : out.length - 1 - k;
                int x = i % side;
                int z = i / side;
                boolean row = z + by >= 0 && z + by < deep;
                if (x + by >= 0 && x + by < side) {
                    out[i] = Math.min(out[i], out[i + by] + s);
                }
                if (row) {
                    out[i] = Math.min(out[i], out[i + by * side] + s);
                    if (x > 0) {
                        out[i] = Math.min(out[i], out[i + by * side - 1] + s * 1.414f);
                    }
                    if (x < side - 1) {
                        out[i] = Math.min(out[i], out[i + by * side + 1] + s * 1.414f);
                    }
                }
            }
        }
        return out;
    }

    /** The shares of the layers at a sample; they come to one. */
    void at(int x, int z, float[] out) {
        Arrays.fill(out, 0f);
        out[0] = 1f;
        float s = ground.spacing;
        float h = ground.height(x, z);
        float slope = -1f;
        for (int i = 1; i < rules.length; i++) {
            Rule r = rules[i];
            if (r == null) {
                continue;
            }
            if (slope < 0f) {
                slope = ground.slope(x * s, z * s);
            }
            float bump = r.noise <= 0f ? 0f : r.noise * Bumps.at(x * s / 9f, z * s / 9f, 40 + i, 3);
            float k = band(h + bump * 6f, r.low, r.high, 0.5f) * band(slope + bump * 12f,
                    r.flat <= 0f ? -100f : r.flat, r.steep >= 90f ? 200f : r.steep, 2f);
            if (r.water > 0f) {
                k *= band(toWater[z * (ground.cellsX + 1) + x] + bump * r.water, -10f, r.water, s * 0.5f);
            }
            for (int l = 0; l < out.length; l++) {
                out[l] = out[l] * (1f - k) + (l == i ? k : 0f);
            }
        }
    }

    /** 1 between two borders, 0 outside, easing over a width at each. */
    private static float band(float value, float low, float high, float ease) {
        return Math.max(0f, Math.min(1f, (value - low) / (2f * ease) + 0.5f))
                * Math.max(0f, Math.min(1f, (high - value) / (2f * ease) + 0.5f));
    }

    /** All of the ground painted. */
    TerrainState fill() {
        TerrainState.Painter out = ground.paint();
        float[] w = new float[LayerPaint.LAYERS];
        for (int z = 0; z <= ground.cellsZ; z++) {
            for (int x = 0; x <= ground.cellsX; x++) {
                at(x, z, w);
                out.weights(x, z, w);
            }
        }
        return out.done();
    }
}
