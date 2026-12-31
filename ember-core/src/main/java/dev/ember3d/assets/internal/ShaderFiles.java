package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Shader files ({@code *.shader.json}) and material files ({@code *.material.json}) of F3-011: parsing and the
 * checks that need no other file. Every problem is listed, with the file and field. The renderer checks what needs
 * both files (a material's values against its shader's parameters) when it first uses them.
 */
public final class ShaderFiles {

    /** The file format version of both kinds. */
    public static final int VERSION = 1;

    /** Shader features a file may declare. */
    public static final Set<String> FEATURES = Set.of("lit", "skinned", "instanced", "shadowed", "fog", "transparent",
            "post", "sceneDepth", "seeThrough", "tinted");

    /** The feature of a post effect shader (F3-014); it cannot be combined with another. */
    public static final String POST = "post";

    /**
     * The key of a post effect that runs before the tone mapping (F3-153), where screen colours may be above 1; on
     * tiers without tone mapping it changes nothing.
     */
    private static final String HDR = "hdr";

    /** The feature of a material shader that reads the scene depth behind it (F3-016): {@code u_sceneDepth}. */
    public static final String SCENE_DEPTH = "sceneDepth";

    /**
     * The feature of a material shader that the see-through window can open (F3-081, {@code ember/see_through.glsl}).
     * It brings the number parameter of the same name, 0 unless a material turns it on.
     */
    public static final String SEE_THROUGH = "seeThrough";

    /**
     * The feature of a material shader whose {@code getBaseColor()} takes on {@code Model.tint} (F3-143). It brings the
     * number parameter of the same name, 0 unless a material turns it on.
     */
    public static final String TINTED = "tinted";

    /** Quality tier names, as {@code QualityTier} in {@code ember.render} (which this package cannot see). */
    public static final Set<String> TIERS = Set.of("LOW_POLY", "SEMIREALISTIC");

