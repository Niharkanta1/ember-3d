package dev.ember3d.navgrid;

import java.util.Arrays;

/**
 * Cells by whole-number keys, the lowest first, for a {@link FlowField}'s spread (F3-086): one list of cells for each
 * key. Putting, moving and taking a cell cost the same on a grid of any size, unlike a heap's. Keys may be at most
 * {@code highestStep} above the one taken last. Cells of one key come in no particular order.
 */
final class BucketQueue {

    private static final int END = -1;

    private final int[] next;
    private final int[] previous;
    private int[] first = new int[64];
    private int mask = 63;
    private int key;
    private int size;

    BucketQueue(int cells) {
        next = new int[cells];
        previous = new int[cells];
    }

    /** Empties it. Allocates only for a higher step than any before. */
    void clear(int highestStep) {
        if (highestStep > mask) {
            first = new int[Integer.highestOneBit(highestStep) * 2];
            mask = first.length - 1;
        }
        Arrays.fill(first, END);
        key = 0;
        size = 0;
    }

    boolean isEmpty() {
        return size == 0;
    }

    void put(int cell, int key) {
        int b = key & mask;
        int f = first[b];
        next[cell] = f;
        previous[cell] = END;
        if (f != END) {
            previous[f] = cell;
        }
        first[b] = cell;
        size++;
    }

    /** Takes out a cell put in with this key. */
    void remove(int cell, int key) {
        int n = next[cell];
        int p = previous[cell];
        if (p == END) {
            first[key & mask] = n;
        } else {
            next[p] = n;
        }
        if (n != END) {
            previous[n] = p;
        }
        size--;
    }

    /** Takes a cell with the lowest key; not when empty. */
    int take() {
        while (first[key & mask] == END) {
            key++;
        }
        int cell = first[key & mask];
        remove(cell, key);
        return cell;
    }
}
