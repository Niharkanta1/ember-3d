package dev.ember3d.kit.procgen;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * How a generated area's ground looks (F3-078), read from {@code themes/<id>.theme.json}:
 *
 * <pre>{@code { "roughness": 0.8, "terraceHeight": 2.5, "waterLevel": -1.0,
 *   "colours": { "low": "#9a8f78", "high": "#c9c0a8", "slope": "#8a7f6a", "cliff": "#6f675a",
 *                "path": "#b8a98a", "shore": "#a89d80" },
 *   "props": "scatter.quarry", "grass": "cover.quarry-grass", "trees": "cover.quarry-trees" }}</pre>
 *
 * Roughness scales the hills (0 flat, 1 the full noise, up to 1.5); the terrace height is the step between flat
 * shelves in metres; ground below the water level is under water. {@code props}, {@code grass} and {@code trees} are
 * read by scattering (F3-079) and cover (F3-080) and may be left out. Immutable.
 */
@PublicApi
public final class Theme {

    /** The colours of the ground, by where they show. */
    public enum Part {
        /** Low ground, at the water level and just above. */
        LOW,
        /** High ground, 8 m above the water level and higher. */
        HIGH,
        /** Slopes from 30 to 50 degrees. */
        SLOPE,
        /** Slopes steeper than 50 degrees. */
        CLIFF,
        /** Paths and the pads at gates. */
        PATH,
        /** The ground just above the water's edge. */
        SHORE
    }

    public static final float MAX_ROUGHNESS = 1.5f;
    public static final float MIN_TERRACE = 0.5f;
    public static final float MAX_TERRACE = 10f;
    public static final float MAX_WATER = 20f;

    private static final Set<String> KEYS =
            Set.of("version", "roughness", "terraceHeight", "waterLevel", "colours", "props", "grass", "trees");

    private final String id;
    private final float roughness;
    private final float terraceHeight;
    private final float waterLevel;
    private final int[] colours;
    private final Color[] linear;
    private final String props;
    private final String grass;
    private final String trees;

