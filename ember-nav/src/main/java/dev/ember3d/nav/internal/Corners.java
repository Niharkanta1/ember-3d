package dev.ember3d.nav.internal;

/** The corners of a path. A link always has two in a row, its start and its end. */
public final class Corners {

    static final byte WALK = 0;

    /** X, Y and Z of each. */
    public final float[] points;
    /** 0 to walk, or a link kind's ordinal + 1. */
    public final byte[] kinds;
    public final int[] linkIds;
    public int size;
    /** Does not end at the goal. */
    public boolean partial;
    /** Ends early because it is full. */
    public boolean full;

    public Corners(int max) {
        points = new float[max * 3];
        kinds = new byte[max];
        linkIds = new int[max];
    }

    public void clear() {
        size = 0;
        partial = false;
        full = false;
    }

    /** False when there is no room. */
    boolean add(float[] p, byte kind, int linkId) {
        if (size == kinds.length) {
            full = true;
            return false;
        }
        points[size * 3] = p[0];
        points[size * 3 + 1] = p[1];
        points[size * 3 + 2] = p[2];
        kinds[size] = kind;
        linkIds[size] = linkId;
        size++;
        return true;
    }

    /** Makes the last corner, one to walk to, a link's start. */
    void startLink(byte kind, int linkId) {
        kinds[size - 1] = kind;
        linkIds[size - 1] = linkId;
    }

    boolean lastIsWalk() {
        return size > 0 && kinds[size - 1] == WALK;
    }

    int room() {
        return kinds.length - size;
    }
}
