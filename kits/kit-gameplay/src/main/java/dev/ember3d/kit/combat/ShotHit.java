package dev.ember3d.kit.combat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/** What a shot met first (F3-084), written by {@link ShotQueries}. */
@PublicApi
public final class ShotHit {

    public int entity = World.NONE;
    /** The place hit, on the surface. */
    public final Vector3 point = new Vector3();
    /** Out of the surface, length 1. */
    public final Vector3 normal = new Vector3();
    /** How far the shot went, in metres. */
    public float distance;
}
