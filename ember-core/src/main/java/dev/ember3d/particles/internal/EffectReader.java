package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.particles.internal.EmitterData.Draw;
import dev.ember3d.particles.internal.EmitterData.Event;
import dev.ember3d.particles.internal.EmitterData.Hit;
import dev.ember3d.particles.internal.EmitterData.Shape;
import dev.ember3d.render.DecalStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads an effect file of version 2 (F3-120): several emitters. Every problem is named with its place. */
final class EffectReader {

    static final int VERSION = 2;
    static final int MAX_EMITTERS = 16;
    /** Most particles an emitter may ask for. */
    static final int MAX_PARTICLES = 4096;
    private static final float ANY = Float.MAX_VALUE;

    private final List<String> problems;
    private String where = "";

    private EffectReader(List<String> problems) {
        this.problems = problems;
    }

    /** Whether a file is of this version. */
    static boolean is(JsonValue root) {
        return root != null && root.isObject() && root.has("version") && root.get("version").isNumber()
                && root.get("version").asInt() == VERSION;
    }

    /** The effect; null when the file has problems, which are all added to {@code problems}. */
    static EffectData read(JsonValue root, List<String> problems) {
        int before = problems.size();
        EffectData out = new EffectReader(problems).effect(root);
        return problems.size() > before ? null : out;
    }

    /** A trail file (F3-121); null when it has problems. */
    static TrailData readTrail(JsonValue root, List<String> problems) {
        int before = problems.size();
        EffectReader reader = new EffectReader(problems);
        TrailData out = root == null || !root.isObject() ? null : reader.trail(root);
        if (out == null || root.getInt("version", 1) != 1) {
            reader.problem("a trail file must be an object with \"version\": 1");
        }
        return problems.size() > before ? null : out;
    }

    private TrailData trail(JsonValue root) {
        TrailData out = new TrailData();
        for (JsonValue v = parts(root); v != null; v = v.next) {
            switch (v.name) {
                case "version", "editor" -> { }
                case "seconds" -> out.seconds = number(v, 0.01f, 1000f, 0.4f);
                case "pointEvery" -> out.pointEvery = number(v, 0.001f, 1000f, 0.1f);
                case "width" -> {
                    if (v.isNumber()) {
                        out.width = Curve.of(number(v, 0f, ANY, 0.1f));
                    } else if (numbers(v, 2)) {
                        out.width = TrailData.line(Math.max(0f, v.getFloat(0)), Math.max(0f, v.getFloat(1)));
                    } else if (v.isObject()) {
                        Curve width = curve(v, 0f);
                        out.width = width == null ? out.width : width;
                    } else {
                        problem("\"width\" must be a number, [front, end] or a curve");
                    }
                }
                case "color" -> {
                    if (v.isObject()) {
                        out.color = gradient(v.get("gradient"), out.color);
                    } else {
                        Color c = colorOf(v);
                        out.color = Curve.of(c, new Color(c.r, c.g, c.b, 0f));
                    }
                }
                case "blend" -> out.additive = oneOf(v, "additive", "alpha") == 0;
                case "texture" -> out.texture = v.isNull() ? null : string(v, null);
                case "repeat" -> out.repeat = number(v, 0f, 1000f, 0f);
                case "flow" -> out.flow = number(v, -1000f, 1000f, 0f);
                case "flat" -> out.flat = bool(v);
                case "soft" -> out.soft = number(v, 0f, 100f, 0f);
                case "jagged" -> out.jagged = number(v, 0f, 2f, 0f);
                case "branches" -> out.branches = (int) number(v, 0f, RibbonPool.MOST_BRANCHES, 0f);
                case "shapes" -> out.shapes = number(v, 0f, 120f, 15f);
                default -> problem("a trail has no key \"" + v.name + "\" (known: seconds, pointEvery, width, color, "
                        + "blend, "
                        + "texture, repeat, flow, flat, soft, jagged, branches, shapes)");
            }
        }
        return out;
    }

    private void problem(String text) {
        problems.add(where + text);
    }

