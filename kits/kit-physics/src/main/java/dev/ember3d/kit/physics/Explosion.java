package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import java.util.Locale;

/**
 * What an explosion does (F3-088): a request for {@link Explosions#explode}, which copies it, so one instance can be
 * reused; or named values from {@code explosions/*.explosion.json}, which barrels and grenades share. The push and
 * the damage are full at the centre and fall to nothing at {@link #radius}.
 *
 * <pre>{@code
 * Explosion blast = new Explosion();
 * blast.centre.set(x, y, z);
 * blast.owner = player;
 * explosions.explode(blast);
 * }</pre>
 */
@PublicApi
public final class Explosion {

    /** How the push and the damage fall from the centre (1) to the radius (0). */
    public enum Falloff {
        /** In a straight line: half at half the radius. */
        LINEAR,
        /** By the square of what is left: a quarter at half the radius. */
        QUADRATIC
    }

    /** World position, metres. */
    public final Vector3 centre = new Vector3();
    /** Metres; more than 0. */
    public float radius = 5f;
    /** The push at the centre, newton-seconds. */
    public float push = 400f;
    /** The share of the push turned upward, 0 to 1. */
    public float upward = 0.3f;
    /** Health points at the centre. */
    public float damage = 60f;
    public Falloff falloff = Falloff.LINEAR;
    /** The share of push and damage that reaches what is behind static ground or a wall, 0 to 1. */
    public float coverShare = 0.25f;
    /** Who set it off, for {@code Damaged} and {@code Noise}; {@link World#NONE} for nobody. */
    public int owner = World.NONE;
    /** The layers it reaches. */
    public int mask = ~0;
    /** A particle effect at the centre, or null. */
    public String effect;
    /** A positional sound at the centre, or null. */
    public String sound;
    /** Camera trauma right by the centre, 0 to 1; less further off. */
    public float shake = 0.4f;

    /** Copies every value of {@code other} into this one and returns it. */
    public Explosion set(Explosion other) {
        centre.set(other.centre);
        radius = other.radius;
        push = other.push;
        upward = other.upward;
        damage = other.damage;
        falloff = other.falloff;
        coverShare = other.coverShare;
        owner = other.owner;
        mask = other.mask;
        effect = other.effect;
        sound = other.sound;
        shake = other.shake;
        return this;
    }

    /** What is left of the push and damage at {@code distance} metres from the centre: 1 there, 0 at the radius. */
    public float falloff(float distance) {
        float left = 1f - Math.max(0f, distance) / radius;
        if (left <= 0f) {
            return 0f;
        }
        return falloff == Falloff.QUADRATIC ? left * left : left;
    }

    /**
     * Reads named values: {@code radius}, {@code push}, {@code upward}, {@code damage}, {@code falloff} ("linear" or
     * "quadratic"), {@code coverShare}, {@code mask}, {@code effect}, {@code sound} and {@code shake}; the others keep
     * their defaults.
     *
     * @param where the file, for the messages
     * @throws IllegalArgumentException for an unknown key, a wrong value or a radius of 0 or less
     */
    public static Explosion parse(JsonValue json, String where) {
        Explosion e = new Explosion();
        for (JsonValue v = json.child; v != null; v = v.next) {
            switch (v.name) {
                case "radius" -> e.radius = number(v, where);
                case "push" -> e.push = number(v, where);
                case "upward" -> e.upward = number(v, where);
                case "damage" -> e.damage = number(v, where);
                case "coverShare" -> e.coverShare = number(v, where);
                case "shake" -> e.shake = number(v, where);
                case "mask" -> e.mask = (int) v.asLong();
                case "effect" -> e.effect = v.asString();
                case "sound" -> e.sound = v.asString();
                case "falloff" -> {
                    try {
                        e.falloff = Falloff.valueOf(v.asString().toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ex) {
                        throw new IllegalArgumentException(where + ": falloff must be \"linear\" or \"quadratic\", not \""
                                + v.asString() + "\"");
                    }
                }
                default -> throw new IllegalArgumentException(where + ": unknown key \"" + v.name + "\"");
            }
        }
        if (!(e.radius > 0f)) {
            throw new IllegalArgumentException(where + ": radius must be more than 0, not " + e.radius);
        }
        return e;
    }

    private static float number(JsonValue v, String where) {
        if (!v.isNumber()) {
            throw new IllegalArgumentException(where + ": " + v.name + " must be a number");
        }
        return v.asFloat();
    }
}
