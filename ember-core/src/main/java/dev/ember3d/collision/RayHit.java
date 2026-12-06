package dev.ember3d.collision;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * The first hit of a ray or circle cast (F3-023), filled by {@link Collision#raycast} and
 * {@link Collision#circleCast}. For a circle cast, {@link #x}, {@link #z} is the circle's centre when it touches.
 */
@PublicApi
public final class RayHit {

    /** The entity hit, or {@link World#NONE}. */
    public int entity = World.NONE;
    /** Distance along the (normalised) direction, metres; 0 when the cast starts inside. */
    public float distance;
    public float x;
    public float z;
    /** The direction out of the surface hit (unit length; against the direction when it started inside). */
    public float normalX;
    public float normalZ;
}