    private EffectData effect(JsonValue root) {
        JsonValue list = root.get("emitters");
        if (list == null || !list.isArray() || list.size == 0 || list.size > MAX_EMITTERS) {
            problem("\"emitters\" must be a list of 1 to " + MAX_EMITTERS + " emitters");
            return null;
        }
        EmitterData[] emitters = new EmitterData[list.size];
        int i = 0;
        for (JsonValue v = list.child; v != null; v = v.next, i++) {
            emitters[i] = new EmitterData();
            where = "emitter " + (v.isObject() && v.has("name") && v.get("name").isString() ? "\"" + v.getString("name")
                    + "\"" : String.valueOf(i + 1)) + ": ";
            if (v.isObject()) {
                emitter(v, emitters[i]);
            } else {
                problem("must be an object");
            }
        }
        where = "";
        EffectData out = new EffectData(emitters);
        for (JsonValue v = root.child; v != null; v = v.next) {
            switch (v.name) {
                case "version", "emitters", "editor" -> { }
                case "priority" -> out.priority = (int) number(v, -1000f, 1000f, 0f);
                case "maxDistance" -> out.maxDistance = number(v, 0.1f, ANY, ANY);
                default -> problem("unknown key \"" + v.name + "\" (known: version, priority, maxDistance, emitters)");
            }
        }
        events(emitters);
        return out;
    }

    private void emitter(JsonValue root, EmitterData e) {
        boolean spread = false;
        boolean once = !root.getBoolean("loop", false);
        for (JsonValue v = root.child; v != null; v = v.next) {
            switch (v.name) {
                case "name" -> e.name = string(v, "");
                case "delay" -> e.delay = number(v, 0f, ANY, 0f);
                case "length" -> e.length = number(v, 0f, ANY, 1f);
                case "loop" -> e.loop = bool(v);
                case "rate" -> {
                    if (v.isObject()) {
                        e.rate = 1f;
                        e.rateOver = curve(v, 0f);
                    } else {
                        e.rate = number(v, 0f, 10_000f, 0f);
                    }
                }
                case "perMetre" -> e.perMetre = number(v, 0f, 1000f, 0f);
                case "bursts" -> bursts(v, e);
                case "max" -> e.max = (int) number(v, 1f, MAX_PARTICLES, 1f);
                case "space" -> e.withSource = oneOf(v, "world", "source") == 1;
                case "inherit" -> e.inherit = number(v, 0f, 1f, 0f);
                case "shape" -> spread |= shape(v, e);
                case "offset" -> vector(v, e.offset);
                case "direction" -> direction(v, e);
                case "lifetime" -> {
                    e.minLife = least(v, 0.001f, ANY, 0.5f);
                    e.maxLife = most(v, 0.001f, ANY, 1f);
                }
                case "speed" -> {
                    JsonValue value = valueOf(v);
                    if (value != null) {
                        e.minSpeed = least(value, -ANY, ANY, 1f);
                        e.maxSpeed = most(value, -ANY, ANY, 1f);
                    }
                    e.speed = v.isObject() ? curve(v, -ANY) : null;
                }
                case "size" -> {
                    JsonValue value = valueOf(v);
                    if (value != null) {
                        e.minSize = least(value, 0f, ANY, 0.2f);
                        e.maxSize = most(value, 0f, ANY, 0.2f);
                    }
                    e.size = v.isObject() ? curve(v, 0f) : Curve.of(1f);
                }
                case "turn" -> {
                    e.minTurn = least(v, -ANY, ANY, 0f);
                    e.maxTurn = most(v, -ANY, ANY, 360f);
                }
                case "spin" -> {
                    JsonValue value = valueOf(v);
                    e.minSpin = value == null ? 1f : least(value, -ANY, ANY, 0f);
                    e.maxSpin = value == null ? 1f : most(value, -ANY, ANY, 0f);
                    e.spin = v.isObject() ? curve(v, -ANY) : null;
                }
                case "color" -> color(v, e);
                case "alpha" -> { }   // after the colour
                case "gravity" -> e.gravity = number(v, -ANY, ANY, 0f);
                case "drag" -> e.drag = number(v, 0f, ANY, 0f);
                case "wind" -> e.wind = number(v, 0f, 1f, 0f);
                case "wander" -> e.wander = number(v, 0f, ANY, 0f);
                case "turbulence" -> turbulence(v, e);
                case "swirl" -> swirl(v, e);
                case "pull" -> pull(v, e);
                case "floor" -> e.floor = number(v, -ANY, ANY, 0f);
                case "collide" -> collide(v, e);
                case "onBirth" -> e.birth = event(v);
                case "onHit" -> e.hit = event(v);
                case "onDeath" -> e.death = event(v);
                case "draw" -> e.draw = Draw.values()[oneOf(v, "facing", "stretched", "flat", "upright", "model",
                        "none")];
                case "stretch" -> e.stretch = number(v, 0f, ANY, 0.05f);
                case "texture" -> e.texture = v.isNull() ? null : string(v, null);
                case "blend" -> e.additive = oneOf(v, "additive", "alpha") == 0;
                case "soft" -> e.soft = number(v, 0f, 100f, 0f);
                case "sort" -> e.sort = bool(v);
                case "lit" -> e.lit = number(v, 0f, 1f, 0f);
                case "sheet" -> sheet(v, e);
                case "model" -> e.model = string(v, null);
                case "material" -> e.material = string(v, null);
                case "light" -> light(v, e);
                case "trail" -> {
                    if (v.isString()) {
                        e.trailName = v.asString();
                    } else {
                        e.trail = trail(v);
                    }
                }
                default -> problem("unknown key \"" + v.name + "\"");
            }
        }
        JsonValue alpha = root.get("alpha");
        if (alpha != null) {
            Curve its = alpha.isNumber() ? Curve.of(number(alpha, 0f, 1f, 1f)) : curve(alpha, 0f);
            if (its != null) {
                e.color.times(3, its);
                if (e.color2 != null) {
                    e.color2.times(3, its);
                }
            }
        }
        if (e.shape == Shape.POINT && !spread) {
            e.spread = 180f;
        }
        if (e.draw == Draw.MODEL && e.model == null) {
            problem("\"draw\": \"model\" needs a \"model\"");
        }
        if (!e.loop && !root.has("length") && e.rate <= 0f && e.perMetre <= 0f) {   // over after its last burst
            e.length = 0f;
            for (int i = 0; i < e.bursts.length; i += 3) {
                e.length = Math.max(e.length, e.bursts[i]);
            }
        }
        if (e.loop && e.length <= 0f) {
            problem("an emitter that loops needs a \"length\" above 0");
        }
        if (once && root.has("rate") && e.length <= 0f) {
            problem("\"rate\" needs a \"length\" above 0");
        }
        if (e.rate <= 0f && e.perMetre <= 0f && e.bursts.length == 0) {
            problem("it makes no particles: give it a \"rate\", \"perMetre\" or \"bursts\"");
        }
    }

