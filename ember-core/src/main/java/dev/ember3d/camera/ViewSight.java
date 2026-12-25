package dev.ember3d.camera;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * What one aims through on a {@link ViewModel} (F3-163), a component beside it. Aimed, the weapon is held so that
 * {@link #place} is right before the eye. {@link ViewModelSystem#aim} says where a shot goes: through the front sight, the
 * dot or the cross as they are seen now, also while the weapon sways.
 *
 * <p>The glass is a part of the weapon's model whose material has the shader {@code ember.sight} (a dot) or
 * {@code ember.scope}; {@link ViewSightSystem} gives it the dot's place or the picture. Metres in the model's own space:
 * x to its left, y up, z to its front.
 */
@PublicApi
public final class ViewSight {

    public enum Kind {
        /** A notch and a post. */
        IRON,
        /** A lit dot that is as far away as the world. */
        DOT,
        /** A second, enlarged picture of the world. */
        SCOPE
    }

    public Kind kind = Kind.IRON;
    /** Of a {@link Kind#SCOPE}: how many times larger things are in the glass than beside it. */
    public float zoom = 1f;
    /** From the eye to {@link #place} when aimed. */
    public float eyeDistance = 0.06f;
    /** The middle of the notch or of the glass. */
    public final Vector3 place = new Vector3(0f, 0.08f, 0f);
    /** The tip of the post, for {@link Kind#IRON}. */
    public final Vector3 front = new Vector3(0f, 0.08f, 0.4f);
    /** Half the width of the glass of a {@link Kind#SCOPE}. */
    public float radius = 0.017f;
    /** The longer side of the scope's picture in pixels. */
    public int pixels = 720;
    /** Of a {@link Kind#SCOPE}: aimed by more than this, its picture is drawn. */
    public float from = 0.6f;

    /** Written: where the shot goes on the screen, from 0 to 1 from the bottom left. */
    public float x = 0.5f;
    public float y = 0.5f;
}