    private static final Set<String> SHADER_KEYS = Set.of("version", "vertex", "fragment", "features", "params",
            "tiers", "fallback", HDR);
    private static final Set<String> MATERIAL_KEYS = Set.of("version", "shader", "params", "blend", "cull",
            "depthTest", "depthWrite", "queue", "occlusion");
    /**
     * Names of the engine's uniforms without {@code u_}: the header's built-ins and every uniform of the engine chunks
     * ({@code ember/shaders}). A parameter with one of these names would declare its uniform twice.
     */
    public static final Set<String> ENGINE_UNIFORMS = Set.of("emberFogBehind", "emberFogEye", "emberFogForward", "emberFogLamp",
            "emberFogLampColor", "emberFogLampCone", "emberFogLamps", "emberFogOver", "emberFogPicture", "emberFogSunMap",
            "emberFogSunMatrix", "emberLampAt", "emberTone",
            "emberFade", "emberMulti", "emberMultiCount",
            "emberBack", "emberShutter", "emberOcclusionMap", "emberOcclusion", "emberAoLens",
            "emberAoFlat", "emberAoSize", "emberAoNormals", "emberAoTurn", "emberAoDepth", "emberAoAway", "emberAoReach",
            "emberAoFound", "emberAoRadius", "emberAoStrength", "emberAoSun",
            "emberCubeA", "emberCubeB", "emberShareA",
            "emberShareB", "emberBoxA", "emberBoxB", "emberMiddleA", "emberMiddleB",
            "emberPoint", "emberPicture", "emberPart", "emberGamma", "emberSource", "emberRoughness", "emberSize",
            "emberSamples", "emberLevel", "emberSunMap", "emberSun", "emberSunSquare", "emberSunSize", "emberSunShow",
            "emberLampMap", "emberLamp", "emberLampSquare", "emberLampLens", "emberLampLists", "emberLampData", "emberLampPlace", "emberLampColor",
            "emberLampView", "emberLampSlices",
            "emberClouds", "emberCloudMap", "emberCloudShade", "emberCloudHigh", "emberCloudLight", "emberSkyEye",
            "emberToMoon", "emberMoonColor", "emberMoonShape", "emberStarTurn", "emberStars", "emberFogCells",
            "emberFogView", "emberFogAdds", "emberFogDepth", "emberFogInverse", "emberFogSlab", "emberFogBody",
            "emberFogDrift", "emberSkyClear",
            "emberFogTint", "emberFogAmbient", "emberFogSunWay", "emberFogSunColor", "emberFogSunShadow",
            "emberFogVolume", "emberFogVolumes", "emberFogInSlab",
            "emberStops", "emberAutoShare", "emberAdapted",
            "emberAdaptRange", "time", "deltaTime", "screenSize", "cameraNearFar",
            "modelFlash", "modelTint", "emberPoses", "emberPoseFirst", "sceneDepth", "ambientBelow", "emberFogSky", "emberFogLow", "emberFogLowColor", "emberShade", "emberShadeArea",
            "emberShadowStrength", "wind", "emberWindow", "emberWindowStyle", "emberWindowMask", "emberWindows",
            "emberSkyTop", "emberSkyHorizon", "emberSkyGround", "emberToSun", "emberSunColor", "emberSunShape",
            "emberSkyPicture0", "emberSkyPicture0Shape", "emberSkyPicture1", "emberSkyPicture1Shape",
            "emberSkyPicture2", "emberSkyPicture2Shape", "emberSkyRight", "emberSkyUp", "emberSkyForward",
            "source", "depth", "texelSize", "glow", "blurStep",
            "BaseColorFactor", "DiffuseEnvSampler", "MetallicRoughnessSampler", "MetallicRoughnessValues",
            "NormalScale", "OcclusionSampler", "OcclusionStrength", "SpecularEnvSampler", "alphaTest", "ambientLight",
            "attenuationColor", "attenuationDistance", "bones", "brdfLUT", "cameraPosition", "clippingPlane",
            "csmPCFClip", "csmSamplers0", "csmSamplers1", "csmSamplers2", "csmSamplers3", "csmSamplers4",
            "csmSamplers5", "csmSamplers6", "csmSamplers7", "csmTransforms", "diffuseColor", "diffuseTexture",
            "dirLights", "emissiveColor", "emissiveTexture", "envRotation", "fogColor", "fogEquation", "ior",
            "iridescenceFactor", "iridescenceIOR", "iridescenceSampler", "iridescenceThicknessMax",
            "iridescenceThicknessMin", "iridescenceThicknessSampler", "mipmapScale", "mirrorMipmapScale",
            "mirrorNormal", "mirrorSpecularSampler", "morphTargets1", "morphTargets2", "normalMatrix", "normalTexture",
            "opacity", "pointLights", "projViewTrans", "shadowBias", "shadowMapProjViewTrans", "shadowPCFOffset",
            "shadowTexture", "specularColorFactor", "specularColorSampler", "specularFactor",
            "specularFactorSampler", "spotLights", "texCoord0Transform", "texCoord1Transform", "thicknessFactor",
            "thicknessSampler", "transmissionFactor", "transmissionSampler", "transmissionSourceMipmapScale",
            "transmissionSourceSampler", "viewportInv", "worldTrans");
    private static final Set<String> PARAM_KEYS = Set.of("type", "default");
    private static final Set<String> BLENDS = Set.of("opaque", "alpha", "additive", "multiply");
    private static final Set<String> CULLS = Set.of("back", "front", "none");

    /** A parameter type: its number of floats (0 for textures) and its GLSL type. */
    public enum ParamType {
        FLOAT(1, "float"), VEC2(2, "vec2"), VEC3(3, "vec3"), VEC4(4, "vec4"), COLOR(4, "vec4"), INT(1, "int"),
        BOOL(1, "bool"), TEXTURE(0, "sampler2D");

        public final int size;
        public final String glsl;

        ParamType(int size, String glsl) {
            this.size = size;
            this.glsl = glsl;
        }

        /** The name used in shader files ({@code "color"}, {@code "vec3"}, ...). */
        public String fileName() {
            return name().toLowerCase(Locale.ROOT);
        }

        static ParamType byName(String name) {
            for (ParamType t : values()) {
                if (t.fileName().equals(name)) {
                    return t;
                }
            }
            return null;
        }
    }

    /** A declared parameter with its default: four floats, or a texture asset ID (may be null). */
    public record Param(String name, ParamType type, float[] value, String texture) {
    }

