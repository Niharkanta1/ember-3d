package dev.ember3d.kit.physics;

import dev.ember3d.core.PublicApi;

/**
 * How {@link PropBreakSystem} treats pieces of broken props (F3-087). Pieces are on {@link #layer}: leave its bit out
 * of the masks of characters' capsules and of shots, so debris never stops the player and shots pass it.
 */
@PublicApi
public final class PieceSettings {
    /** The layer of the debris pieces, 0 to 31. */
    public static final int DEBRIS = 30;

    /** Pieces at once; when more are made the oldest go first. */
    public int maxPieces = 60;
    /** Seconds a piece lives, fading included. */
    public float pieceLife = 4f;
    /** Seconds at the end of its life over which a piece dissolves (its material's {@code amount}, F3-016). */
    public float fade = 0.8f;
    /** The pieces' layer. */
    public int layer = DEBRIS;
    /** The layers pieces meet; all by default. */
    public int mask = ~0;
    /** Pieces spin up to this fast when they are made, in degrees per second around each axis. */
    public float spin = 240f;
    /** Pieces fly out from the prop's middle this fast, in metres per second, besides the push. */
    public float scatter = 1.5f;
    /** Entities of each piece prefab made ahead of play. */
    public int warm = 0;

    /** {@code mask} without the debris layer: for capsules and shots. */
    public static int withoutDebris(int mask) {
        return mask & ~(1 << DEBRIS);
    }
}
