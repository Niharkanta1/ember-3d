package dev.ember3d.physics.internal;

import jolt.physics.collision.ObjectLayerPairFilterTable;

/**
 * Turns Ember's layer and mask of a body into the library's object layers (F3-060). Each different layer and mask
 * used by a body gets an object layer, separately for static and moving bodies, and the table of pairs says which
 * meet. New ones can be added while the scene runs.
 */
final class Layers {

    /** Object layers for static bodies come first, then as many for moving ones. */
    static final int HALF = 128;
    static final int ALL = 2 * HALF;
    /** Of no body: it meets every moving one, to find the sleeping bodies at a place. */
    static final int SEARCH = 0;
    /** Of no body: it meets the bodies whose layer is in the mask of the last {@link #query}. */
    static final int QUERY = HALF;
    /** How many different pairs of layer and mask static bodies and zones may have, and moving bodies. */
    static final int MOST = HALF - 1;

    final ObjectLayerPairFilterTable pairs;
    private final int[] layers = new int[ALL];
    private final int[] masks = new int[ALL];
    private int still = 1;   // after SEARCH
    private int moving = 1;   // after QUERY
    private int queryMask;

    Layers(ObjectLayerPairFilterTable pairs) {
        this.pairs = pairs;
    }

    /** The object layer for a body, or -1 when all are used. */
    int of(int layer, int mask, boolean moves) {
        int first = moves ? HALF : 0;
        int count = moves ? moving : still;
        for (int i = first + 1; i < first + count; i++) {
            if (layers[i] == layer && masks[i] == mask) {
                return i;
            }
        }
        if (count == HALF) {
            return -1;
        }
        int added = first + count;
        layers[added] = layer;
        masks[added] = mask;
        if (moves) {
            moving++;
            pairs.EnableCollision(SEARCH, added);
            for (int i = 1; i < still; i++) {
                allow(i, added);
            }
        } else {
            still++;
        }
        for (int i = HALF + 1; i < HALF + moving; i++) {
            allow(i, added);
        }
        find(added);
        return added;
    }

    /** Makes {@link #QUERY} meet the bodies of these layers. */
    void query(int mask) {
        if (mask == queryMask) {
            return;
        }
        queryMask = mask;
        for (int i = 1; i < still; i++) {
            find(i);
        }
        for (int i = HALF + 1; i < HALF + moving; i++) {
            find(i);
        }
    }

    private void find(int objectLayer) {
        if ((queryMask & 1 << layers[objectLayer]) != 0) {
            pairs.EnableCollision(QUERY, objectLayer);
        } else {
            pairs.DisableCollision(QUERY, objectLayer);
        }
    }

    private void allow(int a, int b) {
        if ((masks[a] & 1 << layers[b]) != 0 && (masks[b] & 1 << layers[a]) != 0) {
            pairs.EnableCollision(a, b);
        }
    }
}
