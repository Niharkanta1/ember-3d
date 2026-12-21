package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.PublicApi;
import java.util.Arrays;

/**
 * The points of a way from where it starts to where it ends, both included, filled by a {@link NavBackend} (F3-100).
 * Reuse one per walker: it allocates nothing after it is made.
 */
@PublicApi
public final class Way {

    public static final int DEFAULT_POINTS = 64;

    private final float[] points;
    private final WayKind[] kinds;
    private final int[] linkIds;
    private int size;
    private boolean partial;

    public Way() {
        this(DEFAULT_POINTS);
    }

    /** @param capacity the most points held; a longer way ends early and is {@link #partial} */
    public Way(int capacity) {
        if (capacity < 2) {
            throw new IllegalArgumentException("A way needs room for 2 points, not " + capacity);
        }
        points = new float[capacity * 3];
        kinds = new WayKind[capacity];
        linkIds = new int[capacity];
        Arrays.fill(kinds, WayKind.WALK);
    }

    /** Points; 0 when there is no way. */
    public int size() {
        return size;
    }

    public Vector3 point(int i, Vector3 out) {
        check(i);
        return out.set(points[i * 3], points[i * 3 + 1], points[i * 3 + 2]);
    }

    /** How to get from the point before to point {@code i}; {@link WayKind#WALK} for the first. */
    public WayKind kind(int i) {
        check(i);
        return kinds[i];
    }

    /** The number the level gave the link that leads to point {@code i}; -1 where one walks and on grids. */
    public int linkId(int i) {
        check(i);
        return linkIds[i];
    }

    /** It does not end at the goal but as near to it as one can get, or as far as there was room for points. */
    public boolean partial() {
        return partial;
    }

    public void clear() {
        size = 0;
        partial = false;
    }

    // ---- For backends --------------------------------------------------------------------------------------------

    /** Adds a point at the end; false, with the way marked partial, when there is no room. */
    public boolean add(float x, float y, float z, WayKind kind, int linkId) {
        if (size == kinds.length) {
            partial = true;
            return false;
        }
        points[size * 3] = x;
        points[size * 3 + 1] = y;
        points[size * 3 + 2] = z;
        kinds[size] = kind;
        linkIds[size] = linkId;
        size++;
        return true;
    }

    public void setPartial(boolean partial) {
        this.partial = partial;
    }

    private void check(int i) {
        if (i < 0 || i >= size) {
            throw new IndexOutOfBoundsException("Point " + i + " of " + size);
        }
    }

    @Override
    public String toString() {
        Array<String> out = new Array<>();
        for (int i = 0; i < size; i++) {
            out.add(kinds[i] + " (" + points[i * 3] + ", " + points[i * 3 + 1] + ", " + points[i * 3 + 2] + ")");
        }
        return out.toString(" ") + (partial ? " partial" : "");
    }
}
