package dev.ember3d.render.internal;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.ShaderFiles;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import java.util.List;

/**
 * An environment file, {@code *.env.json} (F3-072). Colours are linear here; the file has them as they look on the
 * screen. A part that the file leaves out is null.
 */
final class EnvironmentFile {

    static final int VERSION = 1;
    /** The gamma models are drawn with ({@code ember/output.glsl}). */
    static final float GAMMA = 2.2f;

    /** The sky; with a picture the three colours are null. */
    record Sky(float[] top, float[] horizon, float[] ground, String picture, float turn, float sunSize,
            float sunGlow) {
    }

    /** The sun; {@code direction} is the way its light falls. */
    record Sun(float[] direction, float[] color, float intensity) {
    }

    record Ambient(float[] sky, float[] ground, float intensity) {
    }

    /** The fog; a null colour is the sky's. {@code low} may be null. */
    record Fog(float[] color, float start, float end, Low low) {
    }

    /** Fog that lies below a height (F3-073); a null colour is the fog's. */
    record Low(float top, float bottom, float amount, float[] color) {
    }

    /** Shadows (F3-073); a distance of 0 leaves {@code Lighting.shadowDistance}. */
    record Shadows(int softness, float distance, float strength) {
    }

    record Grade(float exposure, float contrast, float saturation, float[] tint) {
    }

    final Sky sky;
    final Sun sun;
    final Ambient ambient;
    final Fog fog;
    final Grade grade;
    final Shadows shadows;

    private EnvironmentFile(Sky sky, Sun sun, Ambient ambient, Fog fog, Grade grade, Shadows shadows) {
        this.sky = sky;
        this.sun = sun;
        this.ambient = ambient;
        this.fog = fog;
        this.grade = grade;
        this.shadows = shadows;
    }

    /** Reads a file; null when it has problems, which are all added to {@code problems}. */
    static EnvironmentFile read(JsonValue root, List<String> problems) {
        int before = problems.size();
        if (root == null || !root.isObject()) {
            problems.add("must be an object ({ \"version\": 1, ... })");
            return null;
        }
        JsonValue version = null;
        Part sky = null;
        Part sun = null;
        Part ambient = null;
        Part fog = null;
        Part grade = null;
        Part shadows = null;
        for (JsonValue v = root.child; v != null; v = v.next) {
            switch (v.name) {
                case "version" -> version = v;
                case "sky" -> sky = new Part(v, problems,
                        "top", "horizon", "ground", "picture", "turn", "sunSize", "sunGlow");
                case "sun" -> sun = new Part(v, problems, "yaw", "pitch", "color", "intensity");
                case "ambient" -> ambient = new Part(v, problems, "sky", "ground", "intensity");
                case "fog" -> fog = new Part(v, problems, "color", "start", "end", "low");
                case "grade" -> grade = new Part(v, problems, "exposure", "contrast", "saturation", "tint");
                case "shadows" -> shadows = new Part(v, problems, "softness", "distance", "strength");
                default -> problems.add("unknown key \"" + v.name
                        + "\" (known: version, sky, sun, ambient, fog, grade, shadows)");
            }
        }
        if (version == null || !version.isLong()) {
            problems.add("\"version\" is required (a whole number; current is " + VERSION + ")");
        } else if (version.asLong() != VERSION) {
            problems.add("version " + version.asLong() + " is not supported (current is " + VERSION + ")");
        }
        EnvironmentFile file = new EnvironmentFile(
                sky == null ? null : sky(sky),
                sun == null ? null : sun(sun),
                ambient == null ? null : ambient(ambient),
                fog == null ? null : fog(fog, sky != null),
                grade == null ? null : new Grade(grade.number("exposure", 1f, 0f, 100f),
                        grade.number("contrast", 1f, 0f, 100f), grade.number("saturation", 1f, 0f, 100f),
                        grade.color("tint", false)),
                shadows == null ? null : shadows(shadows));
        return problems.size() > before ? null : file;
    }

    private static Sky sky(Part p) {
        float sunSize = p.number("sunSize", 0f, 0f, 90f);
        float sunGlow = p.number("sunGlow", 0f, 0f, 100f);
        JsonValue picture = p.value("picture");
        if (picture != null) {
            if (!picture.isString() || picture.asString().isBlank()) {
                p.problem("\"picture\" must be the asset ID of a texture");
            }
            if (p.value("top") != null || p.value("horizon") != null || p.value("ground") != null) {
                p.problem("has both \"picture\" and colours; use one");
            }
            return new Sky(null, null, null, picture.isString() ? picture.asString() : null,
                    p.number("turn", 0f, -360f, 360f), sunSize, sunGlow);
        }
        if (p.value("turn") != null) {
            p.problem("\"turn\" is only used with \"picture\"");
        }
        float[] horizon = p.color("horizon", true);
        float[] ground = p.color("ground", false);
        return new Sky(p.color("top", true), horizon, p.value("ground") == null ? horizon : ground, null, 0f, sunSize,
                sunGlow);
    }

    private static Sun sun(Part p) {
        p.required("yaw");
        p.required("pitch");
        return new Sun(falling(p.number("yaw", 0f, -360f, 360f), p.number("pitch", 45f, -90f, 90f)),
                p.color("color", false), p.number("intensity", SceneLights.SUN_INTENSITY, 0f, 1000f));
    }

