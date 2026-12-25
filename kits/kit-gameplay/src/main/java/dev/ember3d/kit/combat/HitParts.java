package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;

/**
 * Parts of a target by height, on which shots count more or less (F3-129). Heights are metres above its position; what
 * is in no part counts once. The first part that fits is taken.
 *
 * <pre>{@code
 * "HitParts": { "names": ["head", "legs"], "from": [1.45, 0], "to": [1.9, 0.8], "factors": [2, 0.7] }
 * }</pre>
 */
@PublicApi
public final class HitParts {

    public String[] names = {};
    public float[] from = {};
    public float[] to = {};
    /** The damage is multiplied by this and rounded. */
    public float[] factors = {};

    /**
     * Shots lower than this do nothing, in metres above its position (F3-162): one who leans out of cover shows only its
     * upper part, though its capsule reaches the ground. By the game, or by cover.
     */
    public float coveredBelow;

    /** The number of the part at a height above the target's position, or -1. */
    public int at(float height) {
        if (from.length != names.length || to.length != names.length || factors.length != names.length) {
            throw new IllegalStateException("HitParts needs as many from, to and factors as names: " + names.length
                    + " names, " + from.length + " from, " + to.length + " to, " + factors.length + " factors");
        }
        for (int i = 0; i < names.length; i++) {
            if (height >= from[i] && height < to[i]) {
                return i;
            }
        }
        return -1;
    }
}
