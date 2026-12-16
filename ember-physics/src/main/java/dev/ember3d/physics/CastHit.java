package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/**
 * What a ray or a cast of {@link Physics} hit first (F3-061). Keep one and use it again; a cast that hits nothing
 * leaves it as it is.
 */
@PublicApi
public final class CastHit {

    /** The entity hit, or {@link World#NONE}. */
    public int entity = World.NONE;
    /** How far the ray, or the centre of the shape, went in metres; 0 when it started inside or touching. */
    public float distance;
    /** The place on the surface that was hit. */
    public final Vector3 point = new Vector3();
    /** Out of the surface, towards where the cast came from; length 1. */
    public final Vector3 normal = new Vector3();
}
