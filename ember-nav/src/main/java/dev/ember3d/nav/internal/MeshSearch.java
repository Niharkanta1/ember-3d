package dev.ember3d.nav.internal;

import com.badlogic.gdx.math.RandomXS128;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.recast4j.detour.ClosestPointOnPolyResult;
import org.recast4j.detour.FindRandomPointResult;
import org.recast4j.detour.MeshTile;
import org.recast4j.detour.MoveAlongSurfaceResult;
import org.recast4j.detour.NavMesh;
import org.recast4j.detour.NavMeshQuery;
import org.recast4j.detour.Node;
import org.recast4j.detour.OffMeshConnection;
import org.recast4j.detour.Poly;
import org.recast4j.detour.PolyQuery;
import org.recast4j.detour.RaycastHit;
import org.recast4j.detour.Result;
import org.recast4j.detour.Status;
import org.recast4j.detour.StraightPathItem;
import org.recast4j.detour.Tupple2;

/**
 * Detour's queries on one mesh. Results are left in the public fields; a query that finds nothing leaves them as they
 * were. One path search at a time: {@link #begin}, {@link #advance} until {@link #done}, {@link #finish}.
 */
public final class MeshSearch {

    private final NavMesh mesh;
    private final Query query;
    private final int maxNodes;
    private final Nearest nearest = new Nearest();
    private final Draws draws = new Draws();
    private final float[] a = new float[3];
    private final float[] b = new float[3];
    private MeshTile pickedTile;
    private int pickedPoly;

    /** The point found by {@code nearest}, {@code move}, {@code random*}, {@code height} and {@code raycast}. */
    public float x;
    public float y;
    public float z;
    public long polygon;
    /** How far a ray got, 0 to 1; 1 when nothing stopped it. */
    public float fraction;
    /** What stopped it; flat, of length 1. */
    public float normalX;
    public float normalZ;

    private final float[] start = new float[3];
    private final float[] goal = new float[3];
    private long goalPolygon;
    private int nodes;
    private Status status = Status.FAILURE;
    /** The way last finished does not end at its goal. */
    public boolean wayPartial;
    private float[] wayEnd = goal;

    /** @param maxNodes the most polygons one path search looks at */
    public MeshSearch(DetourMesh mesh, int maxNodes) {
        this.mesh = mesh.mesh();
        this.maxNodes = maxNodes;
        query = new Query(this.mesh);
    }

    // ---- Points --------------------------------------------------------------------------------------------

    /** The nearest point of the mesh inside a box of the given half sizes. */
    public boolean nearest(float px, float py, float pz, float halfX, float halfY, float halfZ, PolyFilter filter) {
        set(nearest.centre, px, py, pz);
        set(nearest.half, halfX, halfY, halfZ);
        nearest.found = 0L;
        nearest.best = Float.MAX_VALUE;
        nearest.bestHeight = Float.MAX_VALUE;
        if (query.queryPolygons(nearest.centre, nearest.half, filter, nearest).isFailed() || nearest.found == 0L) {
            return false;
        }
        return take(nearest.point, nearest.found);
    }

    /** Whether a polygon is still there and may be used. */
    public boolean allowed(long at, PolyFilter filter) {
        return query.isValidPolyRef(at, filter);
    }

    /** The mesh's surface under or over a point of a polygon; false if the polygon is gone. */
    public boolean height(long at, float px, float py, float pz) {
        set(a, px, py, pz);
        Result<ClosestPointOnPolyResult> closest = query.closestPointOnPoly(at, a);
        if (closest.failed()) {
            return false;
        }
        a[1] = closest.result.getClosest()[1];
        return take(a, at);
    }

    public boolean move(long from, float px, float py, float pz, float toX, float toZ, PolyFilter filter) {
        set(a, px, py, pz);
        set(b, toX, py, toZ);
        Result<MoveAlongSurfaceResult> moved = query.moveAlongSurface(from, a, b, filter);
        if (moved.failed()) {
            return false;
        }
        List<Long> visited = moved.result.getVisited();
        float[] end = moved.result.getResultPos();
        return height(visited.isEmpty() ? from : visited.get(visited.size() - 1), end[0], py, end[2]);
    }

