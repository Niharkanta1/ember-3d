package dev.ember3d.kit.ai;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * Finds places to hide in a level (F3-130): where the ground that can be walked on ends at something high enough. It
 * goes through a circle in small steps and looks again by itself when the navigation has changed.
 */
@PublicApi
public final class CoverFinder {

    /** How far beside a high cover one shoots, metres. */
    static final float SIDE = 0.9f;
    /** Metres between the places it looks from. */
    private static final float GRID = 0.6f;
    /** Cover is looked for this far away. */
    private static final float REACH = 1.1f;
    /** What hides stands at most this far from the place, to the middle of who hides. */
    private static final float BEHIND = 0.9f;
    /** Places are at least this far from each other. */
    private static final float APART = 1f;
    private static final int WAYS = 8;
    private static final float KNEE = 0.45f;
    private static final float LOW = 0.9f;
    private static final float HIGH = 1.55f;

    /** What can be walked on, as {@link Walker#kind}. */
    public int kind;

    private final CoverPoints points;
    private final Vector3 around = new Vector3();
    private float radius;
    private int next;
    private int cells;
    private int version;
    private boolean scanned;

    private final Vector3 p = new Vector3();
    private final Vector3 q = new Vector3();
    private final Vector3 e = new Vector3();
    private final Vector3 side = new Vector3();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private int rays;

    public CoverFinder(CoverPoints points) {
        this.points = Objects.requireNonNull(points, "points");
    }

    /** Begins to look through a circle; the free places found in it before are forgotten. */
    public void scan(Vector3 middle, float radius) {
        if (!(radius > 0f)) {
            throw new IllegalArgumentException("radius is " + radius + " and must be above 0");
        }
        around.set(middle);
        this.radius = radius;
        cells = 2 * MathUtils.ceil(radius / GRID) + 1;
        next = 0;
        version = points.nav.version();
        scanned = true;
        points.forget(around, radius);
    }

    /**
     * Goes on looking.
     *
     * @param casts about how many rays it may cast now
     * @return whether it has looked everywhere
     */
    public boolean update(int casts) {
        if (!scanned) {
            return true;
        }
        if (next == cells * cells && version != points.nav.version()) {
            scan(b.set(around), radius);
        }
        rays = 0;
        for (; next < cells * cells && rays < casts; next++) {
            float x = around.x + (next % cells - cells / 2) * GRID;
            float z = around.z + (next / cells - cells / 2) * GRID;
            if ((x - around.x) * (x - around.x) + (z - around.z) * (z - around.z) <= radius * radius) {
                look(x, z);
            }
        }
        return next == cells * cells;
    }

    private boolean clear(Vector3 from, float fromUp, Vector3 to, float toUp) {
        rays++;
        return points.sight.clear(a.set(from).add(0f, fromUp, 0f), b.set(to).add(0f, toUp, 0f), points.mask);
    }

    private void look(float x, float z) {
        rays++;   // the question to the navigation costs about as much
        if (!points.nav.nearestWalkable(p.set(x, around.y, z), kind, p)
                || Math.abs(p.x - x) > 0.3f || Math.abs(p.z - z) > 0.3f) {
            return;
        }
        for (int i = 0; i < WAYS; i++) {
            float dx = MathUtils.sinDeg(i * 360f / WAYS);
            float dz = MathUtils.cosDeg(i * 360f / WAYS);
            q.set(p).add(dx * REACH, 0f, dz * REACH);
            if (!clear(p, KNEE, q, KNEE)) {
                edge(dx, dz);
            }
        }
    }

    /** Something is there: the place is where the ground ends before it. */
    private void edge(float dx, float dz) {
        rays++;
        if (!points.nav.nearestWalkable(q, kind, e) || Math.abs(e.y - p.y) > 0.4f) {
            return;
        }
        float gx = q.x - e.x;
        float gz = q.z - e.z;
        float gap = (float) Math.sqrt(gx * gx + gz * gz);
        if (gap > 1e-3f && (gx * dx + gz * dz) / gap < 0.9f || flat2(e, p) > REACH * REACH) {
            return;   // the ground goes on at the side, or on the other side
        }
        if (points.anyNear(e, APART) || !clear(p, KNEE, e, KNEE)) {
            return;
        }
        q.set(e).add(dx * BEHIND, 0f, dz * BEHIND);
        if (clear(e, KNEE, q, KNEE) || clear(e, LOW, q, LOW)) {
            return;   // too low to hide behind
        }
        if (clear(e, HIGH, q, HIGH)) {
            q.set(e).add(dx * 2f * BEHIND, 0f, dz * 2f * BEHIND);
            if (clear(e, HIGH, q, HIGH)) {   // else there is a wall behind the wall
                points.add(e, dx, dz, CoverKind.LOW, 3, true);
            }
            return;
        }
        int sides = (open(dx, dz, SIDE) ? 1 : 0) | (open(dx, dz, -SIDE) ? 2 : 0);
        if (sides != 0) {
            points.add(e, dx, dz, CoverKind.HIGH, sides, true);
        }
    }

    /** Whether one can step to that side and shoot past. */
    private boolean open(float dx, float dz, float by) {
        side.set(e).add(dz * by, 0f, -dx * by);
        rays++;
        if (!points.nav.nearestWalkable(side, kind, q) || flat2(side, q) > 0.2f * 0.2f || !clear(e, HIGH, side, HIGH)) {
            return false;
        }
        q.set(side).add(dx * 3f, 0f, dz * 3f);
        return clear(side, HIGH, q, HIGH);
    }

    private static float flat2(Vector3 a, Vector3 b) {
        return (a.x - b.x) * (a.x - b.x) + (a.z - b.z) * (a.z - b.z);
    }
}
