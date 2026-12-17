package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/** What {@link CharacterBackend#cast} met first (F3-064). */
@PublicApi
public final class CharacterHit {

    public int entity = World.NONE;
    /** How far the ball went, in metres. */
    public float distance;
    public final Vector3 point = new Vector3();
    /** Out of the surface, length 1. */
    public final Vector3 normal = new Vector3();
}
