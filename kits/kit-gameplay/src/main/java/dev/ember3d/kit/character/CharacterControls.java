package dev.ember3d.kit.character;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * Steers an entity's {@link CharacterController} from an input axis (F3-064). Up on the axis is away from the camera,
 * from behind, from above or from anywhere; with {@link #sideAxis} right on the axis is along it, for a side view.
 * {@link CharacterControlsSystem} reads it.
 */
@PublicApi
public final class CharacterControls {

    /** A 2D axis in {@code input.json}. */
    public String moveAxis = "move";
    /** The way in the world that right on the axis goes, for a side view; zero goes by the camera. */
    public final Vector3 sideAxis = new Vector3();
    /** The player cannot steer: the character is told to stand. */
    public boolean locked;
}
