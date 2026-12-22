package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a kind of grass, tree or object may be put (F3-116). Kept in the terrain's settings, for the editor only.
 *
 * @param layers the names of the layers it may be on; empty for all
 * @param waterFrom metres from water at least; {@code waterTo} at most, {@link #FAR} for any
 * @param paths metres from a path's edge at least
 * @param patches 0 everywhere, 1 only in a few places
 * @param anywhere also under water, on paths and in buildings
 */
record PlantRule(List<String> layers, float low, float high, float flat, float steep, float waterFrom, float waterTo,
        float paths, float patches, boolean anywhere) {

    static final String KEY = "plants";
    static final float FAR = 1000f;
    static final PlantRule ALL = new PlantRule(List.of(), -1000f, 1000f, 0f, 40f, 0f, FAR, 0.3f, 0f, false);

    static PlantRule of(JsonValue v) {
        if (v == null) {
            return ALL;
        }
        List<String> layers = new ArrayList<>();
        JsonValue its = v.get("layers");
        for (JsonValue l = its == null ? null : its.child; l != null; l = l.next) {
            layers.add(l.asString());
        }
        return new PlantRule(List.copyOf(layers), part(v, "height", 0, ALL.low), part(v, "height", 1, ALL.high),
                part(v, "slope", 0, ALL.flat), part(v, "slope", 1, ALL.steep), part(v, "water", 0, 0f),
                part(v, "water", 1, FAR), v.getFloat("paths", ALL.paths), v.getFloat("patches", 0f),
                v.getBoolean("anywhere", false));
    }

    private static float part(JsonValue v, String key, int at, float fallback) {
        JsonValue its = v.get(key);
        return its == null || its.size != 2 ? fallback : its.getFloat(at);
    }

    JsonValue json() {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        if (!layers.isEmpty()) {
            JsonValue all = new JsonValue(JsonValue.ValueType.array);
            layers.forEach(l -> all.addChild(new JsonValue(l)));
            out.addChild("layers", all);
        }
        if (low != ALL.low || high != ALL.high) {
            out.addChild("height", TerrainPath.place(low, high));
        }
        if (flat != ALL.flat || steep != ALL.steep) {
            out.addChild("slope", TerrainPath.place(flat, steep));
        }
        if (waterFrom > 0f || waterTo < FAR) {
            out.addChild("water", TerrainPath.place(waterFrom, waterTo));
        }
        if (paths != ALL.paths) {
            out.addChild("paths", new JsonValue(paths));
        }
        if (patches > 0f) {
            out.addChild("patches", new JsonValue(Math.round(patches * 100f) / 100f));
        }
        if (anywhere) {
            out.addChild("anywhere", new JsonValue(true));
        }
        return out;
    }

    /** What the settings say about a kind. @param key such as {@code trees oak} */
    static PlantRule in(JsonValue settings, String key) {
        JsonValue its = settings.get(TerrainDocument.EDITOR);
        its = its == null ? null : its.get(KEY);
        return of(its == null ? null : MapDocument.value(its, key));
    }

    /** Settings with another rule for a kind; null takes it away. */
    static JsonValue with(JsonValue settings, String key, PlantRule rule) {
        return EnvironmentDocument.with(settings, TerrainDocument.EDITOR + "." + KEY, key,
                rule == null ? null : rule.json());
    }

    /** The settings after a layer got another name. */
    static JsonValue renamedLayer(JsonValue settings, String from, String to) {
        JsonValue its = settings.get(TerrainDocument.EDITOR);
        its = its == null ? null : its.get(KEY);
        JsonValue out = settings;
        for (JsonValue v = its == null ? null : its.child; v != null; v = v.next) {
            PlantRule r = of(v);
            if (r.layers.contains(from)) {
                List<String> layers = new ArrayList<>(r.layers);
                layers.remove(from);
                if (to != null) {
                    layers.add(to);
                }
                out = with(out, v.name, r.withLayers(layers));
            }
        }
        return out;
    }

    PlantRule withLayers(List<String> layers) {
        return new PlantRule(List.copyOf(layers), low, high, flat, steep, waterFrom, waterTo, paths, patches, anywhere);
    }
}
