package dev.ember3d.particles;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A steady source of particles on an entity (F3-031): {@link ParticleEmitterSystem} emits {@link #rate} particles a
 * second of the defined effect {@link #effect} at the entity's world position plus the offset, towards the direction
 * (both in world space).
 */
@PublicApi
public final class ParticleEmitter {

    /** The name of an effect defined with {@link Particles#define}, or the ID of an effect file (F3-074). */
    public String effect;
    /** Particles per second. */
    @FieldHelp(value = "particles in a second", min = 0f)
    public float rate = 10f;
    /** Emits while true. */
    public boolean active = true;
    /** Offset from the entity's position, metres, world space. */
    public float offsetX;
    public float offsetY;
    public float offsetZ;
    /** The direction particles are thrown towards, world space (any length; zero means up). */
    public float directionX;
    public float directionY = 1f;
    public float directionZ;

    /** The fraction of a particle carried over to the next frame. */
    float carry;
}
