package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/** What a character met in a step of a {@link CharacterBackend} (F3-064). */
@PublicApi
public final class CharacterMove {

    /** It stands on ground that is not too steep. */
    public boolean grounded;
    /** It touches ground that is too steep to stand on. */
    public boolean sliding;
    /** The entity it stands on or slides down, or {@link World#NONE}. */
    public int ground = World.NONE;
    /** Out of the ground, length 1; straight up without ground. */
    public final Vector3 groundNormal = new Vector3(0f, 1f, 0f);
    /** How fast the ground moves under the feet, in metres per second. */
    public final Vector3 groundVelocity = new Vector3();
    /** Degrees around Y that the ground turned it in this step. */
    public float turned;
    /** The way it went in metres, without what the ground carried it. */
    public final Vector3 moved = new Vector3();
    /** The entity of a wall it touches, or {@link World#NONE}. */
    public int wall = World.NONE;
    /** Out of the wall; zero without one. */
    public final Vector3 wallNormal = new Vector3();
    /** Something above stopped it. */
    public boolean ceiling;
    /** The platform that presses into it and that it cannot get away from, or {@link World#NONE}. */
    public int crushedBy = World.NONE;
}
