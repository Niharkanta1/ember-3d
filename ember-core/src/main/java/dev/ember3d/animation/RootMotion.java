package dev.ember3d.animation;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Lets clips move the entity (F3-068), a component beside its {@link Animator}: a dodge goes exactly as far as the clip
 * shows. Which clips do so says the model's clip file ({@code "rootMotion": true}). Their movement is taken out of the
 * picture and written here, for each fixed step, by the {@link RootMotionSystem}. The {@code CharacterController} of
 * the gameplay kit uses it by itself; other games move the entity by {@link #step} and {@link #turn} while
 * {@link #active}. From data: {@code "RootMotion": {}}.
 */
@PublicApi
public final class RootMotion {

    /** The bone whose movement it is; null: the clip file's {@code root}, or the topmost bone of the skin. */
    public String bone;
    /** Whether up and down belong to it too; otherwise gravity goes on and the clip's rise stays in the picture. */
    public boolean vertical;

    /**
     * Written every fixed step: the movement of this step in metres, with the entity's scale, in the entity's own space
     * (+Z forward) after it has turned by {@link #turn}. A movement of one step: use it in {@code FIXED}.
     */
    public final Vector3 step = new Vector3();
    /** Written every fixed step: the turn of this step around Y, in degrees. */
    public float turn;
    /** Written every fixed step: a clip with root motion played in it. */
    public boolean active;
}
