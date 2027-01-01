package dev.ember3d.kit.interaction;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;

/** An entity that uses {@link Interactable}s with an input action (F3-047): the player. */
@PublicApi
public final class Interactor {

    /** Whose input it hears, 0 to 3, when its system was made with {@code PlayerInputs} (F3-180). */
    public int seat;
    public String action = "interact";
    /** Runtime: the interactable in focus, or {@code World.NONE}. */
    public int focus = World.NONE;
    /** Runtime: 0-1 while a hold interaction is held. */
    public float hold;
    /** Runtime: the hold fired; waits for the action's release. */
    public boolean holdDone;
}
