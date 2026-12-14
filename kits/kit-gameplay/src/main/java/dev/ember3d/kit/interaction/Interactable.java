package dev.ember3d.kit.interaction;

import dev.ember3d.core.PublicApi;

/** Something the player can use (F3-047): what the prompt says, and when it is in reach. */
@PublicApi
public final class Interactable {
    /** An i18n key, or the text shown when no such key exists ("Use workbench"). */
    public String prompt = "Use";
    /** Metres (horizontal) from the actor within which it can be used. */
    public float range = 1.8f;
    /** Degrees of the actor's facing cone it must be in; 0 for any direction. */
    public float cone;
    /** Higher wins over nearer. */
    public int priority;
    public boolean enabled = true;
    /** Seconds the action must be held; 0 for a press. */
    public float holdSeconds;
    /** Metres above the entity's origin where the prompt floats. */
    public float promptHeight = 1.8f;
}
