package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * A door, locked door or exit piece (F3-041), added by {@link Rooms} when its room loads; a prefab may carry one to set
 * {@link #travel} and {@link #speed}. An open door slides down by {@code travel}, so its collider stops blocking.
 */
@PublicApi
public final class Door {
    /** Metres the door slides down when open; at least the collider's height. */
    public float travel = 3f;
    /** Sliding speed in metres per second. */
    public float speed = 6f;
    /** Runtime: the door is opened. */
    public boolean open;
    /** Runtime: held closed by a room fight. */
    public boolean shut;
    /** Runtime: the key tag of a locked door, or null. */
    public String lock;
    /** Runtime: the closed height. */
    public float baseY;
    /** Runtime: 0 closed .. travel open. */
    public float slide;
    /** Runtime: the player was told it is locked and has not walked away since. */
    public boolean warned;
}
