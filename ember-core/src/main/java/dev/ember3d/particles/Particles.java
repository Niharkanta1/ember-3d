package dev.ember3d.particles;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * The particle pool (F3-031), available as {@code context.particles()}. Bursts and emissions take a point and a
 * direction (any length; zero means up) and return how many particles were emitted. Particles move while the world is
 * drawn, by the scaled frame delta (so they freeze while the game is paused), and are cleared when the scene's world
 * changes. When the pool is full, new particles are dropped and counted in {@link #dropped()}.
 *
 * <p>Nothing here allocates per call: arguments are primitives, slots are reused and names are looked up in a map.
 */
@PublicApi
public interface Particles {

    /**
     * Names an effect, replacing any effect of that name.
     *
     * @throws IllegalArgumentException for the name of an effect file, or of one of the engine's effects
     */
    void define(String name, ParticleEffect effect);

    /** The effect of that name: one defined here, a file's ({@code effect.<name>}) or the engine's; or null. */
    ParticleEffect effect(String name);

    /** Emits {@code effect.count} particles at (x, y, z) towards the direction. */
    int burst(ParticleEffect effect, float x, float y, float z, float dirX, float dirY, float dirZ);

    /** As {@link #burst(ParticleEffect, float, float, float, float, float, float)} with a defined effect. */
    int burst(String name, float x, float y, float z, float dirX, float dirY, float dirZ);

    /** Emits {@code count} particles of the effect at (x, y, z) towards the direction. */
    int emit(ParticleEffect effect, float x, float y, float z, float dirX, float dirY, float dirZ, int count);

    /**
     * As {@link #emit(ParticleEffect, float, float, float, float, float, float, int)} with a defined effect; an
     * unknown name is logged once and emits nothing.
     */
    int emit(String name, float x, float y, float z, float dirX, float dirY, float dirZ, int count);

    /**
     * Plays an effect file (F3-120), such as {@code "effect.campfire"}: all its emitters, until they are done or
     * {@link #stop} is called. It ends with the scene's world.
     *
     * <pre>{@code
     * int fire = context.particles().play("effect.campfire", x, y, z);
     * context.particles().stop(fire);      // no new flames; the last ones burn out
     * }</pre>
     *
     * @return a handle for the other methods; 0 when nothing was started: the effect is unknown (said once), or too far
     *     from the camera and over before anyone comes near. Handles are never used again, so an old one is harmless
     */
    int play(String effect, float x, float y, float z);

    /** As {@link #play(String, float, float, float)}, with the effect's up along a direction of any length. */
    int play(String effect, Vector3 position, Vector3 direction);

    /** Moves an effect that plays; its next particles spread over the way. */
    void move(int handle, float x, float y, float z);

    /**
     * As {@link #move}, with the effect's turn, speed and size, for something that calls it in every frame: when the
     * calls end, the effect is stopped. {@link EffectSource} does this.
     */
    void follow(int handle, Vector3 position, Quaternion turn, float speed, float scale);

    /** Makes no new particles for an effect; those that are there live to their end. */
    void stop(int handle);

    /** Ends an effect at once, with all its particles. */
    void remove(int handle);

    /** Whether an effect still makes particles or has any. */
    boolean isPlaying(int handle);

    /** How many effects play. */
    int effects();

    /** Particles of the effects that play; {@link #count()} has the others. */
    int effectParticles();

    /** Makes a trail or beam style of code known by a name (F3-121); a file, {@code *.trail.json}, has its ID. */
    void defineTrail(String name, TrailStyle style);

    /**
     * Draws a beam for a moment (F3-121), such as a stroke of lightning; it fades over {@code seconds}. The engine has
     * {@code "ember.lightning"} and {@code "ember.laser"}. One that lasts is a {@link Beam}.
     *
     * @return a handle, or 0 when there is no such style (said once)
     */
    int beam(String style, Vector3 from, Vector3 to, float seconds);

    /** For tools that show effects while they are made. */
    EffectPreview preview();

    /** How many trails and beams there are. */
    int trails();

    /**
     * Gives this scene's effects something to hit (F3-120), for emitters with {@code "collide": { "with": name }}.
     * It goes with the scene's world. The ground and planes need none.
     *
     * @param collider null takes it away
     */
    void collideWith(String name, ParticleCollider collider);

    /** Removes every particle. */
    void clear();

    /** Live particles. */
    int count();

    /** Particles at most (2 048 at start). */
    int capacity();

    /** Sets the most particles, 1 to 16 384; live particles beyond it are removed. */
    void setCapacity(int capacity);

    /** Particles not emitted because the pool was full, since the start. */
    long dropped();

    /** Restarts the pool's random numbers from a seed, so the same calls give the same particles. */
    void setSeed(long seed);

    /**
     * Fills a box of 16 x 10 x 16 metres around what the camera looks at with an effect that falls (F3-074): dust,
     * leaves, rain, snow. The engine has {@code ember.dust}, {@code ember.leaves}, {@code ember.rain},
     * {@code ember.snow} and {@code ember.fireflies}. The particles are on their own, so they never take a burst's
     * place. Better than calling this: name the effect under {@code "air"} in an environment file.
     *
     * <p>Replaces the surrounding effect of that name; 0 takes it away over its lifetime. It ends with the scene's
     * world, also when another scene is put on top; an environment's stays.
     *
     * @param amount how many are alive at once, at a density of 1
     */
    void surround(String effect, int amount);

    /**
     * As {@link #surround(String, int)}.
     *
     * @param box the box's width, height and depth in metres; it does not turn with the camera
     * @param direction the way the particles fly, in the world; of any length
     */
    void surround(String effect, int amount, Vector3 box, Vector3 direction);

    /**
     * The wind in metres per second, for effects with a {@link ParticleEffect#windShare}; may be written. An
     * environment that has a wind writes it every frame. Gusts come on top and are not in it.
     */
    Vector3 wind();

    /** How far gusts change the wind's speed, as a share of it, from 0 to 1; 0.3 at first. */
    void setGusts(float share);

    /**
     * The share of the surrounding particles that is drawn, from 0 to 1, for a setting in the game: 0.4 on Android and
     * 1 on desktop at first. Bursts and emitters are not changed.
     */
    void setDensity(float share);

    /** What {@link #setDensity} set. */
    float density();
}
