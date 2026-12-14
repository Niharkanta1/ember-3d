package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;

/**
 * An item lying in the world (F3-046): taken by the nearest {@link Collector} within {@link #radius}, and flying
 * towards one within {@link #magnetRadius} (0 = no magnet).
 */
@PublicApi
public final class Pickup {
    public String item = "";
    public int count = 1;
    /** Metres (horizontal) within which it is taken; 0 for never on touch (the game takes it, by interaction). */
    public float radius = 0.8f;
    /** Metres within which it flies to a collector; 0 for none. */
    public float magnetRadius = 3f;
    /** Metres per second while flying. */
    public float magnetSpeed = 12f;
}
