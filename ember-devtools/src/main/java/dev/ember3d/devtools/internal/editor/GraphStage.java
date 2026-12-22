package dev.ember3d.devtools.internal.editor;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Where the GLSL of a graph's nodes runs (F3-119), and what the built-ins of the node table are there. */
enum GraphStage {

    SURFACE(Map.ofEntries(
            Map.entry("uv", "graph_uv()"), Map.entry("position", "v_position"), Map.entry("local", "v_localPosition"),
            Map.entry("place", "v_localPosition"), Map.entry("normal", "graph_normal()"),
            Map.entry("localNormal", "normalize(v_localNormal)"),
            Map.entry("view", "normalize(u_cameraPosition.xyz - v_position)"),
            Map.entry("color", "graph_vertexColor()"), Map.entry("base", "getBaseColor()"),
            Map.entry("screen", "(gl_FragCoord.xy / u_screenSize)"), Map.entry("thickness", "ember_thickness()"),
            Map.entry("behind", "ember_sceneDistanceBehind()"),
            Map.entry("front", "(gl_FrontFacing ? 1.0 : 0.0)"), Map.entry("pixel", pixel()),
            Map.entry("toLinear", "SRGBtoLINEAR"), Map.entry("sample", sample()))),

    /** The parameters of {@code ember_vertexOffset}. */
    VERTEX(Map.ofEntries(
            Map.entry("uv", "uv"), Map.entry("position", "position"), Map.entry("local", "local"),
            Map.entry("place", "local"), Map.entry("normal", "normal"), Map.entry("localNormal", "localNormal"),
            Map.entry("color", "color"), Map.entry("toLinear", ""),
            Map.entry("sample", "vec4 graph_sample(sampler2D t, vec2 uv)\n{\n"
                    + "\treturn textureLod(t, fract(uv), 0.0);\n}"))),

    POST(Map.ofEntries(
            Map.entry("uv", "v_uv"), Map.entry("screen", "v_uv"), Map.entry("place", "vec3(v_uv, 0.0)"),
            Map.entry("scene", "graph_scene"), Map.entry("sceneHere", "texture(u_source, v_uv).rgb"),
            Map.entry("distance", "ember_sceneDistance"), Map.entry("pixel", pixel()),
            Map.entry("toLinear", ""), Map.entry("sample", sample()))),

    /** The small pictures on the nodes: a ball that fills them. */
    PICTURE(Map.ofEntries(
            Map.entry("uv", "v_uv"), Map.entry("position", "(graph_ball() * 0.5 + vec3(0.0, 0.5, 0.0))"),
            Map.entry("local", "(graph_ball() * 0.5 + vec3(0.0, 0.5, 0.0))"),
            Map.entry("place", "vec3(v_uv, 0.0)"), Map.entry("normal", "graph_ball()"),
            Map.entry("localNormal", "graph_ball()"), Map.entry("view", "vec3(0.0, 0.0, 1.0)"),
            Map.entry("color", "vec4(1.0)"), Map.entry("base", "vec4(0.75, 0.75, 0.75, 1.0)"),
            Map.entry("screen", "v_uv"), Map.entry("thickness", "(v_uv.y * 2.0)"),
            Map.entry("behind", "(v_uv.y * 20.0)"), Map.entry("front", "1.0"),
            Map.entry("scene", "graph_scene"), Map.entry("sceneHere", "graph_scene(v_uv)"),
            Map.entry("distance", "graph_distance"), Map.entry("pixel", "vec2(1.0 / 96.0)"),
            Map.entry("toLinear", ""), Map.entry("sample", sample())));

    private static final Pattern BUILT_IN = Pattern.compile("@([a-zA-Z]+)");

    private final Map<String, String> texts;

    GraphStage(Map<String, String> texts) {
        this.texts = texts;
    }

    /** Pictures repeat whatever their own setting is, without a seam where they do. */
    private static String sample() {
        return "vec4 graph_sample(sampler2D t, vec2 uv)\n{\n\treturn textureGrad(t, fract(uv), dFdx(uv), dFdy(uv));\n}";
    }

    private static String pixel() {
        return "(vec2(u_screenSize.y / u_screenSize.x, 1.0) / 1080.0)";
    }

    /** The built-in that this stage does not have; null when it has all. */
    String missing(String glsl) {
        Matcher m = BUILT_IN.matcher(glsl);
        while (m.find()) {
            if (!texts.containsKey(m.group(1))) {
                return m.group(1);
            }
        }
        return null;
    }

    /** With the built-ins' own text; {@code used} hears of each. */
    String with(String glsl, Consumer<String> used) {
        Matcher m = BUILT_IN.matcher(glsl);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String text = texts.get(m.group(1));
            if (text == null) {
                throw new IllegalArgumentException("there is no @" + m.group(1) + " in " + this);
            }
            used.accept(m.group(1));
            m.appendReplacement(out, Matcher.quoteReplacement(text));
        }
        return m.appendTail(out).toString();
    }

    /** Functions that a built-in needs; none for most. */
    List<String> helpers(String builtIn) {
        return switch (this) {
            case SURFACE -> switch (builtIn) {
                case "normal" -> List.of(NORMAL);
                case "uv" -> List.of(NORMAL, UV);
                case "color" -> List.of(COLOR);
                default -> List.of();
            };
            case POST -> builtIn.equals("scene")
                    ? List.of("vec3 graph_scene(vec2 uv)\n{\n\treturn texture(u_source, uv).rgb;\n}") : List.of();
            case PICTURE -> switch (builtIn) {
                case "position", "local", "normal", "localNormal" -> List.of("vec3 graph_ball()\n{\n"
                        + "\tvec2 p = v_uv * 2.0 - 1.0;\n"
                        + "\treturn normalize(vec3(p, sqrt(max(1.0 - dot(p, p), 0.0))));\n}");
                case "scene", "sceneHere" -> List.of("vec3 graph_scene(vec2 uv)\n{\n"
                        + "\treturn mix(vec3(uv, 0.6), vec3(0.9, 0.6, 0.3), step(length(uv - 0.5), 0.3));\n}");
                case "distance" -> List.of("float graph_distance(vec2 uv)\n{\n"
                        + "\treturn 5.0 + 15.0 * step(0.3, length(uv - 0.5));\n}");
                default -> List.of();
            };
            case VERTEX -> List.of();
        };
    }

    private static final String NORMAL = """
            vec3 graph_normal()
            {
            #ifdef normalFlag
            #ifdef tangentFlag
            	return normalize(v_TBN[2]);
            #else
            	return normalize(v_normal);
            #endif
            #else
            	return vec3(0.0, 1.0, 0.0);
            #endif
            }""";
    private static final String UV = """
            vec2 graph_uv()
            {
            #ifdef textureFlag
            	return v_texCoord0;
            #else
            	return ember_projectedUV(v_position, graph_normal());
            #endif
            }""";
    private static final String COLOR = """
            vec4 graph_vertexColor()
            {
            #if defined(colorFlag)
            	return v_color;
            #else
            	return vec4(1.0);
            #endif
            }""";
}
