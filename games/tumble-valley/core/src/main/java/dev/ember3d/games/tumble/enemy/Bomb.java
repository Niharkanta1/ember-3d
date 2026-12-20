package dev.ember3d.games.tumble.enemy;

/**
 * A Lobber's bomb (F3-092): a small {@code Explosive} body with one point of {@code Health}, so a shot sets it off in
 * the air; on the ground it goes off by itself after {@link #fuse} seconds. {@link BombSystem} burns the fuse.
 */
public final class Bomb {
    /** Seconds from the throw until it goes off by itself. */
    public float fuse = 2.4f;
    /** Seconds since the throw. */
    public float age;
}