    /** A parsed shader file. GLSL IDs are manifest {@code glsl} IDs or engine chunks ({@code ember/...}). */
    public record ShaderFile(String id, String vertex, String fragment, Set<String> features, List<Param> params,
            Set<String> tiers, String fallback, boolean hdr) {

        /** The parameter of this name, or null. */
        public Param param(String name) {
            for (int i = 0, n = params.size(); i < n; i++) {   // indexed: no iterator per call
                Param p = params.get(i);
                if (p.name().equals(name)) {
                    return p;
                }
            }
            return null;
        }

        /** Whether this is a post effect shader (feature {@code post}, F3-014). */
        public boolean isPost() {
            return features.contains(POST);
        }

        /** Whether this material shader reads the scene depth behind it (feature {@code sceneDepth}, F3-016). */
        public boolean readsSceneDepth() {
            return features.contains(SCENE_DEPTH);
        }

        /** Whether the see-through window can open this material shader (feature {@code seeThrough}, F3-081). */
        public boolean seesThrough() {
            return features.contains(SEE_THROUGH);
        }

        /** Parameter names in declaration order, for messages. */
        public String paramNames() {
            StringBuilder b = new StringBuilder();
            for (Param p : params) {
                b.append(b.length() == 0 ? "" : ", ").append(p.name());
            }
            return b.length() == 0 ? "none" : b.toString();
        }
    }

    /** A parsed material file. Parameter values stay JSON until the shader's types are known. */
    public record MaterialFile(String id, String shader, Map<String, JsonValue> params, String blend, String cull,
            boolean depthTest, boolean depthWrite, int queue, boolean occlusion) {
    }

    private ShaderFiles() {
    }

    /** Parses a shader file; problems are added with {@code where} in front, and null is returned if there are any. */
    public static ShaderFile shader(String id, JsonValue root, String where, List<String> problems) {
        int before = problems.size();
        if (root == null || !root.isObject()) {
            problems.add(where + ": a shader file must be a JSON object");
            return null;
        }
        unknownKeys(root, SHADER_KEYS, where, problems);
        version(root, where, problems);
        String vertex = requiredString(root, "vertex", where, problems);
        String fragment = requiredString(root, "fragment", where, problems);
        Set<String> features = names(root.get("features"), FEATURES, "features", where, problems);
        Set<String> tiers = root.has("tiers") ? names(root.get("tiers"), TIERS, "tiers", where, problems) : TIERS;
        if (features.contains(POST) && features.size() > 1) {
            problems.add(where + ": features: \"post\" (a post effect) cannot be combined with other features");
        }
        JsonValue hdr = root.get(HDR);
        if (hdr != null && !hdr.isBoolean()) {
            problems.add(where + ": hdr: must be true or false");
        } else if (hdr != null && hdr.asBoolean() && !features.contains(POST)) {
            problems.add(where + ": hdr: is for post effects (features: \"post\")");
        }
        if (root.has("tiers") && tiers.isEmpty()) {
            problems.add(where + ": tiers: list at least one tier");
        }
        String fallback = optionalString(root, "fallback", where, problems);
        if (fallback != null && fallback.equals(id)) {
            problems.add(where + ": fallback: a shader cannot be its own fallback");
        }
        List<Param> params = new ArrayList<>();
        JsonValue p = root.get("params");
        if (p != null && !p.isObject()) {
            problems.add(where + ": params: must be an object of name -> { type, default }");
        } else if (p != null) {
            for (JsonValue decl = p.child; decl != null; decl = decl.next) {
                Param param = param(decl, where + ": params." + decl.name, problems);
                if (param != null) {
                    params.add(param);
                }
            }
        }
        for (String feature : new String[] {SEE_THROUGH, TINTED}) {
            if (!features.contains(feature)) {
                continue;
            }
            Param own = null;
            for (Param param : params) {
                own = param.name().equals(feature) ? param : own;
            }
            if (own == null) {
                params.add(new Param(feature, ParamType.FLOAT, new float[4], null));
            } else if (own.type() != ParamType.FLOAT) {
                problems.add(where + ": params." + feature + ": the feature \"" + feature
                        + "\" needs it to be a float");
            }
        }
        if (problems.size() != before) {
            return null;
        }
        return new ShaderFile(id, vertex, fragment, Collections.unmodifiableSet(features),
                Collections.unmodifiableList(params), Collections.unmodifiableSet(tiers), fallback,
                hdr != null && hdr.isBoolean() && hdr.asBoolean());
    }