    /** False if the ray cannot start; else {@link #fraction} says how far it got. */
    public boolean raycast(long from, float px, float py, float pz, float toX, float toZ, PolyFilter filter) {
        set(a, px, py, pz);
        set(b, toX, py, toZ);
        Result<RaycastHit> cast = query.raycast(from, a, b, filter, 0, 0L);
        if (cast.failed()) {
            return false;
        }
        RaycastHit hit = cast.result;
        fraction = Math.min(1f, hit.t);
        normalX = 0f;
        normalZ = 0f;
        if (hit.t != Float.MAX_VALUE) {
            normalX = hit.hitNormal[0];
            normalZ = hit.hitNormal[2];
            if (normalX == 0f && normalZ == 0f) {   // slipped between two polygons: stopped, but by no edge
                float length = (float) Math.hypot(toX - px, toZ - pz);
                normalX = length > 0f ? (px - toX) / length : 0f;
                normalZ = length > 0f ? (pz - toZ) / length : 0f;
            }
        }
        long last = hit.path.isEmpty() ? from : hit.path.get(hit.path.size() - 1);
        return height(last, px + (toX - px) * fraction, py, pz + (toZ - pz) * fraction);
    }

    /** Anywhere, each square metre as likely as any other. Looks at every polygon twice. */
    public boolean random(PolyFilter filter, RandomXS128 random) {
        double total = pick(filter, Double.MAX_VALUE);
        if (total <= 0.0) {
            return false;
        }
        pick(filter, random.nextFloat() * total);
        float[] p = pointIn(pickedTile.data.verts, pickedTile.data.polys[pickedPoly], random);
        long at = mesh.getPolyRefBase(pickedTile) | pickedPoly;
        pickedTile = null;
        return height(at, p[0], p[1], p[2]);
    }

    /** Adds up areas until they pass {@code until}; the polygon that did is picked. */
    private double pick(PolyFilter filter, double until) {
        double sum = 0.0;
        for (int i = 0; i < mesh.getMaxTiles(); i++) {
            MeshTile tile = mesh.getTile(i);
            for (int k = 0; tile.data != null && k < tile.data.header.offMeshBase; k++) {
                Poly poly = tile.data.polys[k];
                float area = filter.passFilter(0L, tile, poly) ? area(tile.data.verts, poly) : 0f;
                if (area <= 0f) {
                    continue;
                }
                pickedTile = tile;
                pickedPoly = k;
                sum += area;
                if (sum > until) {
                    return sum;
                }
            }
        }
        return sum;
    }

    private static float area(float[] v, Poly poly) {
        float sum = 0f;
        for (int k = 2; k < poly.vertCount; k++) {
            sum += triangle(v, poly, k);
        }
        return sum;
    }

    /** The area, seen from above, of a polygon's triangle that ends at corner {@code k}. */
    private static float triangle(float[] v, Poly poly, int k) {
        int p = poly.verts[0] * 3;
        int q = poly.verts[k - 1] * 3;
        int r = poly.verts[k] * 3;
        return 0.5f * Math.abs((v[q] - v[p]) * (v[r + 2] - v[p + 2]) - (v[r] - v[p]) * (v[q + 2] - v[p + 2]));
    }

    private float[] pointIn(float[] v, Poly poly, RandomXS128 random) {
        float left = random.nextFloat() * area(v, poly);
        int k = 2;
        while (k < poly.vertCount - 1 && left >= triangle(v, poly, k)) {
            left -= triangle(v, poly, k);
            k++;
        }
        float s = (float) Math.sqrt(random.nextFloat());
        float t = random.nextFloat();
        for (int i = 0; i < 3; i++) {
            a[i] = (1f - s) * v[poly.verts[0] * 3 + i] + s * (1f - t) * v[poly.verts[k - 1] * 3 + i]
                    + s * t * v[poly.verts[k] * 3 + i];
        }
        return a;
    }

    /** Within a circle, on ground that is joined to its centre inside the circle. */
    public boolean randomAround(long from, float px, float py, float pz, float radius, PolyFilter filter,
            RandomXS128 random) {
        set(b, px, py, pz);
        draws.random = random;
        Result<FindRandomPointResult> found = query.findRandomPointWithinCircle(from, b, radius, filter, draws);
        draws.random = null;
        return !found.failed() && take(found.result.getRandomPt(), found.result.getRandomRef());
    }

    private boolean take(float[] p, long at) {
        x = p[0];
        y = p[1];
        z = p[2];
        polygon = at;
        return true;
    }

