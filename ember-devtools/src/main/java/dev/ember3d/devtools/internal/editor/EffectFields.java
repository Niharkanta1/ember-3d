package dev.ember3d.devtools.internal.editor;

import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.ALPHA;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.ASSET;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.BURSTS;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.COLOR;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.COLORS;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.EMITTER;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.FLAG;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.NUMBER;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.OVER_LIFE;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.RANGE;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.RATE;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.TEXT;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.VECTOR;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.WHOLE;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.WIDTH;
import static dev.ember3d.devtools.internal.editor.EffectFields.Kind.WORD;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Everything that can be said of an emitter and of a trail (F3-122), in the order of the panel, with its help. */
final class EffectFields {

    enum Kind {
        NUMBER, WHOLE, FLAG, TEXT, VECTOR, WORD, COLOR, ASSET,
        /** A number, or two to choose between. */
        RANGE,
        /** The same, with a curve that it is multiplied with. */
        OVER_LIFE,
        /** A number, or a curve of numbers. */
        RATE,
        /** One colour, two, or gradients. */
        COLORS,
        /** A number or a curve from 0 to 1. */
        ALPHA,
        /** The width of a trail: a number, two or a curve. */
        WIDTH,
        BURSTS,
        /** The name of another emitter. */
        EMITTER
    }

    /**
     * @param path of its value in the emitter, such as {@code "shape.radius"}
     * @param standard what it is when the file does not say it, as JSON
     * @param max 0 for no end
     * @param words what can be chosen, or the type of the asset
     */
    record Field(String path, Kind kind, String standard, float min, float max, String help, List<String> words) {

        String name() {
            return path.substring(path.lastIndexOf('.') + 1);
        }

        JsonValue standardValue() {
            return standard == null ? null : EffectDocument.parse(standard);
        }

        /** The key of the emitter that it is written below. */
        String root() {
            int dot = path.indexOf('.');
            return dot < 0 ? path : path.substring(0, dot);
        }
    }

    /**
     * @param start what it begins with when it is switched on, as an object; null for one that is always there
     */
    record Module(String title, String help, String start, List<Field> fields) {

        boolean isOn(JsonValue emitter) {
            return start == null || keys().stream().anyMatch(emitter::has);
        }

        Set<String> keys() {
            Set<String> out = new LinkedHashSet<>();
            fields.forEach(f -> out.add(f.root()));
            return out;
        }

        JsonValue on(JsonValue emitter) {
            JsonValue out = emitter;
            for (JsonValue v = EffectDocument.parse(start).child; v != null; v = v.next) {
                out = PrefabPanel.with(out, v.name, v);
            }
            return out;
        }

        JsonValue off(JsonValue emitter) {
            JsonValue out = emitter;
            for (String key : keys()) {
                out = PrefabPanel.with(out, key, null);
            }
            return out;
        }
    }

    static final List<String> SHAPES = List.of("point", "ball", "halfBall", "cone", "box", "ring", "line", "model");
    static final float NONE = -Float.MAX_VALUE;

    /** Of a trail; with a path before each for the trail of an emitter. */
    static final List<Field> TRAIL = List.of(
            number("seconds", "0.4", 0.01f, 1000f, "how long a point of the trail stays"),
            number("pointEvery", "0.1", 0.001f, 1000f, "metres between two points; more are smoother and cost more"),
            field("width", WIDTH, "0.1", 0f, 0f, "in metres, from its front to its end; blades do not use it"),
            field("color", COLORS, "\"#ffffff\"", 0f, 0f, "from its front to its end; one colour fades out"),
            word("blend", "additive", "additive adds light, alpha covers; alpha trails should not cross themselves",
                    "additive", "alpha"),
            asset("texture", "texture", "its left side is the front; empty is plain with soft sides"),
            number("repeat", "0", 0f, 1000f, "length of the texture in metres; 0 stretches one over the whole trail"),
            number("flow", "0", -1000f, 1000f, "how fast the texture moves along, in metres a second"),
            flag("flat", "lies on the ground, for tracks; otherwise it faces the camera"),
            number("soft", "0", 0f, 100f, "metres over which it fades in front of things"),
            number("jagged", "0", 0f, 2f, "beams: how far they stray, as a share of their length"),
            whole("branches", "0", 0f, 8f, "beams: smaller ones that leave them"),
            number("shapes", "15", 0f, 120f, "beams: new shapes in a second"));

