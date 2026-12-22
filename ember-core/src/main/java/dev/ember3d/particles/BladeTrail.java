package dev.ember3d.particles;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * The surface that a blade passes over (F3-121), between two points of an entity or of a bone, while {@link #active}.
 * A fast swing is drawn as a curve. Needs a {@link TrailSystem} in the scene.
 */
@PublicApi
public final class BladeTrail {

    /** The ID of a trail file, a name from code, or a built-in one. */
    public String style = "ember.blade";
    /** A bone of the entity's model, such as the hand; null is the entity itself. */
    @FieldHelp("of the model; empty: the entity")
    public String bone;
    /** Where the blade begins, from the entity or the bone and in its directions, in metres. */
    public final Vector3 base = new Vector3();
    /** Where the blade ends. */
    public final Vector3 tip = new Vector3(0f, 0f, 1f);
    /** Set it while the blade cuts, for example by the attack's animation events. */
    public boolean active;

    final Trail.Followed followed = new Trail.Followed();
}