    private static void set(float[] out, float x, float y, float z) {
        out[0] = x;
        out[1] = y;
        out[2] = z;
    }

    // ---- Paths ---------------------------------------------------------------------------------------------

    /** Starts a search between two points of the mesh; one that was under way is forgotten. */
    public void begin(float sx, float sy, float sz, long from, float gx, float gy, float gz, long to,
            PolyFilter filter) {
        set(start, sx, sy, sz);
        set(goal, gx, gy, gz);
        goalPolygon = to;
        nodes = 0;
        status = query.initSlicedFindPath(from, to, start, goal, filter, 0, filter, 0f);
    }

    /** Looks at up to {@code iterations} polygons; returns how many it were. */
    public int advance(int iterations) {
        if (done()) {
            return 0;
        }
        Result<Integer> result = query.updateSlicedFindPath(Math.min(iterations, maxNodes - nodes));
        status = result.status;
        nodes += result.result;
        return result.result;
    }

    public boolean done() {
        return !status.isInProgress() || nodes >= maxNodes;
    }

    /** Pulls the way found into corners; false if there is none, or if a tile it needs was taken away. */
    public boolean finish(Corners out) {
        out.clear();
        List<Long> way = settle();
        if (way == null) {
            return false;
        }
        out.partial = wayPartial;
        for (int i = 0; i < way.size(); i++) {
            if (mesh.getTileAndPolyByRef(way.get(i)).failed()) {
                return false;
            }
        }
        if (!pull(way, wayEnd, out)) {
            out.clear();
            return false;
        }
        out.partial |= out.full;
        return true;
    }

    /** Only where the way found ends: the goal, or the nearest point to it when {@link #wayPartial}. */
    public boolean finishEnd() {
        List<Long> way = settle();
        return way != null && take(wayEnd, way.get(way.size() - 1));
    }

    /** Ends the search: its polygons, with {@link #wayPartial} and {@link #wayEnd}; null if there is no way. */
    private List<Long> settle() {
        wayPartial = false;
        wayEnd = goal;
        if (status.isFailed()) {
            return null;
        }
        List<Long> way = query.finalizeSlicedFindPath().result;
        if (way.get(way.size() - 1) != goalPolygon) {
            wayPartial = true;
            way = query.wayToNearest(goal);
            if (way == null) {
                return null;
            }
            Result<ClosestPointOnPolyResult> last = query.closestPointOnPoly(way.get(way.size() - 1), goal);
            if (last.failed()) {
                return null;
            }
            wayEnd = last.result.getClosest();
        }
        status = Status.FAILURE;   // a search is finished once
        return way;
    }

    /** Each stretch of ground between two links by itself, so that no corner at a link is lost. */
    private boolean pull(List<Long> way, float[] end, Corners out) {
        float[] from = start;
        int first = 0;
        for (int i = 1; i < way.size(); i++) {
            Tupple2<MeshTile, Poly> at = mesh.getTileAndPolyByRef(way.get(i)).result;
            if (at.second.getType() != Poly.DT_POLYTYPE_OFFMESH_CONNECTION) {
                continue;
            }
            Tupple2<float[], float[]> ends = mesh.getOffMeshConnectionPolyEndPoints(way.get(i - 1), way.get(i)).result;
            if (!walk(from, ends.first, way.subList(first, i), out)) {
                return false;
            }
            if (out.full || !link(at, ends, out)) {
                return true;
            }
            from = ends.second;
            first = i + 1;
        }
        return walk(from, end, way.subList(first, way.size()), out);
    }

    /** Adds the corners of one stretch; its first is left out where a link just ended there. */
    private boolean walk(float[] from, float[] to, List<Long> way, Corners out) {
        boolean afterLink = out.size > 0;
        int max = out.room() + (afterLink ? 1 : 0) + 1;   // one more, to see that it does not fit
        Result<List<StraightPathItem>> pulled = query.findStraightPath(from, to, way, max, 0);
        if (pulled.failed() || pulled.result.isEmpty()) {
            return false;
        }
        for (int i = afterLink ? 1 : 0; i < pulled.result.size(); i++) {
            if (!out.add(pulled.result.get(i).getPos(), Corners.WALK, -1)) {
                return true;
            }
        }
        return true;
    }

