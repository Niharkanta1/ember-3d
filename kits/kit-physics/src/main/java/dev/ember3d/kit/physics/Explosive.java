package dev.ember3d.kit.physics;

import dev.ember3d.core.PublicApi;

/**
 * A prop that explodes (F3-088), such as a barrel: when its {@code Health} reaches 0, or it breaks by a strike
 * (F3-087), it explodes after {@link #fuse} seconds with the named values of {@link #explosion}, centred where it is
 * then, and is gone. Fuses only start from damage or a break, so a chain of barrels ripples out and ends.
 *
 * <pre>{@code "Explosive": { "explosion": "explosion.barrel", "fuse": 0.15 } }</pre>
 */
@PublicApi
public final class Explosive {

    /** Seconds from 0 health to the blast. */
    public float fuse = 0.15f;
    /** The ID of the named values, as given to {@link Explosions#define} or found by {@link Explosions#defineAll}. */
    public String explosion;

    /** Runtime: its fuse is burning. */
    boolean lit;
    /** Runtime: its explosion was looked up. */
    boolean checked;
}
