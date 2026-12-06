package dev.ember3d.navgrid;

/**
 * A binary min-heap of cells keyed by int priorities, with lazy deletion (a cell may be pushed again with a lower key;
 * callers skip stale pops). Fixed capacity, no allocation after construction (F3-025).
 */
final class IntHeap {

    private final int[] cells;
    private final int[] keys;
    private int size;
    /** The key of the cell last popped. */
    int poppedKey;

    IntHeap(int capacity) {
        cells = new int[capacity];
        keys = new int[capacity];
    }

    void clear() {
        size = 0;
    }

    boolean isEmpty() {
        return size == 0;
    }

    /** Pushes; false (nothing pushed) when full. */
    boolean push(int cell, int key) {
        if (size == cells.length) {
            return false;
        }
        int i = size++;
        while (i > 0) {
            int parent = (i - 1) >>> 1;
            if (keys[parent] <= key) {
                break;
            }
            cells[i] = cells[parent];
            keys[i] = keys[parent];
            i = parent;
        }
        cells[i] = cell;
        keys[i] = key;
        return true;
    }

    int pop() {
        int top = cells[0];
        poppedKey = keys[0];
        size--;
        if (size > 0) {
            int cell = cells[size];
            int key = keys[size];
            int i = 0;
            while (true) {
                int child = 2 * i + 1;
                if (child >= size) {
                    break;
                }
                if (child + 1 < size && keys[child + 1] < keys[child]) {
                    child++;
                }
                if (keys[child] >= key) {
                    break;
                }
                cells[i] = cells[child];
                keys[i] = keys[child];
                i = child;
            }
            cells[i] = cell;
            keys[i] = key;
        }
        return top;
    }
}