    // ---- parts ----

    private void bursts(JsonValue v, EmitterData e) {
        if (!v.isArray()) {
            problem("\"bursts\" must be a list of [seconds, particles] or [seconds, least, most]");
            return;
        }
        e.bursts = new float[v.size * 3];
        int i = 0;
        for (JsonValue b = v.child; b != null; b = b.next, i += 3) {
            if (!numbers(b, 2) && !numbers(b, 3)) {
                problem("\"bursts\" must be a list of [seconds, particles] or [seconds, least, most]");
                return;
            }
            e.bursts[i] = b.getFloat(0);
            e.bursts[i + 1] = b.getFloat(1);
            e.bursts[i + 2] = b.getFloat(b.size - 1);
            if (e.bursts[i] < 0f || e.bursts[i + 1] < 0f || e.bursts[i + 2] < e.bursts[i + 1]
                    || e.bursts[i + 2] > MAX_PARTICLES) {
                problem("a burst needs a time of 0 or more, and 0 to " + MAX_PARTICLES
                        + " particles with the smaller number first");
            }
        }
    }

    /** Whether it names a spread. */
    private boolean shape(JsonValue root, EmitterData e) {
        if (root.isString()) {
            e.shape = shapeNamed(root);
            return false;
        }
        if (!root.isObject()) {
            problem("\"shape\" must be a name or an object with a \"type\"");
            return false;
        }
        for (JsonValue v = root.child; v != null; v = v.next) {
            switch (v.name) {
                case "type" -> e.shape = shapeNamed(v);
                case "radius" -> e.radius = number(v, 0f, ANY, 0.5f);
                case "angle" -> e.angle = number(v, 0f, 90f, 25f);
                case "size" -> {
                    float[] size = {1f, 1f, 1f};
                    vector(v, size);
                    e.sizeX = size[0];
                    e.sizeY = size[1];
                    e.sizeZ = size[2];
                }
                case "length" -> e.long1 = number(v, 0f, ANY, 1f);
                case "width" -> e.wide = number(v, 0f, ANY, 0f);
                case "from" -> e.edge = oneOf(v, "all", "edge") == 1;
                case "spread" -> e.spread = number(v, 0f, 180f, 0f);
                case "model" -> e.shapeModel = string(v, null);
                default -> problem("\"shape\" has an unknown key \"" + v.name + "\" (known: type, radius, angle, size, "
                        + "length, width, from, spread, model)");
            }
        }
        if (e.shape == Shape.MODEL && e.shapeModel == null) {
            problem("the shape \"model\" needs a \"model\"");
        }
        return root.has("spread");
    }