    static final List<Module> MODULES = List.of(
            new Module("Emission", "When particles are made, and how many", null, List.of(
                    number("delay", "0", 0f, 0f, "seconds before it begins"),
                    number("length", "1", 0f, 0f,
                            "seconds that it makes particles; without a rate only its bursts count"),
                    flag("loop", "starts over after its length"),
                    field("rate", RATE, "0", 0f, 10_000f, "particles a second, or a curve of them over the length"),
                    number("perMetre", "0", 0f, 1000f, "particles for each metre that the effect moves"),
                    field("bursts", BURSTS, "[]", 0f, 0f, "many at once: seconds after the delay, least and most"),
                    whole("max", null, 1f, 4096f, "most of them at once; worked out when it is not set"),
                    word("space", "world", "source carries the particles along with the effect", "world", "source"),
                    number("inherit", "0", 0f, 1f, "how much of the effect's own speed they start with"))),
            new Module("Shape", "Where particles begin and which way they go", null, List.of(
                    word("shape.type", "point", "where they begin", SHAPES.toArray(new String[0])),
                    number("shape.radius", "0.5", 0f, 0f, "of a ball, cone or ring, in metres"),
                    number("shape.angle", "25", 0f, 90f, "how far a cone opens, in degrees"),
                    field("shape.size", VECTOR, "[1, 1, 1]", 0f, 0f, "of a box"),
                    number("shape.length", "1", 0f, 0f, "of a line, in metres"),
                    number("shape.width", "0", 0f, 0f, "of a ring, in metres"),
                    asset("shape.model", "model", "whose surface they begin on"),
                    word("shape.from", "all", "all of the shape, or only its edge", "all", "edge"),
                    number("shape.spread", null, 0f, 180f, "degrees that they stray from their way"),
                    field("offset", VECTOR, "[0, 0, 0]", NONE, 0f, "from the effect, in metres"),
                    field("direction", VECTOR, "[0, 1, 0]", NONE, 0f, "where the shape's up points"))),
            new Module("Particle", "Each particle: how long, how fast, how large", null, List.of(
                    field("lifetime", RANGE, "[0.5, 1]", 0.001f, 0f, "seconds"),
                    field("speed", OVER_LIFE, "1", NONE, 0f, "metres a second"),
                    field("size", OVER_LIFE, "0.2", 0f, 0f, "metres"),
                    field("turn", RANGE, "0", NONE, 0f, "degrees at the start"),
                    field("spin", OVER_LIFE, "0", NONE, 0f, "degrees a second"),
                    field("color", COLORS, "\"#ffffff\"", 0f, 0f, "over its life; # and two digits more are alpha"),
                    field("alpha", ALPHA, "1", 0f, 1f, "times the colour's own"))),
            new Module("Look", "How a particle is drawn", null, List.of(
                    word("draw", "facing", "facing the camera, stretched along its way, flat on the ground, upright, "
                            + "copies of a model, or nothing", "facing", "stretched", "flat", "upright", "model",
                            "none"),
                    number("stretch", "0.05", 0f, 0f, "stretched: metres for each metre a second"),
                    asset("model", "model", "for draw: model"),
                    asset("material", "material", "of the model; empty is its own"),
                    asset("texture", "texture", "empty is a soft dot"),
                    word("blend", "additive", "additive adds light, alpha covers", "additive", "alpha"),
                    number("soft", "0", 0f, 100f, "metres over which it fades in front of things"),
                    flag("sort", "draws the far ones first, for smoke"),
                    number("lit", "0", 0f, 1f, "how much of the scene's light it takes"))),
            new Module("Sheet", "Several pictures in one texture", "{ \"sheet\": { \"columns\": 2, \"rows\": 2 } }",
                    List.of(
                    whole("sheet.columns", "1", 1f, 64f, "pictures side by side"),
                    whole("sheet.rows", "1", 1f, 64f, "pictures one above the other"),
                    whole("sheet.frames", null, 1f, 4096f, "how many there are; all when it is not set"),
                    flag("sheet.random", "each particle keeps one of them"),
                    number("sheet.perSecond", "0", 0f, 240f, "pictures a second; 0 shows each once over its life"))),
            new Module("Forces", "What moves particles on their way", "{ \"gravity\": 9.8 }", List.of(
                    number("gravity", "0", NONE, 0f, "metres a second faster downwards in each second; below 0 rises"),
                    number("drag", "0", 0f, 0f, "share of the speed that is lost in a second"),
                    number("wind", "0", 0f, 1f, "how much of the game's wind they take"),
                    number("wander", "0", 0f, 0f, "how much they stray, in metres a second"),
                    number("floor", null, NONE, 0f, "they end this far above or below the effect"))),
            new Module("Turbulence", "A flow that stirs them", "{ \"turbulence\": { \"strength\": 2 } }", List.of(
                    number("turbulence.strength", "0", 0f, 0f, "how strong"),
                    number("turbulence.scale", "2", 0.01f, 0f, "size of the whirls, in metres"),
                    number("turbulence.speed", "1", 0f, 0f, "how fast they change"))),
            new Module("Swirl", "Turns them round the effect", "{ \"swirl\": { \"speed\": 90 } }", List.of(
                    number("swirl.speed", "0", NONE, 0f, "degrees a second"),
                    field("swirl.axis", VECTOR, "[0, 1, 0]", NONE, 0f, "what they turn round"))),
            new Module("Pull", "Draws them to a point, or away", "{ \"pull\": { \"strength\": 5 } }", List.of(
                    number("pull.strength", "0", NONE, 0f,
                            "metres a second faster in each second; below 0 pushes away"),
                    field("pull.to", VECTOR, "[0, 0, 0]", NONE, 0f, "from the effect, in metres"),
                    number("pull.end", "0", 0f, 0f, "they end this near to it, in metres"))),
            new Module("Collision", "What they hit", "{ \"collide\": { \"with\": \"ground\" } }", List.of(
                    field("collide.with", TEXT, "\"ground\"", 0f, 0f,
                            "ground, plane, or a name that the game gave to collideWith"),
                    number("collide.height", "0", NONE, 0f, "of the plane"),
                    word("collide.then", "bounce", "what they do then", "bounce", "stick", "die"),
                    number("collide.bounce", "0.4", 0f, 1f, "share of the speed that comes back"),
                    number("collide.friction", "0.2", 0f, 1f, "share that is lost along the ground"),
                    number("collide.radius", "0.02", 0f, 10f, "how thick they are, in metres"),
                    whole("collide.hits", null, 1f, 10_000f, "they end after so many; not set is never"))),
            event("On birth", "onBirth", "When a particle begins"),
            event("On hit", "onHit", "When a particle hits something; needs Collision"),
            event("On death", "onDeath", "When a particle ends"),
            new Module("Light", "One point light for all of them", "{ \"light\": { \"color\": \"#ffb060\" } }", List.of(
                    field("light.color", COLOR, "\"#ffffff\"", 0f, 0f, "its colour"),
                    number("light.intensity", "10", 0f, 0f, "how bright; it follows how many particles there are"),
                    number("light.range", "4", 0.01f, 0f, "metres"),
                    number("light.flicker", "0", 0f, 1f, "how much it changes"))),
            new Module("Trail", "Each particle leaves a trail", "{ \"trail\": { \"seconds\": 0.3 } }", trail()));

