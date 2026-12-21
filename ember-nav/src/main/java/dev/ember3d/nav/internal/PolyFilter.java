package dev.ember3d.nav.internal;

import java.util.Arrays;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.Poly;
import org.recast4j.detour.QueryFilter;
import org.recast4j.detour.QueryHeuristic;

/** Which polygons and links a search may use and what each costs, as Detour asks for it. */
public final class PolyFilter implements QueryFilter, QueryHeuristic {

    /** Every polygon that is ground now, at its length. */
    static final PolyFilter ANY = new PolyFilter();

    /** Just below the real distance, so that rounding never makes the guess too long (as in Detour). */
    private static final float HEURISTIC_SCALE = 0.999f;

    /** Bit per area. */
    public int areas = ~0;
    /** Bit per link kind. */
    public int links = ~0;
    private final float[] costs = new float[32];
    /** The cheapest metre there is: a search guessing with more could miss the cheapest way. */
    private float cheapest = 1f;

    public PolyFilter() {
        Arrays.fill(costs, 1f);
    }

    public void setCost(int area, float cost) {
        costs[area] = cost;
        cheapest = 1f;
        for (float c : costs) {
            cheapest = Math.min(cheapest, c);
        }
    }

    public float cost(int area) {
        return costs[area];
    }

    @Override
    public boolean passFilter(long ref, MeshTile tile, Poly poly) {
        if ((poly.flags & TileBuild.OFF_FLAG) != 0) {
            return false;
        }
        if (poly.getType() == Poly.DT_POLYTYPE_OFFMESH_CONNECTION) {
            return (poly.flags / TileBuild.LINK_FLAG & links) != 0;
        }
        return poly.getArea() != 0 && (1 << poly.getArea() & areas) != 0;   // area 0 is no ground, as a shut door's
    }

    @Override
    public float getCost(float[] from, float[] to, long prevRef, MeshTile prevTile, Poly prevPoly, long curRef,
            MeshTile curTile, Poly curPoly, long nextRef, MeshTile nextTile, Poly nextPoly) {
        boolean link = curPoly.getType() == Poly.DT_POLYTYPE_OFFMESH_CONNECTION;
        return distance(from, to) * (link ? 1f : costs[curPoly.getArea()]);
    }

    @Override
    public float getCost(float[] from, float[] goal) {
        return distance(from, goal) * HEURISTIC_SCALE * cheapest;
    }

    private static float distance(float[] a, float[] b) {
        float x = b[0] - a[0];
        float y = b[1] - a[1];
        float z = b[2] - a[2];
        return (float) Math.sqrt(x * x + y * y + z * z);
    }
}