    private Shape shapeNamed(JsonValue v) {
        return Shape.values()[oneOf(v, "point", "ball", "halfBall", "cone", "box", "ring", "line", "model")];
    }

    private void direction(JsonValue v, EmitterData e) {
        float[] d = {0f, 1f, 0f};
        vector(v, d);
        Vector3 way = new Vector3(d);
        if (way.isZero()) {
            problem("\"direction\" must not be [0, 0, 0]");
            return;
        }
        float[] m = new Matrix4(new Quaternion().setFromCross(Vector3.Y, way.nor())).val;
        e.turned = new float[] {m[Matrix4.M00], m[Matrix4.M01], m[Matrix4.M02], m[Matrix4.M10], m[Matrix4.M11],
            m[Matrix4.M12], m[Matrix4.M20], m[Matrix4.M21], m[Matrix4.M22]};
    }

    private void color(JsonValue v, EmitterData e) {
        if (v.isString()) {
            Color c = colorOf(v);
            e.color = Curve.of(c, c);
        } else if (v.isArray() && v.size == 2 && v.child.isString()) {
            Color a = colorOf(v.child);
            Color b = colorOf(v.child.next);
            e.color = Curve.of(a, a);
            e.color2 = Curve.of(b, b);
        } else if (v.isObject() && v.has("gradient")) {
            e.color = gradient(v.get("gradient"), e.color);
            e.color2 = v.has("or") ? gradient(v.get("or"), null) : null;
        } else {
            problem("\"color\" must be a colour, two colours, or "
                    + "{ \"gradient\": [[0, \"#rrggbb\"], [1, \"#rrggbbaa\"]] }");
        }
    }

    private Curve gradient(JsonValue v, Curve standard) {
        List<float[]> points = new ArrayList<>();
        for (JsonValue p = v != null && v.isArray() ? v.child : null; p != null; p = p.next) {
            if (!p.isArray() || p.size != 2 || !p.child.isNumber()) {
                points.clear();
                break;
            }
            Color c = colorOf(p.child.next);
            points.add(new float[] {p.getFloat(0), c.r, c.g, c.b, c.a});
        }
        if (points.isEmpty() || !rising(points)) {
            problem("a gradient must be a list of [time from 0 to 1, \"#rrggbb\"], the earlier first");
            return standard;
        }
        return Curve.of(points);
    }

    private static boolean rising(List<float[]> points) {
        for (int i = 0; i < points.size(); i++) {
            float t = points.get(i)[0];
            if (!(t >= 0f && t <= 1f) || i > 0 && t < points.get(i - 1)[0]) {
                return false;
            }
        }
        return true;
    }