    /**
     * A theme made in code; colours as RGBA8888 in {@link Part} order.
     *
     * @throws IllegalArgumentException for values out of range or a colour count other than six
     */
    public Theme(String id, float roughness, float terraceHeight, float waterLevel, int[] colours, String props,
            String grass, String trees) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("A theme needs an id");
        }
        if (!(roughness >= 0f && roughness <= MAX_ROUGHNESS)) {
            throw new IllegalArgumentException("Theme '" + id + "': roughness must be 0 to " + MAX_ROUGHNESS
                    + " (was " + roughness + ")");
        }
        if (!(terraceHeight >= MIN_TERRACE && terraceHeight <= MAX_TERRACE)) {
            throw new IllegalArgumentException("Theme '" + id + "': terraceHeight must be " + MIN_TERRACE + " to "
                    + MAX_TERRACE + " m (was " + terraceHeight + ")");
        }
        if (!(Math.abs(waterLevel) <= MAX_WATER)) {
            throw new IllegalArgumentException("Theme '" + id + "': waterLevel must be -" + MAX_WATER + " to "
                    + MAX_WATER + " m (was " + waterLevel + ")");
        }
        if (colours == null || colours.length != Part.values().length) {
            throw new IllegalArgumentException("Theme '" + id + "': needs " + Part.values().length + " colours");
        }
        this.id = id;
        this.roughness = roughness;
        this.terraceHeight = terraceHeight;
        this.waterLevel = waterLevel;
        this.colours = colours.clone();
        this.linear = new Color[colours.length];
        for (int i = 0; i < linear.length; i++) {
            Color c = new Color(colours[i]);
            linear[i] = new Color(linear(c.r), linear(c.g), linear(c.b), 1f);
        }
        this.props = props;
        this.grass = grass;
        this.trees = trees;
    }

    /**
     * Reads a theme; {@code source} names the file in messages.
     *
     * @throws ProcgenException listing every problem with its field
     */
    public static Theme parse(String id, JsonValue json, String source) {
        List<String> problems = new ArrayList<>();
        if (json == null || !json.isObject()) {
            throw new ProcgenException("Theme '" + id + "' is invalid", List.of(source + ": not a JSON object"));
        }
        for (JsonValue v = json.child; v != null; v = v.next) {
            if (!KEYS.contains(v.name)) {
                problems.add(source + ": unknown key \"" + v.name + "\"");
            }
        }
        float roughness = number(json, "roughness", 0f, MAX_ROUGHNESS, source, problems);
        float terrace = number(json, "terraceHeight", MIN_TERRACE, MAX_TERRACE, source, problems);
        float water = number(json, "waterLevel", -MAX_WATER, MAX_WATER, source, problems);
        int[] colours = new int[Part.values().length];
        JsonValue c = json.get("colours");
        if (c == null || !c.isObject()) {
            problems.add(source + ": \"colours\" must be an object with " + names());
        } else {
            for (JsonValue v = c.child; v != null; v = v.next) {
                if (part(v.name) == null) {
                    problems.add(source + ": colours: unknown colour \"" + v.name + "\" (known: " + names() + ")");
                }
            }
            for (Part p : Part.values()) {
                String name = p.name().toLowerCase(java.util.Locale.ROOT);
                JsonValue v = c.get(name);
                Integer rgba = v != null && v.isString() ? colour(v.asString()) : null;
                if (rgba == null) {
                    problems.add(source + ": colours." + name + " must be \"#rrggbb\" (was "
                            + (v == null ? "missing" : v.isString() ? "\"" + v.asString() + "\"" : v.toString())
                            + ")");
                } else {
                    colours[p.ordinal()] = rgba;
                }
            }
        }
        String props = text(json, "props", source, problems);
        String grass = text(json, "grass", source, problems);
        String trees = text(json, "trees", source, problems);
        if (!problems.isEmpty()) {
            throw new ProcgenException("Theme '" + id + "' is invalid", problems);
        }
        return new Theme(id, roughness, terrace, water, colours, props, grass, trees);
    }

    public String id() {
        return id;
    }

    public float roughness() {
        return roughness;
    }

    /** The step between flat shelves, in metres. */
    public float terraceHeight() {
        return terraceHeight;
    }

    /** Ground below this height (metres) is under water. */
    public float waterLevel() {
        return waterLevel;
    }

    /** The colour of that part as RGBA8888. */
    public int colour(Part part) {
        return colours[part.ordinal()];
    }

    /** Writes the colour of that part to {@code out} and returns it. */
    public Color colour(Part part, Color out) {
        return out.set(colours[part.ordinal()]);
    }

    /** As {@link #colour(Part, Color)}, as linear light: what vertex colours are in the shaders. */
    Color linearColour(Part part, Color out) {
        return out.set(linear[part.ordinal()]);
    }

    /** A screen colour's part as linear light, the same on every device; the shaders turn it back. */
    private static float linear(float screen) {
        return (float) StrictMath.pow(screen, 2.2);
    }

    /** The scatter set for F3-079, or null. */
    public String props() {
        return props;
    }

    /** The grass cover for F3-080, or null. */
    public String grass() {
        return grass;
    }

    /** The tree cover for F3-080, or null. */
    public String trees() {
        return trees;
    }

    @Override
    public String toString() {
        return "Theme[" + id + "]";
    }

    private static Part part(String name) {
        for (Part p : Part.values()) {
            if (p.name().equalsIgnoreCase(name)) {
                return p;
            }
        }
        return null;
    }

    private static String names() {
        List<String> names = new ArrayList<>();
        for (Part p : Part.values()) {
            names.add(p.name().toLowerCase(java.util.Locale.ROOT));
        }
        return String.join(", ", names);
    }

    /** "#rrggbb" as RGBA8888 with alpha 255, or null. */
    static Integer colour(String text) {
        if (text.length() != 7 || text.charAt(0) != '#') {
            return null;
        }
        try {
            return (Integer.parseUnsignedInt(text.substring(1), 16) << 8) | 0xff;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static float number(JsonValue json, String key, float min, float max, String source,
            List<String> problems) {
        JsonValue v = json.get(key);
        if (v == null || !v.isNumber()) {
            problems.add(source + ": \"" + key + "\" must be a number from " + min + " to " + max);
            return min;
        }
        float f = v.asFloat();
        if (!(f >= min && f <= max)) {
            problems.add(source + ": \"" + key + "\" must be " + min + " to " + max + " (was " + f + ")");
            return min;
        }
        return f;
    }

    private static String text(JsonValue json, String key, String source, List<String> problems) {
        JsonValue v = json.get(key);
        if (v == null) {
            return null;
        }
        if (!v.isString() || v.asString().isBlank()) {
            problems.add(source + ": \"" + key + "\" must be an asset ID");
            return null;
        }
        return v.asString();
    }
}
