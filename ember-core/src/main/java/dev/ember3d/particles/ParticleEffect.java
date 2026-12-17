package dev.ember3d.particles;

import com.badlogic.gdx.graphics.Color;
import dev.ember3d.core.PublicApi;

/**
 * One kind of particle and how a burst of it is thrown (F3-031): texture and blending, how many, how fast, how long,
 * size and colour over life. Made once (at load) and passed to {@link Particles#burst} or named with
 * {@link Particles#define}; or a file, {@code *.effect.json}, whose ID is its name (F3-074). Values are copied into each particle when it is emitted, so later edits change only new
 * particles.
 *
 * <pre>{@code
 * ParticleEffect sparks = new ParticleEffect().setColors(new Color(1f, 0.8f, 0.3f, 1f), new Color(1f, 0.2f, 0f, 0f))
 *         .setSizes(0.12f, 0.02f).setSpeed(4f, 9f).setLifetime(0.2f, 0.45f);
 * }</pre>
 */
@PublicApi
public final class ParticleEffect {

    /** The manifest ID of a {@code "texture"} asset, {@code "ember.leaf"}, or null for the built-in soft round dot. */
    public String texture;
    /** True: added to the colour behind (sparks, flashes); false: alpha blended (smoke, debris). */
    public boolean additive = true;
    /** Particles per {@link Particles#burst}. */
    public int count = 12;
    /** Seconds each particle lives, chosen at random between the two. */
    public float minLifetime = 0.4f;
    public float maxLifetime = 0.7f;
    /** Starting speed in m/s, chosen at random between the two. */
    public float minSpeed = 2f;
    public float maxSpeed = 5f;
    /** Degrees from the burst's direction a particle may fly off at; 180 throws in all directions. */
    public float spread = 180f;
    /** Downward pull in m/s². */
    public float gravity;
    /** Fraction of the speed lost per second (0 keeps it; 2 halves it in about a quarter of a second). */
    public float drag;
    /** Size (the quad's side) at birth and at death, in metres; linear in between. */
    public float startSize = 0.25f;
    public float endSize;
    /** Colour at birth and at death, alpha included; linear in between. */
    public final Color startColor = new Color(Color.WHITE);
    public final Color endColor = new Color(1f, 1f, 1f, 0f);
    /** True: each quad starts turned by a random angle about the view direction. */
    public boolean randomRotation = true;
    /** Turning speed in degrees per second, chosen at random between the two. */
    public float minSpin;
    public float maxSpin;
    /** Seconds; above 0 each quad is stretched along its motion by speed × stretch metres (sparks, streaks). */
    public float stretch;
    /** How much of the wind ({@link Particles#wind}) it has (F3-074): 0 none, 1 all. */
    public float windShare;
    /** Speed of a slow drifting to and fro, in m/s. */
    public float wander;
    /** Share of its lifetime, 0 to 1, over which its alpha comes up from 0. */
    public float fadeIn;
    /** It vanishes below this height in the world, in metres: the surface of water, or a floor without holes. */
    public float floor = Float.NEGATIVE_INFINITY;

    /** A white soft dot fading out, 12 per burst in all directions. */
    public ParticleEffect() {
    }

    /** As {@link #ParticleEffect()}, with this texture. */
    public ParticleEffect(String texture) {
        this.texture = texture;
    }

    /** Sets the colours at birth and at death. Returns this. */
    public ParticleEffect setColors(Color start, Color end) {
        startColor.set(start);
        endColor.set(end);
        return this;
    }

    /** Sets the sizes at birth and at death, in metres. Returns this. */
    public ParticleEffect setSizes(float start, float end) {
        startSize = start;
        endSize = end;
        return this;
    }

    /** Sets the range of lifetimes, in seconds. Returns this. */
    public ParticleEffect setLifetime(float min, float max) {
        minLifetime = min;
        maxLifetime = max;
        return this;
    }

    /** Sets the range of starting speeds, in m/s. Returns this. */
    public ParticleEffect setSpeed(float min, float max) {
        minSpeed = min;
        maxSpeed = max;
        return this;
    }
}
