package dev.ember3d.render.internal;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.internal.ShaderFiles;
import dev.ember3d.assets.internal.ShaderFiles.ParamType;
import dev.ember3d.render.ToneMap;
import java.util.ArrayList;
import java.util.List;

/**
 * An environment file, {@code *.env.json} (F3-072). Colours are linear here; the file has them as they look on the
 * screen. A part that the file leaves out is null.
 */
final class EnvironmentFile {

    static final int VERSION = 2;
    /** Post effects of one file (F3-124). */
    static final int MAX_POST = 16;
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

    /** An effect in the air (F3-074); box and direction have three numbers. */
    record Air(String effect, float amount, float[] box, float[] direction) {
    }

    /** The wind (F3-074): metres per second along X and Z; {@code gusts} is a share of it. */
    record Wind(float x, float z, float gusts) {
    }

    /** How bright the picture is taken (F3-153), as {@code Exposure}; {@code table} may be null. */
    record Exposed(float stops, boolean automatic, float min, float max, float toBright, float toDark, String table) {
    }

    /** Fog that lights shine into (F3-166), as {@code LitFog}. */
    record Lit(float thickness, float height, float top, float uneven, float forward, float distance,
            float[] color) {
    }

    /** Darker corners (F3-157), as {@code Occlusion}. */
    record Corners(float radius, float strength) {
    }

    /** The moon (F3-166); {@code direction} is the way its light falls, {@code size} its width in degrees. */
    record Moon(float[] direction, float size, float phase, float[] color, float intensity) {
    }

    /** Clouds (F3-166): the covered share of the sky, their speed beside the wind's, their shadows' strength. */
    record Clouds(float cover, float speed, float shadows) {
    }

    record Grade(float exposure, float contrast, float saturation, float[] tint) {
    }

    /**
     * A post effect (F3-124). {@code from} is the lowest quality tier or graphics level it runs at, or null;
     * {@code json} has its parameters, which only its shader can tell.
     */
    record Post(int entry, String shader, String from, boolean enabled, JsonValue json) {
    }

    /** Another environment at an hour of the day, 0 to 24 (F3-124). */
    record Time(float at, String environment) {
    }

    /** A day (F3-124): it takes {@code length} seconds and begins at {@code start} o'clock. */
    record Day(float length, float start, List<Time> times) {
    }

    final Sky sky;
    final Sun sun;
    final Ambient ambient;
    final Fog fog;
    final Grade grade;
    /** Null when the file says nothing, as the tone map. */
    final Exposed exposure;
    final ToneMap toneMap;
    final Shadows shadows;
    final Lit litFog;
    final Corners occlusion;
    final Moon moon;
    /** How many stars there are, 0 to 1; below 0 when the file says nothing. */
    final float stars;
    final Clouds clouds;
    /** Empty without any; null when the file says nothing. */
    final List<Air> air;
    final Wind wind;
    /** In the order they run; mistakes in it are in {@link #postProblems} and do not keep the rest from running. */
    final List<Post> post;
    /** Whether the file says anything about post effects; an empty list takes away those of what is below it. */
    final boolean hasPost;
    final List<String> postProblems;
    /** Null for a file that is the same at any hour. */
    final Day day;

    private EnvironmentFile(Sky sky, Sun sun, Ambient ambient, Fog fog, Grade grade, Exposed exposure,
            ToneMap toneMap, Shadows shadows, Lit litFog, Corners occlusion, Moon moon, float stars, Clouds clouds,
            List<Air> air, Wind wind, boolean hasPost, List<Post> post, List<String> postProblems, Day day) {
        this.sky = sky;
        this.sun = sun;
        this.ambient = ambient;
        this.fog = fog;
        this.grade = grade;
        this.exposure = exposure;
        this.toneMap = toneMap;
        this.shadows = shadows;
        this.litFog = litFog;
        this.occlusion = occlusion;
        this.moon = moon;
        this.stars = stars;
        this.clouds = clouds;
        this.air = air;
        this.wind = wind;
        this.hasPost = hasPost;
        this.post = post;
        this.postProblems = postProblems;
        this.day = day;
    }