    private Color colorOf(JsonValue v) {
        if (!v.isString() || !v.asString().matches("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) {
            problem("\"" + v.asString() + "\" is no colour (\"#rrggbb\" or \"#rrggbbaa\")");
            return new Color(Color.WHITE);
        }
        return Color.valueOf(v.asString());
    }

    /** { "curve": [[t, v], ...] }; null without one. */
    private Curve curve(JsonValue root, float least) {
        JsonValue v = root.get("curve");
        for (JsonValue k = root.child; k != null; k = k.next) {
            if (!"curve".equals(k.name) && !"value".equals(k.name)) {
                problem("\"" + root.name + "\" has an unknown key \"" + k.name + "\" (known: value, curve)");
            }
        }
        if (v == null) {
            if (root.name.equals("size")) {
                return Curve.of(1f);
            }
            if (!root.has("value")) {
                problem("\"" + root.name + "\" needs a \"curve\"");
            }
            return null;
        }
        List<float[]> points = new ArrayList<>();
        for (JsonValue p = v.isArray() ? v.child : null; p != null; p = p.next) {
            if (!numbers(p, 2) || p.getFloat(1) < least) {
                points.clear();
                break;
            }
            points.add(new float[] {p.getFloat(0), p.getFloat(1)});
        }
        if (points.isEmpty() || !rising(points)) {
            problem("\"" + root.name + "\": a curve must be a list of [time from 0 to 1, value"
                    + (least == 0f ? " of 0 or more" : "") + "], the earlier first");
            return null;
        }
        return Curve.of(points);
    }

    /** The start value of something that may have a curve. */
    private JsonValue valueOf(JsonValue v) {
        return v.isObject() ? v.get("value") : v;
    }

    private void turbulence(JsonValue v, EmitterData e) {
        if (v.isNumber()) {
            e.turbulence = number(v, 0f, ANY, 0f);
            return;
        }
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "strength" -> e.turbulence = number(k, 0f, ANY, 0f);
                case "scale" -> e.turbulenceScale = number(k, 0.01f, ANY, 2f);
                case "speed" -> e.turbulenceSpeed = number(k, 0f, ANY, 1f);
                default -> unknown(v, k, "strength, scale, speed");
            }
        }
    }

    private void swirl(JsonValue v, EmitterData e) {
        if (v.isNumber()) {
            e.swirl = number(v, -ANY, ANY, 0f);
            return;
        }
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "speed" -> e.swirl = number(k, -ANY, ANY, 0f);
                case "axis" -> {
                    float[] a = {0f, 1f, 0f};
                    vector(k, a);
                    float l = (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
                    if (l < 1e-6f) {
                        problem("\"swirl\": the \"axis\" must not be [0, 0, 0]");
                        l = 1f;
                    }
                    e.swirlX = a[0] / l;
                    e.swirlY = a[1] / l;
                    e.swirlZ = a[2] / l;
                }
                default -> unknown(v, k, "speed, axis");
            }
        }
    }

    private void pull(JsonValue v, EmitterData e) {
        if (v.isNumber()) {
            e.pull = number(v, -ANY, ANY, 0f);
            return;
        }
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "strength" -> e.pull = number(k, -ANY, ANY, 0f);
                case "to" -> vector(k, e.pullTo);
                case "end" -> e.pullEnd = number(k, 0f, ANY, 0f);
                default -> unknown(v, k, "strength, to, end");
            }
        }
    }

    private void collide(JsonValue v, EmitterData e) {
        if (v.isString()) {
            e.collide = v.asString();
            return;
        }
        e.collide = "ground";
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "with" -> e.collide = string(k, "ground");
                case "height" -> e.plane = number(k, -ANY, ANY, 0f);
                case "then" -> e.onHit = Hit.values()[oneOf(k, "bounce", "stick", "die")];
                case "bounce" -> e.bounce = number(k, 0f, 1f, 0.4f);
                case "friction" -> e.friction = number(k, 0f, 1f, 0.2f);
                case "radius" -> e.thick = number(k, 0f, 10f, 0.02f);
                case "hits" -> e.hits = (int) number(k, 1f, 10_000f, 1f);
                default -> unknown(v, k, "with, height, then, bounce, friction, radius, hits");
            }
        }
    }

    private void sheet(JsonValue v, EmitterData e) {
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "columns" -> e.columns = (int) number(k, 1f, 64f, 1f);
                case "rows" -> e.rows = (int) number(k, 1f, 64f, 1f);
                case "frames" -> e.frames = (int) number(k, 1f, 4096f, 1f);
                case "random" -> e.randomFrame = bool(k);
                case "perSecond" -> e.framesPerSecond = number(k, 0f, 240f, 0f);
                default -> unknown(v, k, "columns, rows, frames, random, perSecond");
            }
        }
        if (v.isObject() && !v.has("frames")) {
            e.frames = e.columns * e.rows;
        } else if (e.frames > e.columns * e.rows) {
            problem("\"sheet\" has " + e.columns + " x " + e.rows + " pictures and not " + e.frames);
        }
    }

    private void light(JsonValue v, EmitterData e) {
        e.lightRange = 4f;
        e.lightIntensity = 10f;
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "color" -> e.lightColor.set(colorOf(k));
                case "intensity" -> e.lightIntensity = number(k, 0f, ANY, 10f);
                case "range" -> e.lightRange = number(k, 0.01f, ANY, 4f);
                case "flicker" -> e.lightFlicker = number(k, 0f, 1f, 0f);
                default -> unknown(v, k, "color, intensity, range, flicker");
            }
        }
    }

    // ---- events ----

    private Event event(JsonValue v) {
        Event out = new Event();
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "start" -> out.start = string(k, null);
                case "sound" -> out.sound = string(k, null);
                case "volume" -> out.volume = number(k, 0f, 1f, 1f);
                case "chance" -> out.chance = number(k, 0f, 1f, 1f);
                case "decal" -> out.decal = decal(k);
                default -> unknown(v, k, "start, sound, volume, chance, decal");
            }
        }
        return out;
    }

    private DecalStyle decal(JsonValue v) {
        if (v.isString()) {
            return new DecalStyle(v.asString()).setSize(0.5f).setLifetime(10f, 2f);
        }
        String texture = null;
        float size = 0.5f;
        float seconds = 10f;
        Color color = null;
        for (JsonValue k = parts(v); k != null; k = k.next) {
            switch (k.name) {
                case "texture" -> texture = string(k, null);
                case "size" -> size = number(k, 0.001f, 1000f, 0.5f);
                case "lifetime" -> seconds = number(k, 0.01f, ANY, 10f);
                case "color" -> color = colorOf(k);
                default -> unknown(v, k, "texture, size, lifetime, color");
            }
        }
        if (texture == null) {
            problem("a \"decal\" needs a \"texture\"");
            return null;
        }
        DecalStyle out = new DecalStyle(texture).setSize(size).setLifetime(seconds, Math.min(2f, seconds / 2f));
        if (color != null) {
            out.color.set(color);
        }
        return out;
    }

    /** Finds the emitters that events start; those do not start by themselves. A circle is a problem. */
    private void events(EmitterData[] emitters) {
        for (EmitterData e : emitters) {
            for (Event event : new Event[] {e.birth, e.hit, e.death}) {
                if (event == null || event.start == null) {
                    continue;
                }
                for (int i = 0; i < emitters.length; i++) {
                    if (emitters[i].name.equals(event.start)) {
                        event.emitter = i;
                    }
                }
                where = "emitter \"" + e.name + "\": ";
                if (event.emitter < 0) {
                    problem("starts \"" + event.start + "\", which is no emitter of this effect");
                } else {
                    emitters[event.emitter].onlyByEvent = true;
                    if (emitters[event.emitter].bursts.length == 0) {
                        problem("starts \"" + event.start + "\", which has no \"bursts\"; only those come by an event");
                    }
                }
            }
        }
        where = "";
        boolean first = false;
        for (int i = 0; i < emitters.length; i++) {
            first |= !emitters[i].onlyByEvent;
            if (reaches(emitters, i, i, emitters.length)) {
                problem("the emitter \"" + emitters[i].name + "\" starts itself, by itself or through others");
                return;
            }
        }
        if (!first) {
            problem("every emitter waits for another one");
        }
        room(emitters);
    }

    /** The limits that a file leaves out: what an emitter makes, and what others start of it. */
    private static void room(EmitterData[] emitters) {
        int[] all = new int[emitters.length];
        for (int i = 0; i < emitters.length; i++) {
            all[i] = made(emitters, i);
        }
        for (int i = 0; i < emitters.length; i++) {
            emitters[i].max = Math.max(1, all[i]);
        }
    }

    private static int made(EmitterData[] all, int which) {
        EmitterData e = all[which];
        if (e.max > 0) {
            return e.max;
        }
        long out = e.onlyByEvent ? 0 : e.typical() + (e.perMetre > 0f ? 256 : 0);
        for (int i = 0; i < all.length; i++) {
            for (Event event : new Event[] {all[i].birth, all[i].hit, all[i].death}) {
                if (event != null && event.emitter == which) {
                    out += (long) made(all, i) * e.typical();
                }
            }
        }
        return (int) Math.min(MAX_PARTICLES, out);
    }

    private static boolean reaches(EmitterData[] all, int from, int to, int deep) {
        for (Event event : new Event[] {all[from].birth, all[from].hit, all[from].death}) {
            if (event != null && event.emitter >= 0 && deep > 0
                    && (event.emitter == to || reaches(all, event.emitter, to, deep - 1))) {
                return true;
            }
        }
        return false;
    }

    // ---- values ----

    private JsonValue parts(JsonValue v) {
        if (!v.isObject()) {
            problem("\"" + v.name + "\" must be an object");
            return null;
        }
        return v.child;
    }

    private void unknown(JsonValue of, JsonValue key, String known) {
        problem("\"" + of.name + "\" has an unknown key \"" + key.name + "\" (known: " + known + ")");
    }

    private boolean bool(JsonValue v) {
        if (!v.isBoolean()) {
            problem("\"" + v.name + "\" must be true or false");
            return false;
        }
        return v.asBoolean();
    }

    private String string(JsonValue v, String standard) {
        if (!v.isString() || v.asString().isBlank()) {
            problem("\"" + v.name + "\" must be a name");
            return standard;
        }
        return v.asString();
    }

    private int oneOf(JsonValue v, String... names) {
        for (int i = 0; i < names.length; i++) {
            if (v.isString() && names[i].equals(v.asString())) {
                return i;
            }
        }
        problem("\"" + v.name + "\" must be one of: " + String.join(", ", names));
        return 0;
    }

    private static boolean numbers(JsonValue v, int count) {
        if (!v.isArray() || v.size != count) {
            return false;
        }
        for (JsonValue n = v.child; n != null; n = n.next) {
            if (!n.isNumber()) {
                return false;
            }
        }
        return true;
    }

    private void vector(JsonValue v, float[] out) {
        if (!numbers(v, 3)) {
            problem("\"" + v.name + "\" must be three numbers ([x, y, z])");
            return;
        }
        for (int i = 0; i < 3; i++) {
            out[i] = v.getFloat(i);
        }
    }

    private float number(JsonValue v, float min, float max, float standard) {
        if (!v.isNumber()) {
            problem("\"" + v.name + "\" must be a number");
            return standard;
        }
        return within(v, v.name, min, max, standard);
    }

    private float within(JsonValue v, String name, float min, float max, float standard) {
        float n = v.asFloat();
        if (n >= min && n <= max) {
            return n;
        }
        problem("\"" + name + "\" must be " + (max == ANY ? min == 0f ? "0 or more" : "above 0"
                : String.format(Locale.ROOT, "from %s to %s", plain(min), plain(max))) + " (was " + v.asString() + ")");
        return standard;
    }

    private static String plain(float v) {
        return v == (int) v ? String.valueOf((int) v) : String.valueOf(v);
    }

    /** The smaller number of a range; one number is a range too. */
    private float least(JsonValue v, float min, float max, float standard) {
        if (v.isNumber()) {
            return within(v, v.name, min, max, standard);
        }
        if (!numbers(v, 2) || v.getFloat(0) > v.getFloat(1)) {
            problem("\"" + v.name + "\" must be a number, or two with the smaller first ([a, b])");
            return standard;
        }
        return within(v.child, v.name, min, max, standard);
    }

    private float most(JsonValue v, float min, float max, float standard) {
        return v.isNumber() ? v.asFloat() : numbers(v, 2) ? v.getFloat(1) : standard;
    }
}
