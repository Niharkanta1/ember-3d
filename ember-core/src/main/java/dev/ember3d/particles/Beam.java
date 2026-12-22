package dev.ember3d.particles;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/**
 * A beam that lasts (F3-121): a laser, lightning between two poles. It goes from the entity to another one, or to a
 * place of its own. Needs a {@link TrailSystem} in the scene. For one moment, use {@link Particles#beam}.
 */
@PublicApi
public final class Beam {

    /** The ID of a trail file, a name from code, or a built-in one. */
    public String style = "ember.lightning";
    /** Where it begins, from the entity and in its directions, in metres. */
    public final Vector3 offset = new Vector3();
    /** Where it ends; null is {@link #end} from this entity. */
    public EntityRef target;
    /** From the target, or from this entity without one, in its directions. */
    public final Vector3 end = new Vector3();
    public boolean active = true;

    final Trail.Followed followed = new Trail.Followed();
}