    /** Reads a file; null when it has problems, which are all added to {@code problems}. */
    static EnvironmentFile read(JsonValue root, List<String> problems) {
        int before = problems.size();
        if (root == null || !root.isObject()) {
            problems.add("must be an object ({ \"version\": 2, ... })");
            return null;
        }
        JsonValue version = null;
        Part sky = null;
        Part sun = null;
        Part ambient = null;
        Part fog = null;
        Part grade = null;
        Part exposure = null;
        JsonValue toneMap = null;
        Part shadows = null;
        Part litFog = null;
        Part occlusion = null;
        Part moon = null;
        Part stars = null;
        Part clouds = null;
        JsonValue air = null;
        Part wind = null;
        JsonValue post = null;
        Part day = null;
        for (JsonValue v = root.child; v != null; v = v.next) {
            switch (v.name) {
                case "version" -> version = v;
                case "sky" -> sky = new Part(v, problems,
                        "top", "horizon", "ground", "picture", "turn", "sunSize", "sunGlow");
                case "sun" -> sun = new Part(v, problems, "yaw", "pitch", "color", "intensity");
                case "ambient" -> ambient = new Part(v, problems, "sky", "ground", "intensity");
                case "fog" -> fog = new Part(v, problems, "color", "start", "end", "low");
                case "grade" -> grade = new Part(v, problems, "exposure", "contrast", "saturation", "tint");
                case "exposure" -> exposure = new Part(v, problems, "stops", "automatic", "min", "max", "toBright",
                        "toDark", "table");
                case "toneMap" -> toneMap = v;
                case "shadows" -> shadows = new Part(v, problems, "softness", "distance", "strength");
                case "litFog" -> litFog = new Part(v, problems, "thickness", "height", "top", "uneven", "forward",
                        "distance", "color");
                case "occlusion" -> occlusion = new Part(v, problems, "radius", "strength");
                case "moon" -> moon = new Part(v, problems, "yaw", "pitch", "size", "phase", "color", "intensity");
                case "stars" -> stars = new Part(v, problems, "amount");
                case "clouds" -> clouds = new Part(v, problems, "cover", "speed", "shadows");
                case "air" -> air = v;
                case "wind" -> wind = new Part(v, problems, "yaw", "speed", "gusts");
                case "post" -> post = v;
                case "day" -> day = new Part(v, problems, "length", "start", "times");
                default -> problems.add("unknown key \"" + v.name
                        + "\" (known: version, sky, sun, ambient, fog, grade, exposure, toneMap, "
                        + "shadows, litFog, occlusion, moon, stars, clouds, air, wind, post, day)");
            }
        }
        if (version == null || !version.isLong()) {
            problems.add("\"version\" is required (a whole number; current is " + VERSION + ")");
        } else if (version.asLong() < 1 || version.asLong() > VERSION) {
            problems.add("version " + version.asLong() + " is not supported (current is " + VERSION + ")");
        } else if (version.asLong() < 2 && (post != null || day != null)) {
            problems.add("\"" + (post != null ? "post" : "day") + "\" needs \"version\": 2");
        }
        List<String> postProblems = new ArrayList<>();
        EnvironmentFile file = new EnvironmentFile(
                sky == null ? null : sky(sky),
                sun == null ? null : sun(sun),
                ambient == null ? null : ambient(ambient),
                fog == null ? null : fog(fog, sky != null),
                grade == null ? null : new Grade(grade.number("exposure", 1f, 0f, 100f),
                        grade.number("contrast", 1f, 0f, 100f), grade.number("saturation", 1f, 0f, 100f),
                        grade.color("tint", false)),
                exposure == null ? null : exposure(exposure),
                toneMap == null ? null : toneMap(toneMap, problems),
                shadows == null ? null : shadows(shadows),
                litFog == null ? null : new Lit(litFog.number("thickness", 0.05f, 0f, 10f),
                        litFog.number("height", 3f, 0.01f, 10_000f), litFog.number("top", 100f, 0.1f, 10_000f),
                        litFog.number("uneven", 0.5f, 0f, 1f), litFog.number("forward", 0.7f, 0f, 0.9f),
                        litFog.number("distance", 100f, 1f, 1000f), litFog.color("color", false)),
                occlusion == null ? null : new Corners(occlusion.number("radius", 0.6f, 0.01f, 10f),
                        occlusion.number("strength", 1f, 0f, 1f)),
                moon == null ? null : moon(moon),
                stars == null ? -1f : stars.number("amount", 0.6f, 0f, 1f),
                clouds == null ? null : new Clouds(clouds.number("cover", 0.4f, 0f, 1f),
                        clouds.number("speed", 1f, 0f, 100f), clouds.number("shadows", 0.5f, 0f, 1f)),
                air == null ? null : air(air, problems),
                wind == null ? null : wind(wind),
                post != null, post == null ? List.of() : post(post, postProblems), postProblems,
                day == null ? null : day(day));
        return problems.size() > before ? null : file;
    }