    /** Adds a link's two corners, or none if both do not fit. */
    private boolean link(Tupple2<MeshTile, Poly> at, Tupple2<float[], float[]> ends, Corners out) {
        OffMeshConnection link = connection(at.first, at.second);
        byte kind = (byte) (linkKind(at.second) + 1);
        boolean atStart = out.lastIsWalk();
        if (out.room() < (atStart ? 1 : 2)) {
            out.full = true;
            return false;
        }
        if (atStart) {
            out.startLink(kind, link.userId);
        } else {   // it starts right where another one ended
            out.add(ends.first, kind, link.userId);
        }
        out.add(ends.second, kind, link.userId);
        return true;
    }

    /** The kind of a link, as {@code NavLinkKind} counts. */
    static int linkKind(Poly poly) {
        return Integer.numberOfTrailingZeros(poly.flags / TileBuild.LINK_FLAG);
    }

    static OffMeshConnection connection(MeshTile tile, Poly poly) {
        return tile.data.offMeshCons[poly.index - tile.data.header.offMeshBase];
    }

    // ---- Detour --------------------------------------------------------------------------------------------

    /** Detour's own query, with a look at the polygons a search has been to. */
    private static final class Query extends NavMeshQuery {

        Query(NavMesh mesh) {
            super(mesh);
        }

        /**
         * The way to the visited polygon nearest to a goal. Detour's own choice goes by the middle of the edge where a
         * polygon was entered, which in a large one is metres off.
         */
        List<Long> wayToNearest(float[] goal) {
            Node best = null;
            long bestRef = 0L;
            float bestDistance = Float.MAX_VALUE;
            for (Map.Entry<Long, List<Node>> visited : getNodePool().getNodeMap().entrySet()) {
                long ref = visited.getKey();
                Result<Tupple2<MeshTile, Poly>> at = m_nav.getTileAndPolyByRef(ref);
                if (at.failed() || at.result.second.getType() == Poly.DT_POLYTYPE_OFFMESH_CONNECTION) {
                    continue;
                }
                Result<ClosestPointOnPolyResult> closest = closestPointOnPoly(ref, goal);
                if (closest.failed()) {
                    continue;
                }
                float distance = distanceSquared(goal, closest.result.getClosest());
                Node node = visited.getValue().get(0);
                // Two polygons share an edge and so the point on it: the one that is reached first, then any fixed one.
                if (distance < bestDistance || distance == bestDistance
                        && (node.cost < best.cost || node.cost == best.cost && ref < bestRef)) {
                    best = node;
                    bestRef = ref;
                    bestDistance = distance;
                }
            }
            return best == null ? null : new ArrayList<>(getPathToNode(best));
        }
    }

    static float distanceSquared(float[] p, float[] q) {
        float dx = p[0] - q[0];
        float dy = p[1] - q[1];
        float dz = p[2] - q[2];
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Keeps the nearest point that lies in the box. Detour's own takes polygons by their bounding boxes, so a ramp
     * counts far above and below its surface.
     */
    private final class Nearest implements PolyQuery {

        private static final float EDGE = 1e-3f;

        private final float[] centre = new float[3];
        private final float[] half = new float[3];
        private float[] point;
        private long found;
        private float best;
        private float bestHeight;

        @Override
        public void process(MeshTile tile, Poly poly, long ref) {
            ClosestPointOnPolyResult closest = query.closestPointOnPoly(ref, centre).result;
            float[] p = closest.getClosest();
            float height = Math.abs(p[1] - centre[1]);
            if (Math.abs(p[0] - centre[0]) > half[0] + EDGE || height > half[1] + EDGE
                    || Math.abs(p[2] - centre[2]) > half[2] + EDGE) {
                return;
            }
            float distance;
            if (closest.isPosOverPoly()) {   // ground right under the point wins within a step's height
                float over = Math.max(0f, height - tile.data.header.walkableClimb);
                distance = over * over;
            } else {
                distance = distanceSquared(p, centre);
            }
            if (distance < best || distance == best && height < bestHeight) {
                best = distance;
                bestHeight = height;
                point = p;
                found = ref;
            }
        }
    }

    /** The caller's random numbers for Detour. */
    private static final class Draws extends NavMeshQuery.FRand {

        private RandomXS128 random;

        @Override
        public float frand() {
            return random.nextFloat();
        }
    }
}
