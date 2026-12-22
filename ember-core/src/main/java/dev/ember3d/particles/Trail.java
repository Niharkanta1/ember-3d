package dev.ember3d.particles;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A ribbon behind a moving entity (F3-121): a bullet's streak, a rocket's tail, a tyre's mark. Needs a
 * {@link TrailSystem} in the scene. When the entity goes, its trail stays until it has faded; an entity that jumps
 * ({@code Transform.teleport}) starts a new one.
 */
@PublicApi
public final class Trail {

    /** The ID of a trail file, such as {@code "trail.rocket"}, a name from code, or a built-in one. */
    public String style = "ember.trail";
    /** A bone of the entity's model that the trail follows; null is the entity itself. */
    @FieldHelp("of the model; empty: the entity")
    public String bone;
    /** From the entity or the bone, in its own directions, in metres. */
    public final Vector3 offset = new Vector3();
    /** False lets it fade and leaves nothing behind until it is true again. */
    public boolean active = true;

    final Followed followed = new Followed();

    /** What the system remembers of a component. */
    static final class Followed {
        int handle;
        int jumps;
        String style;
    }
}
