package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.particles.ParticleEffect;
import java.util.List;

/**
 * Reads an effect file, {@code *.effect.json} (F3-074): the fields of {@link ParticleEffect}, with a pair where it has
 * two of them. What is left out has the field's default.
 */
final class EffectFile {

    static final int VERSION = 1;
    private static final String KEYS = "version, texture, additive, count, lifetime, speed, spread, gravity, drag, "
            + "size, colors, randomRotation, spin, stretch, windShare, wander, fadeIn, floor";

    private final List<String> problems;

    private EffectFile(List<String> problems) {
        this.problems = problems;
    }

    /** The effect; null when the file has problems, which are all added to {@code problems}. */
    static ParticleEffect read(JsonValue root, List<String> problems) {
        int before = problems.size();
        if (root == null || !root.isObject()) {
            problems.add("must be an object ({ \"version\": 1, ... })");
            return null;
        }
        ParticleEffect effect = new ParticleEffect();
        EffectFile file = new EffectFile(problems);
        boolean versioned = false;
        for (JsonValue v = root.child; v != null; v = v.next) {
            versioned |= v.name.equals("version");
            file.key(v, effect);
        }
        if (!versioned) {
            problems.add("\"version\" is required (a whole number; current is " + VERSION + ")");
        }
        return problems.size() > before ? null : effect;
    }

    private void key(JsonValue v, ParticleEffect e) {
        float inf = Float.MAX_VALUE;
        switch (v.name) {
            case "version" -> {
                if (!v.isLong() || v.asLong() != VERSION) {
                    problems.add("version " + v.asString() + " is not supported (there are 1 and "
                            + EffectReader.VERSION + ")");
                }
            }
            case "texture" -> {
                if (v.isString() && !v.asString().isBlank()) {
                    e.texture = v.asString();
                } else if (!v.isNull()) {
                    problems.add("\"texture\" must be the asset ID of a texture, or null for the soft dot");
                }
            }
            case "additive" -> e.additive = bool(v, e.additive);
            case "randomRotation" -> e.randomRotation = bool(v, e.randomRotation);
            case "count" -> {
                if (v.isLong() && v.asLong() >= 0 && v.asLong() <= ParticlePool.MAX_CAPACITY) {
                    e.count = v.asInt();
                } else {
                    problems.add("\"count\" must be a whole number from 0 to " + ParticlePool.MAX_CAPACITY);
                }
            }
            case "lifetime" -> {
                e.minLifetime = first(v, 0.001f, inf, e.minLifetime);
                e.maxLifetime = second(v, 0.001f, inf, e.maxLifetime);
                ordered(v);
            }
            case "speed" -> {
                e.minSpeed = first(v, 0f, inf, e.minSpeed);
                e.maxSpeed = second(v, 0f, inf, e.maxSpeed);
                ordered(v);
            }
            case "spin" -> {
                e.minSpin = first(v, -inf, inf, e.minSpin);
                e.maxSpin = second(v, -inf, inf, e.maxSpin);
                ordered(v);
            }
            case "size" -> {
                e.startSize = first(v, 0f, inf, e.startSize);
                e.endSize = second(v, 0f, inf, e.endSize);
            }
            case "colors" -> colors(v, e);
            case "spread" -> e.spread = number(v, 0f, 180f, e.spread);
            case "gravity" -> e.gravity = number(v, -inf, inf, e.gravity);
            case "drag" -> e.drag = number(v, 0f, inf, e.drag);
            case "stretch" -> e.stretch = number(v, 0f, inf, e.stretch);
            case "windShare" -> e.windShare = number(v, 0f, 1f, e.windShare);
            case "wander" -> e.wander = number(v, 0f, inf, e.wander);
            case "fadeIn" -> e.fadeIn = number(v, 0f, 1f, e.fadeIn);
            case "floor" -> e.floor = number(v, -inf, inf, e.floor);
            default -> problems.add("unknown key \"" + v.name + "\" (known: " + KEYS + ")");
        }
    }

    private boolean bool(JsonValue v, boolean standard) {
        if (!v.isBoolean()) {
            problems.add("\"" + v.name + "\" must be true or false");
            return standard;
        }
        return v.asBoolean();
    }

    private float number(JsonValue v, float min, float max, float standard) {
        if (!v.isNumber()) {
            problems.add("\"" + v.name + "\" must be a number");
            return standard;
        }
        return within(v, v.name, min, max, standard);
    }

    private float within(JsonValue v, String name, float min, float max, float standard) {
        float n = v.asFloat();
        if (n >= min && n <= max) {
            return n;
        }
        String range = max == Float.MAX_VALUE ? min == 0f ? "0 or more" : min > 0f ? "above 0" : "a number"
                : "from " + min + " to " + max;
        problems.add("\"" + name + "\" must be " + range + " (was " + v.asString() + ")");
        return standard;
    }

    private boolean pair(JsonValue v) {
        return v.isArray() && v.size == 2 && v.child.isNumber() && v.child.next.isNumber();
    }

    private float first(JsonValue v, float min, float max, float standard) {
        if (!pair(v)) {
            problems.add("\"" + v.name + "\" must be two numbers ([a, b])");
            return standard;
        }
        return within(v.child, v.name, min, max, standard);
    }

    private float second(JsonValue v, float min, float max, float standard) {
        return pair(v) ? within(v.child.next, v.name, min, max, standard) : standard;
    }

    private void ordered(JsonValue v) {
        if (pair(v) && v.child.asFloat() > v.child.next.asFloat()) {
            problems.add("\"" + v.name + "\" must have the smaller number first (was " + v.child.asString() + ", "
                    + v.child.next.asString() + ")");
        }
    }

    private void colors(JsonValue v, ParticleEffect e) {
        if (!v.isArray() || v.size != 2 || !color(v.child, e.startColor) || !color(v.child.next, e.endColor)) {
            problems.add("\"colors\" must be two colours ([\"#rrggbb\", \"#rrggbbaa\"])");
        }
    }

    private static boolean color(JsonValue v, Color out) {
        if (!v.isString() || !v.asString().matches("#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) {
            return false;
        }
        Color.valueOf(v.asString(), out);
        return true;
    }
}