    private EffectFields() {
    }

    private static List<Field> trail() {
        List<Field> out = new ArrayList<>();
        for (Field f : TRAIL.subList(0, 10)) {   // not what is of beams
            out.add(new Field("trail." + f.path, f.kind, f.standard, f.min, f.max, f.help, f.words));
        }
        return out;
    }

    private static Module event(String title, String key, String help) {
        return new Module(title, help, "{ \"" + key + "\": { \"chance\": 1 } }", List.of(
                field(key + ".start", EMITTER, null, 0f, 0f, "another emitter, whose bursts come there"),
                asset(key + ".sound", "sound", "played there"),
                number(key + ".volume", "1", 0f, 1f, "of the sound"),
                number(key + ".chance", "1", 0f, 1f, "how often it happens: 1 is always"),
                asset(key + ".decal.texture", "texture", "left on what is there"),
                number(key + ".decal.size", "0.5", 0.001f, 1000f, "of the mark, in metres"),
                number(key + ".decal.lifetime", "10", 0.01f, 0f, "seconds that the mark stays"),
                field(key + ".decal.color", COLOR, "\"#ffffff\"", 0f, 0f, "of the mark")));
    }

    private static Field field(String path, Kind kind, String standard, float min, float max, String help) {
        return new Field(path, kind, standard, min, max, help, List.of());
    }

    private static Field number(String path, String standard, float min, float max, String help) {
        return field(path, NUMBER, standard, min, max, help);
    }

    private static Field whole(String path, String standard, float min, float max, String help) {
        return field(path, WHOLE, standard, min, max, help);
    }

    private static Field flag(String path, String help) {
        return field(path, FLAG, "false", 0f, 0f, help);
    }

    private static Field word(String path, String standard, String help, String... words) {
        return new Field(path, WORD, "\"" + standard + "\"", 0f, 0f, help, List.of(words));
    }

    private static Field asset(String path, String type, String help) {
        return new Field(path, ASSET, null, 0f, 0f, help, List.of(type));
    }

    /** Whether a field means something with the emitter's other values. */
    static boolean matters(Field f, JsonValue emitter) {
        String shape = word(emitter, "shape.type", "point");
        String draw = word(emitter, "draw", "facing");
        return switch (f.path) {
            case "shape.radius" -> Set.of("ball", "halfBall", "cone", "ring").contains(shape);
            case "shape.angle" -> shape.equals("cone");
            case "shape.size" -> shape.equals("box");
            case "shape.length" -> shape.equals("line");
            case "shape.width" -> shape.equals("ring");
            case "shape.model" -> shape.equals("model");
            case "shape.from" -> !shape.equals("point");
            case "stretch" -> draw.equals("stretched");
            case "model", "material" -> draw.equals("model");
            case "texture", "blend", "soft", "sort", "lit" -> !draw.equals("model") && !draw.equals("none");
            case "collide.height" -> word(emitter, "collide.with", "ground").equals("plane");
            case "collide.bounce", "collide.friction" -> word(emitter, "collide.then", "bounce").equals("bounce");
            default -> !f.path.contains(".decal.") || f.path.endsWith(".texture")
                    || EffectDocument.value(emitter, f.path.substring(0, f.path.indexOf('.')) + ".decal") != null;
        };
    }

    private static String word(JsonValue emitter, String path, String standard) {
        JsonValue v = EffectDocument.value(emitter, path);
        return v == null || !v.isString() ? standard : v.asString();
    }
}
