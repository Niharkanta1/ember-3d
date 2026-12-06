package dev.ember3d.particles;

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

    /** Names an effect, replacing any effect of that name. */
    void define(String name, ParticleEffect effect);

    /** The effect of that name, or null. */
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
}