    /** Parses a material file; problems are added with {@code where} in front, and null is returned if there are any. */
    public static MaterialFile material(String id, JsonValue root, String where, List<String> problems) {
        int before = problems.size();
        if (root == null || !root.isObject()) {
            problems.add(where + ": a material file must be a JSON object");
            return null;
        }
        unknownKeys(root, MATERIAL_KEYS, where, problems);
        version(root, where, problems);
        String shader = requiredString(root, "shader", where, problems);
        Map<String, JsonValue> params = new LinkedHashMap<>();
        JsonValue p = root.get("params");
        if (p != null && !p.isObject()) {
            problems.add(where + ": params: must be an object of name -> value");
        } else if (p != null) {
            for (JsonValue v = p.child; v != null; v = v.next) {
                if (!v.isNumber() && !v.isBoolean() && !v.isString() && !v.isArray()) {
                    problems.add(where + ": params." + v.name + ": must be a number, true/false, a colour "
                            + "\"#RRGGBB[AA]\", a list of 2-4 numbers or a texture ID");
                }
                params.put(v.name, v);
            }
        }
        String blend = choice(root, "blend", BLENDS, "opaque", where, problems);
        String cull = choice(root, "cull", CULLS, "back", where, problems);
        boolean depthTest = bool(root, "depthTest", true, where, problems);
        boolean depthWrite = bool(root, "depthWrite", true, where, problems);
        boolean occlusion = bool(root, "occlusion", true, where, problems);
        int queue = 0;
        JsonValue q = root.get("queue");
        if (q != null) {
            if (!q.isLong()) {
                problems.add(where + ": queue: must be a whole number");
            } else {
                queue = q.asInt();
            }
        }
        if (problems.size() != before) {
            return null;
        }
        return new MaterialFile(id, shader, Collections.unmodifiableMap(params), blend, cull, depthTest, depthWrite,
                queue, occlusion);
    }

    /**
     * Reads a parameter value of {@code type} into {@code out} (four floats; unused ones 0, colours' alpha 1).
     * Returns null on success, else the problem ("expected a color ...").
     */
    public static String value(ParamType type, JsonValue v, float[] out) {
        out[0] = 0f;
        out[1] = 0f;
        out[2] = 0f;
        out[3] = type == ParamType.COLOR ? 1f : 0f;
        switch (type) {
            case FLOAT -> {
                if (!v.isNumber()) {
                    return "expected a number for a float, got " + describe(v);
                }
                out[0] = v.asFloat();
            }
            case INT -> {
                if (!v.isLong()) {
                    return "expected a whole number for an int, got " + describe(v);
                }
                out[0] = v.asInt();
            }
            case BOOL -> {
                if (!v.isBoolean()) {
                    return "expected true or false for a bool, got " + describe(v);
                }
                out[0] = v.asBoolean() ? 1f : 0f;
            }
            case VEC2, VEC3, VEC4 -> {
                if (!v.isArray() || v.size != type.size) {
                    return "expected a list of " + type.size + " numbers for a " + type.fileName() + ", got "
                            + describe(v);
                }
                int i = 0;
                for (JsonValue item = v.child; item != null; item = item.next, i++) {
                    if (!item.isNumber()) {
                        return "item " + i + " must be a number";
                    }
                    out[i] = item.asFloat();
                }
            }
            case COLOR -> {
                if (v.isString()) {
                    String h = v.asString().startsWith("#") ? v.asString().substring(1) : v.asString();
                    if (!h.matches("[0-9a-fA-F]{6}([0-9a-fA-F]{2})?")) {
                        return "\"" + v.asString() + "\" is not a colour (expected \"#RRGGBB\" or \"#RRGGBBAA\")";
                    }
                    Color c = Color.valueOf(h);
                    out[0] = c.r;
                    out[1] = c.g;
                    out[2] = c.b;
                    out[3] = c.a;
                } else if (v.isArray() && (v.size == 3 || v.size == 4)) {
                    int i = 0;
                    for (JsonValue item = v.child; item != null; item = item.next, i++) {
                        if (!item.isNumber()) {
                            return "item " + i + " must be a number";
                        }
                        out[i] = item.asFloat();
                    }
                } else {
                    return "expected a colour (\"#RRGGBB\", \"#RRGGBBAA\" or [r, g, b(, a)]), got " + describe(v);
                }
            }
            case TEXTURE -> {
                if (!v.isString()) {
                    return "expected a texture asset ID, got " + describe(v);
                }
            }
        }
        return null;
    }