    private static Exposed exposure(Part p) {
        JsonValue automatic = p.value("automatic");
        if (automatic != null && !automatic.isBoolean()) {
            p.problem("\"automatic\" must be true or false");
        }
        float min = p.number("min", -4f, -20f, 20f);
        float max = p.number("max", 4f, -20f, 20f);
        if (min > max) {
            p.problem("\"min\" (" + Part.text(min) + ") must not be above \"max\" (" + Part.text(max) + ")");
        }
        JsonValue table = p.value("table");
        if (table != null && (!table.isString() || table.asString().isBlank())) {
            p.problem("\"table\" must be the asset ID of a texture");
            table = null;
        }
        return new Exposed(p.number("stops", 0f, -20f, 20f), automatic != null && automatic.isBoolean()
                && automatic.asBoolean(), min, max, p.number("toBright", 3f, 0f, 1000f),
                p.number("toDark", 1f, 0f, 1000f), table == null ? null : table.asString());
    }

    private static ToneMap toneMap(JsonValue v, List<String> problems) {
        for (ToneMap map : ToneMap.values()) {
            if (v.isString() && v.asString().equals(map.name().toLowerCase(java.util.Locale.ROOT))) {
                return map;
            }
        }
        problems.add("\"toneMap\" must be \"none\", \"neutral\" or \"filmic\"");
        return null;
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

    private static Moon moon(Part p) {
        p.required("yaw");
        p.required("pitch");
        return new Moon(falling(p.number("yaw", 0f, -360f, 360f), p.number("pitch", 45f, -90f, 90f)),
                p.number("size", 2.5f, 0f, 90f), p.number("phase", 1f, 0f, 1f), p.color("color", false),
                p.number("intensity", 0.8f, 0f, 1000f));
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

    private static List<Air> air(JsonValue list, List<String> problems) {
        List<Air> all = new ArrayList<>();
        if (!list.isArray()) {
            problems.add("air: must be a list of effects ([ { \"effect\": ..., \"amount\": ... } ])");
            return all;
        }
        if (list.size > EnvironmentStage.MAX_AIR) {
            problems.add("air: has " + list.size + " effects; " + EnvironmentStage.MAX_AIR + " is the most");
        }
        int i = 0;
        for (JsonValue v = list.child; v != null; v = v.next, i++) {
            Part p = Part.within(v, problems, "air[" + i + "]", "effect", "amount", "box", "direction");
            p.required("effect");
            p.required("amount");
            JsonValue effect = p.value("effect");
            String name = effect != null && effect.isString() && !effect.asString().isBlank() ? effect.asString() : "";
            if (effect != null && name.isEmpty()) {
                p.problem("\"effect\" must be the name of a particle effect");
            }
            for (Air other : all) {
                if (other.effect.equals(name) && !name.isEmpty()) {
                    p.problem("\"effect\" names '" + name + "' a second time");
                }
            }
            all.add(new Air(name, p.number("amount", 0f, 0f, 1e5f), p.three("box", 0.1f, 16f, 10f, 16f),
                    p.three("direction", -1e5f, 0f, -1f, 0f)));
        }
        return all;
    }

    /** Whether a key of an effect's entry is no parameter. */
    static boolean isPostKey(String key) {
        return key.equals("shader") || key.equals("from") || key.equals("enabled");
    }

    private static List<Post> post(JsonValue list, List<String> problems) {
        List<Post> all = new ArrayList<>();
        if (!list.isArray()) {
            problems.add("post: must be a list of effects ([ { \"shader\": \"ember.glow\", ... } ])");
            return all;
        }
        int i = 0;
        for (JsonValue v = list.child; v != null; v = v.next, i++) {
            String where = "post[" + i + "]: ";
            JsonValue shader = v.isObject() ? Part.value(v, "shader") : null;
            if (shader == null || !shader.isString() || shader.asString().isBlank()) {
                problems.add(where + "\"shader\" must be the ID of a post effect's shader");
                continue;
            }
            if (all.size() == MAX_POST) {
                problems.add(where + MAX_POST + " effects are the most; this and later ones are left out");
                break;
            }
            JsonValue from = Part.value(v, "from");
            if (from != null && !(from.isString() && PostList.isFrom(from.asString()))) {
                problems.add(where + "\"from\" must be one of " + String.join(", ", PostList.FROM));
                from = null;
            }
            JsonValue enabled = Part.value(v, "enabled");
            if (enabled != null && !enabled.isBoolean()) {
                problems.add(where + "\"enabled\" must be true or false");
                enabled = null;
            }
            all.add(new Post(i, shader.asString(), from == null ? null : from.asString(),
                    enabled == null || enabled.asBoolean(), v));
        }
        return all;
    }

    private static Day day(Part p) {
        p.required("times");
        List<Time> all = new ArrayList<>();
        JsonValue times = p.value("times");
        if (times != null && (!times.isArray() || times.size < 2)) {
            p.problem("\"times\" must be a list of two or more ([ { \"at\": 6, \"environment\": ... }, ... ])");
        }
        int i = 0;
        for (JsonValue v = times == null || !times.isArray() ? null : times.child; v != null; v = v.next, i++) {
            Part t = Part.within(v, p.problems, "day.times[" + i + "]", "at", "environment");
            t.required("at");
            JsonValue id = t.value("environment");
            if (id == null || !id.isString() || id.asString().isBlank()) {
                t.problem("\"environment\" must be the ID of an environment");
            }
            float at = t.number("at", 0f, 0f, 24f);
            if (!all.isEmpty() && !(at > all.get(all.size() - 1).at)) {
                t.problem("\"at\" (" + Part.text(at) + ") must be later than the one before it");
            }
            all.add(new Time(at, id != null && id.isString() ? id.asString() : ""));
        }
        return new Day(p.number("length", 600f, 1f, 1e6f), p.number("start", 12f, 0f, 24f), all);
    }

    private static Wind wind(Part p) {
        p.required("yaw");
        p.required("speed");
        float yaw = p.number("yaw", 0f, -360f, 360f);
        float speed = p.number("speed", 0f, 0f, 1000f);
        return new Wind(MathUtils.sinDeg(yaw) * speed, MathUtils.cosDeg(yaw) * speed,
                p.number("gusts", 0.3f, 0f, 1f));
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
            return value(json, key);
        }

        static JsonValue value(JsonValue json, String key) {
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

        /** Three numbers of at least {@code min}. */
        float[] three(String key, float min, float x, float y, float z) {
            float[] out = {x, y, z};
            JsonValue v = value(key);
            if (v == null) {
                return out;
            }
            int i = 0;
            for (JsonValue n = v.child; n != null && v.isArray() && v.size == 3; n = n.next) {
                if (n.isNumber() && n.asFloat() >= min) {
                    out[i++] = n.asFloat();
                }
            }
            if (i < 3) {
                problem("\"" + key + "\" must be three numbers"
                        + (min > 0f ? " of " + text(min) + " or more" : "") + " ([x, y, z])");
            }
            return out;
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
