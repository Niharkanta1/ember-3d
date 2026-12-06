package dev.ember3d.render;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/** The result of {@link Picking#pick}: the entity hit, how far along the ray, and where (F3-020). Reuse one. */
@PublicApi
public final class PickHit {

    /** The entity hit, or {@link World#NONE}. */
    public int entity = World.NONE;
    /** Metres along the ray from its origin (the ray's direction has length 1). */
    public float distance;
    /** Where the ray meets the entity's box, in world space. */
    public final Vector3 point = new Vector3();

    /** Forgets the hit: no entity, distance 0, point at the origin. Returns this. */
    public PickHit clear() {
        entity = World.NONE;
        distance = 0f;
        point.setZero();
        return this;
    }

    @Override
    public String toString() {
        return entity == World.NONE ? "no hit" : "entity " + entity + " at " + distance + " m " + point;
    }
}
