package dev.ember3d.games.tumble.weapon;

/**
 * A grenade of the lobber gun (F3-093): a bouncing body with one point of {@code Health} and an {@code Explosive}
 * (F3-088); {@link GrenadeSystem} sets it off {@link #fuse} seconds after the throw, which the
 * {@link Arsenal} sets to the lob's flight and a short settle.
 */
public final class Grenade {
    /** Seconds from the throw until it goes off. */
    public float fuse = 2.5f;
    /** Seconds since the throw. */
    public float age;
}