    private static Param param(JsonValue decl, String where, List<String> problems) {
        if (!decl.name.matches("[A-Za-z][A-Za-z0-9_]*")) {
            problems.add(where + ": a parameter name must be a GLSL name (letters, digits, _), not \"" + decl.name
                    + "\"");
            return null;
        }
        if (ENGINE_UNIFORMS.contains(decl.name)) {
            problems.add(where + ": u_" + decl.name + " is an engine uniform; give the parameter another name");
            return null;
        }
        if (!decl.isObject()) {
            problems.add(where + ": must be an object { \"type\": ..., \"default\": ... }");
            return null;
        }
        unknownKeys(decl, PARAM_KEYS, where, problems);
        JsonValue t = decl.get("type");
        ParamType type = t != null && t.isString() ? ParamType.byName(t.asString()) : null;
        if (type == null) {
            problems.add(where + ": type: must be one of float, vec2, vec3, vec4, color, int, bool, texture");
            return null;
        }
        float[] value = new float[4];
        if (type == ParamType.COLOR) {
            value[0] = 1f;
            value[1] = 1f;
            value[2] = 1f;
            value[3] = 1f;   // white unless set
        }
        String texture = null;
        JsonValue d = decl.get("default");
        if (d != null && !d.isNull()) {
            String problem = value(type, d, value);
            if (problem != null) {
                problems.add(where + ".default: " + problem);
                return null;
            }
            if (type == ParamType.TEXTURE) {
                texture = d.asString();
            }
        }
        return new Param(decl.name, type, value, texture);
    }

    private static void unknownKeys(JsonValue object, Set<String> known, String where, List<String> problems) {
        for (JsonValue c = object.child; c != null; c = c.next) {
            if (!known.contains(c.name)) {
                problems.add(where + ": unknown field \"" + c.name + "\" (expected " + String.join(", ",
                        new java.util.TreeSet<>(known)) + ")");
            }
        }
    }

    private static void version(JsonValue root, String where, List<String> problems) {
        JsonValue v = root.get("version");
        if (v == null || !v.isLong()) {
            problems.add(where + ": \"version\" must be " + VERSION);
        } else if (v.asInt() != VERSION) {
            problems.add(where + ": version " + v.asInt() + " is not supported (expected " + VERSION + ")");
        }
    }

    private static String requiredString(JsonValue root, String key, String where, List<String> problems) {
        JsonValue v = root.get(key);
        if (v == null || !v.isString() || v.asString().isBlank()) {
            problems.add(where + ": \"" + key + "\" must be an ID");
            return null;
        }
        return v.asString();
    }

    private static String optionalString(JsonValue root, String key, String where, List<String> problems) {
        JsonValue v = root.get(key);
        if (v == null || v.isNull()) {
            return null;
        }
        if (!v.isString() || v.asString().isBlank()) {
            problems.add(where + ": \"" + key + "\" must be an ID");
            return null;
        }
        return v.asString();
    }

    private static Set<String> names(JsonValue list, Set<String> allowed, String key, String where,
            List<String> problems) {
        Set<String> out = new LinkedHashSet<>();
        if (list == null) {
            return out;
        }
        if (!list.isArray()) {
            problems.add(where + ": " + key + ": must be a list of " + String.join(", ", new java.util.TreeSet<>(allowed)));
            return out;
        }
        for (JsonValue v = list.child; v != null; v = v.next) {
            if (!v.isString() || !allowed.contains(v.asString())) {
                problems.add(where + ": " + key + ": " + describe(v) + " is not one of "
                        + String.join(", ", new java.util.TreeSet<>(allowed)));
            } else {
                out.add(v.asString());
            }
        }
        return out;
    }

    private static String choice(JsonValue root, String key, Set<String> allowed, String fallback, String where,
            List<String> problems) {
        JsonValue v = root.get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isString() || !allowed.contains(v.asString())) {
            problems.add(where + ": " + key + ": must be one of " + String.join(", ", new java.util.TreeSet<>(allowed)));
            return fallback;
        }
        return v.asString();
    }

    private static boolean bool(JsonValue root, String key, boolean fallback, String where, List<String> problems) {
        JsonValue v = root.get(key);
        if (v == null) {
            return fallback;
        }
        if (!v.isBoolean()) {
            problems.add(where + ": " + key + ": must be true or false");
            return fallback;
        }
        return v.asBoolean();
    }

    private static String describe(JsonValue v) {
        return switch (v.type()) {
            case stringValue -> "\"" + v.asString() + "\"";
            case doubleValue, longValue, booleanValue -> v.asString();
            case array -> "a list of " + v.size;
            case object -> "an object";
            case nullValue -> "null";
        };
    }
}