    private static Ambient ambient(Part p) {
        float[] sky = p.color("sky", true);
        return new Ambient(sky, p.value("ground") == null ? sky : p.color("ground", false),
                p.number("intensity", 0.45f, 0f, 1000f));
    }

    private static Fog fog(Part p, boolean sky) {
        p.required("start");
        p.required("end");
        float start = p.number("start", 0f, 0f, 1e6f);
        float end = p.number("end", 1e6f, 0f, 1e6f);
        if (p.value("start") != null && p.value("end") != null && !(end > start)) {
            p.problem("\"end\" (" + end + ") must be greater than \"start\" (" + start + ")");
        }
        JsonValue color = p.value("color");
        if (color == null && sky || color != null && color.isString() && color.asString().equals("sky")) {
            if (!sky) {
                p.problem("\"color\" is \"sky\", but the file has no \"sky\"");
            }
            return new Fog(null, start, end, low(p));
        }
        return new Fog(p.color("color", true), start, end, low(p));
    }

    private static Low low(Part fog) {
        JsonValue v = fog.value("low");
        if (v == null) {
            return null;
        }
        Part p = Part.within(v, fog.problems, "fog.low", "top", "bottom", "amount", "color");
        p.required("top");
        p.required("bottom");
        float top = p.number("top", 0f, -1e5f, 1e5f);
        float bottom = p.number("bottom", -1f, -1e5f, 1e5f);
        if (p.value("top") != null && p.value("bottom") != null && !(bottom < top)) {
            p.problem("\"bottom\" (" + Part.text(bottom) + ") must be below \"top\" (" + Part.text(top) + ")");
        }
        return new Low(top, bottom, p.number("amount", 0.5f, 0f, 1f),
                p.value("color") == null ? null : p.color("color", false));
    }

    private static Shadows shadows(Part p) {
        float softness = p.number("softness", 0f, 0f, 2f);
        if (softness != Math.rint(softness)) {
            p.problem("\"softness\" must be 0, 1 or 2 (was " + softness + ")");
        }
        return new Shadows(Math.round(softness), p.number("distance", 0f, 1f, 10_000f),
                p.number("strength", 1f, 0f, 1f));
    }

    /** The way the light of a sun standing at {@code yaw} and {@code pitch} falls; degrees, yaw 0 is +Z. */
    static float[] falling(float yaw, float pitch) {
        float flat = MathUtils.cosDeg(pitch);
        return new float[] {-MathUtils.sinDeg(yaw) * flat, -MathUtils.sinDeg(pitch), -MathUtils.cosDeg(yaw) * flat};
    }

    /** A screen colour's part as linear light. */
    static float linear(float screen) {
        return screen <= 0f ? 0f : (float) Math.pow(screen, GAMMA);
    }

    /** Linear light as a screen colour's part. */
    static float screen(float linear) {
        return linear <= 0f ? 0f : (float) Math.pow(linear, 1f / GAMMA);
    }

    /** One part of the file, with its name in front of every problem. */
    private static final class Part {
        private final JsonValue json;
        private final String name;
        private final List<String> problems;
        private final float[] four = new float[4];

        Part(JsonValue json, List<String> problems, String... known) {
            this(json, problems, json.name, known);
        }

        /** A part within a part, by its whole name. */
        static Part within(JsonValue json, List<String> problems, String name, String... known) {
            return new Part(json, problems, name, known);
        }

        private Part(JsonValue json, List<String> problems, String name, String[] known) {
            this.json = json;
            this.name = name;
            this.problems = problems;
            if (!json.isObject()) {
                problem("must be an object ({ ... })");
                return;
            }
            for (JsonValue v = json.child; v != null; v = v.next) {
                if (!List.of(known).contains(v.name)) {
                    problem("unknown key \"" + v.name + "\" (known: " + String.join(", ", known) + ")");
                }
            }
        }

        void problem(String text) {
            problems.add(name + ": " + text);
        }

        /** By exact name; {@code JsonValue.get} ignores upper and lower case. */
        JsonValue value(String key) {
            for (JsonValue v = json.isObject() ? json.child : null; v != null; v = v.next) {
                if (v.name.equals(key)) {
                    return v;
                }
            }
            return null;
        }

        void required(String key) {
            if (json.isObject() && value(key) == null) {
                problem("\"" + key + "\" is required");
            }
        }

        float number(String key, float standard, float min, float max) {
            JsonValue v = value(key);
            if (v == null) {
                return standard;
            }
            if (!v.isNumber()) {
                problem("\"" + key + "\" must be a number");
                return standard;
            }
            float n = v.asFloat();
            if (!(n >= min && n <= max)) {
                problem("\"" + key + "\" must be from " + text(min) + " to " + text(max) + " (was " + text(n) + ")");
                return standard;
            }
            return n;
        }

        private static String text(float n) {
            return n == Math.rint(n) ? Long.toString((long) n) : Float.toString(n);
        }

        /** A colour as linear light, white when it is left out. */
        float[] color(String key, boolean required) {
            JsonValue v = value(key);
            if (v == null) {
                if (required) {
                    required(key);
                }
                return new float[] {1f, 1f, 1f};
            }
            String mistake = v.isString() && v.asString().startsWith("#")
                    ? ShaderFiles.value(ParamType.COLOR, v, four) : "expected a colour (\"#rrggbb\")";
            if (mistake != null) {
                problem("\"" + key + "\": " + mistake);
                return new float[] {1f, 1f, 1f};
            }
            return new float[] {linear(four[0]), linear(four[1]), linear(four[2])};
        }
    }
}
