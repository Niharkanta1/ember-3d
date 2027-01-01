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

    /** Whose input it hears, 0 to 3, when its system was made with {@code PlayerInputs} (F3-180). */
    public int seat;
    /** A 2D axis in {@code input.json}. */
    public String moveAxis = "move";
    /** The way in the world that right on the axis goes, for a side view; zero goes by the camera. */
    public final Vector3 sideAxis = new Vector3();
    /**
     * Drops through a one-way body and lets go of a ledge (F3-065); an action in {@code input.json}, which may be
     * missing there. In a side view the stick held down with jump drops too, and the stick alone lets go of a ledge.
     */
    public String dropAction = "drop";
    /** The player cannot steer: the character is told to stand. */
    public boolean locked;
}
