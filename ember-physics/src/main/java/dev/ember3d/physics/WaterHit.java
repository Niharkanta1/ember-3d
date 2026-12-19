package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/** What {@link Physics#waterAt} found (F3-082); make one and use it again. */
@PublicApi
public final class WaterHit {

    /** The entity of the {@link Water}. */
    public int water = World.NONE;
    /** The height of its surface in the world, in metres. */
    public float level;
    /** Metres from the surface down to the point asked for. */
    public float depth;
    /** Its current in metres per second. */
    public final Vector3 flow = new Vector3();
}
