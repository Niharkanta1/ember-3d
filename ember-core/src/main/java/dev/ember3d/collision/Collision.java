package dev.ember3d.collision;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.IntSet;
import com.badlogic.gdx.utils.LongMap;
import dev.ember3d.core.Log;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.util.Objects;

/**
 * Planar collision for one world (F3-023, ADR3-005). Create one in a scene's {@code enter} and add a
 * {@link CollisionSystem} after the game's movement systems.
 *
 * <pre>{@code
 * Collision collision = new Collision(world(), context.events());
 * world().addSystem(new CollisionSystem(world(), collision));
 * MoveResult r = collision.move(player, dx, dz);           // slides along walls
 * collision.raycast(x, z, dirX, dirZ, 30f, 1f, mask, hit); // the first shape at height 1 m
 * }</pre>
 *
 * <p>Colliders are kept in a uniform grid of their bounds ({@link #setCellSize}, 2 m by default).
 * {@link #step()} brings the grid up to date with colliders created, destroyed, moved or changed since the last step;
 * {@link #move} updates its mover at once. New colliders are seen by queries after the next step (or after their own
 * first move).
 *
 * <p>Queries cost the grid cells they cross times the colliders in them. Nothing allocates per move or query, and the
 * step allocates nothing in steady state (trigger events are records).
 */
@PublicApi
public final class Collision {

    private static final Log LOG = Log.get("collision");
    /** Moves are cut into pieces of at most this fraction of the mover's radius, so nothing tunnels. */
    private static final float STEP_OF_RADIUS = 0.5f;
    private static final int MAX_PIECES = 256;
    private static final int RESOLVE_PASSES = 4;
    private static final float SKIN = 1e-4f;
    private static final int CIRCLE_SEGMENTS = 24;

    private final World world;
    private final EventBus events;
    private final Family colliders;
    private final IntMap<Body> bodies = new IntMap<>();
    private final Array<Body> list = new Array<>(false, 64, Body[]::new);
    private final Array<Body> pool = new Array<>(false, 16, Body[]::new);
    private final LongMap<IntArray> cells = new LongMap<>();
    private final Array<IntArray> cellPool = new Array<>(false, 16, IntArray[]::new);
    private final Matrix4 matrix = new Matrix4();
    private final Vector3 position = new Vector3();
    private final MoveResult result = new MoveResult();
    private final IntArray candidates = new IntArray();
    private final IntArray now = new IntArray();
    private final IntArray scratch = new IntArray();
    private final Array<Body> triggers = new Array<>(false, 8, Body[]::new);
    private float cellSize = 2f;
    private int syncStamp;
    private int queryStamp;
    private int castStamp;
    private boolean queryTriggers;
    // outputs of the shape tests
    private float hitNormalX;
    private float hitNormalZ;
    private float hitDepth;
    private float castT;

    public Collision(World world, EventBus events) {
        this.world = Objects.requireNonNull(world, "world");
        this.events = Objects.requireNonNull(events, "events");
        this.colliders = world.family(Transform.class, Collider.class);
    }

    /** Sets the grid's cell size in metres (default 2); about the size of a typical collider. Re-indexes all. */
    public void setCellSize(float metres) {
        if (!(metres > 0f)) {
            throw new IllegalArgumentException("cell size must be > 0 (was " + metres + ")");
        }
        cellSize = metres;
        for (Body b : list) {
            unindex(b);
            if (b.valid) {
                index(b);
            }
        }
    }

    public float getCellSize() {
        return cellSize;
    }

    /** Whether rays, casts and overlaps also return triggers (default false). */
    public void setQueryTriggers(boolean include) {
        queryTriggers = include;
    }

    public boolean isQueryTriggers() {
        return queryTriggers;
    }

    // ------------------------------------------------------------------------------------------------
    // Moves
    // ------------------------------------------------------------------------------------------------

    /**
     * Moves a circle mover by (dx, dz) metres, sliding along non-trigger colliders that are not movers and that it
     * meets (layers both ways, overlapping height ranges). Long moves are cut into pieces of half the radius, so
     * nothing is tunnelled through. Writes the entity's world position, updates its {@link Mover} and returns the
     * shared {@link MoveResult} (valid until the next move).
     *
     * @throws IllegalArgumentException if the entity has no {@code Transform}, {@link Collider} or {@link Mover}, or
     *                                  its collider is not a circle or is invalid
     */
    public MoveResult move(int mover, float dx, float dz) {
        Mover m = world.get(mover, Mover.class);
        Collider c = world.get(mover, Collider.class);
        if (m == null || c == null || world.get(mover, Transform.class) == null) {
            throw new IllegalArgumentException("move needs Transform, Collider and Mover on entity " + mover);
        }
        if (c.shape != Collider.Shape.CIRCLE) {
            throw new IllegalArgumentException("movers must be circles (entity " + mover + " is " + c.shape + ")");
        }
        Body b = sync(mover, c);
        if (!b.valid) {
            throw new IllegalArgumentException("entity " + mover + " has an invalid collider (see the log)");
        }
        result.reset();
        float startX = b.cx;
        float startZ = b.cz;
        float length = (float) Math.sqrt(dx * dx + dz * dz);
        int pieces = b.r > 0f ? (int) Math.ceil(length / (b.r * STEP_OF_RADIUS)) : 1;
        pieces = Math.max(1, Math.min(MAX_PIECES, pieces));
        float sx = dx / pieces;
        float sz = dz / pieces;
        for (int p = 0; p < pieces; p++) {
            b.cx += sx;
            b.cz += sz;
            for (int pass = 0; pass < RESOLVE_PASSES; pass++) {
                if (!pushOut(b)) {
                    break;
                }
                result.hit = true;
                result.normalX = hitNormalX;
                result.normalZ = hitNormalZ;
                float into = sx * hitNormalX + sz * hitNormalZ;
                if (into < 0f) {   // slide: drop the part of the remaining steps that goes into the surface
                    sx -= hitNormalX * into;
                    sz -= hitNormalZ * into;
                }
            }
        }
        result.movedX = b.cx - startX;
        result.movedZ = b.cz - startZ;
        if (result.movedX != 0f || result.movedZ != 0f) {
            world.transforms().getWorldPosition(mover, position);
            world.transforms().setWorldPosition(mover, position.x + result.movedX, position.y,
                    position.z + result.movedZ);
            sync(mover, c);
        }
        m.hit = result.hit;
        m.hitEntity = result.entity;
        m.normalX = result.normalX;
        m.normalZ = result.normalZ;
        return result;
    }

    /** Pushes the circle body out of the deepest blocker it overlaps; false when it overlaps none. */
    private boolean pushOut(Body mover) {
        gather(mover.cx - mover.r, mover.cz - mover.r, mover.cx + mover.r, mover.cz + mover.r, candidates);
        float bestDepth = 0f;
        float bestX = 0f;
        float bestZ = 0f;
        int bestEntity = World.NONE;
        for (int i = 0; i < candidates.size; i++) {
            Body o = bodies.get(candidates.items[i]);
            if (o == mover || o.trigger || o.mover || !meets(mover, o) || !heightsOverlap(mover, o)) {
                continue;
            }
            if (circleOverlap(mover.cx, mover.cz, mover.r, o) && hitDepth > bestDepth) {
                bestDepth = hitDepth;
                bestX = hitNormalX;
                bestZ = hitNormalZ;
                bestEntity = o.entity;
            }
        }
        if (bestEntity == World.NONE) {
            return false;
        }
        mover.cx += bestX * (bestDepth + SKIN);
        mover.cz += bestZ * (bestDepth + SKIN);
        hitNormalX = bestX;
        hitNormalZ = bestZ;
        result.entity = bestEntity;
        return true;
    }

    // ------------------------------------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------------------------------------

    /**
     * The first collider along a ray on the plane at height {@code y}, within {@code maxDistance} metres, whose layer
     * is in {@code mask}. The direction need not be unit length; zero length finds nothing. A ray starting inside a
     * shape hits it at distance 0.
     */
    public boolean raycast(float x, float z, float dirX, float dirZ, float maxDistance, float y, int mask,
            RayHit out) {
        return circleCast(x, z, dirX, dirZ, maxDistance, 0f, y, mask, out);
    }

    /**
     * The first collider a circle of {@code radius} touches moving along a ray on the plane at height {@code y},
     * within {@code maxDistance}; {@link RayHit#x}, {@link RayHit#z} is the circle's centre at contact. A circle that
     * starts overlapping a shape hits it at distance 0.
     */
    public boolean circleCast(float x, float z, float dirX, float dirZ, float maxDistance, float radius, float y,
            int mask, RayHit out) {
        Objects.requireNonNull(out, "out");
        float len = (float) Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (!(len > 0f) || !(maxDistance >= 0f)) {
            return false;
        }
        float ux = dirX / len;
        float uz = dirZ / len;
        float r = Math.max(0f, radius);
        float best = Float.POSITIVE_INFINITY;
        int bestEntity = World.NONE;
        float bestNx = 0f;
        float bestNz = 0f;
        int stamp = ++castStamp;
        // walk the ray one cell at a time; stop once the best hit is before the piece just searched
        float pieceLength = cellSize;
        for (float start = 0f; start <= maxDistance; start += pieceLength) {
            float end = Math.min(maxDistance, start + pieceLength);
            float ax = x + ux * start;
            float az = z + uz * start;
            float bx = x + ux * end;
            float bz = z + uz * end;
            gather(Math.min(ax, bx) - r, Math.min(az, bz) - r, Math.max(ax, bx) + r, Math.max(az, bz) + r,
                    candidates);
            for (int i = 0; i < candidates.size; i++) {
                Body o = bodies.get(candidates.items[i]);
                if (o.castStamp == stamp) {
                    continue;
                }
                o.castStamp = stamp;
                if (!accepts(o, y, mask)) {
                    continue;
                }
                if (cast(o, x, z, ux, uz, r, maxDistance) && castT < best) {
                    best = castT;
                    bestEntity = o.entity;
                    bestNx = hitNormalX;
                    bestNz = hitNormalZ;
                }
            }
            if (best <= end || end >= maxDistance) {
                break;
            }
        }
        if (bestEntity == World.NONE) {
            return false;
        }
        out.entity = bestEntity;
        out.distance = best;
        out.x = x + ux * best;
        out.z = z + uz * best;
        out.normalX = bestNx;
        out.normalZ = bestNz;
        return true;
    }

    /**
     * Adds to {@code out} (cleared first) every collider overlapping the circle at height {@code y} whose layer is in
     * {@code mask}; returns how many.
     */
    public int overlapCircle(float x, float z, float radius, float y, int mask, IntArray out) {
        Objects.requireNonNull(out, "out");
        out.clear();
        float r = Math.max(0f, radius);
        gather(x - r, z - r, x + r, z + r, candidates);
        for (int i = 0; i < candidates.size; i++) {
            Body o = bodies.get(candidates.items[i]);
            if (accepts(o, y, mask) && (circleOverlap(x, z, r, o) || r == 0f && contains(o, x, z))) {
                out.add(o.entity);
            }
        }
        return out.size;
    }

    /** Adds to {@code out} (cleared first) every collider containing the point at height {@code y}; returns how many. */
    public int overlapPoint(float x, float z, float y, int mask, IntArray out) {
        return overlapCircle(x, z, 0f, y, mask, out);
    }

    /**
     * Whether the colliders of two entities overlap now (shapes and height ranges; layers are not checked). False if
     * either has no valid collider yet.
     */
    public boolean overlaps(int a, int b) {
        Body ba = bodies.get(a);
        Body bb = bodies.get(b);
        return ba != null && bb != null && ba.valid && bb.valid && heightsOverlap(ba, bb) && bodiesOverlap(ba, bb);
    }

    /** Adds to {@code out} (cleared first) what the trigger held after the last step; returns how many. */
    public int inside(int trigger, IntArray out) {
        Objects.requireNonNull(out, "out");
        out.clear();
        Body b = bodies.get(trigger);
        if (b != null && b.inside != null) {
            IntSet.IntSetIterator it = b.inside.iterator();
            while (it.hasNext) {
                out.add(it.next());
            }
            out.sort();
        }
        return out.size;
    }

    // ------------------------------------------------------------------------------------------------
    // The step
    // ------------------------------------------------------------------------------------------------

    /**
     * Brings the grid up to date with every collider (new, destroyed, moved, changed), then updates the triggers and
     * queues {@link TriggerEntered} and {@link TriggerExited}. {@link CollisionSystem} calls it once per fixed step.
     */
    public void step() {
        syncStamp++;
        IntArray entities = colliders.entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            sync(e, world.get(e, Collider.class)).syncStamp = syncStamp;
        }
        for (int i = list.size - 1; i >= 0; i--) {
            Body b = list.get(i);
            if (b.syncStamp != syncStamp) {
                remove(b);
            }
        }
        updateTriggers();
    }

    private void updateTriggers() {
        triggers.clear();
        for (Body b : list) {
            if (b.trigger && b.valid) {
                triggers.add(b);
            }
        }
        for (Body t : triggers) {
            if (t.inside == null) {
                t.inside = new IntSet();
            }
            now.clear();
            gather(t.minX, t.minZ, t.maxX, t.maxZ, candidates);
            for (int i = 0; i < candidates.size; i++) {
                Body o = bodies.get(candidates.items[i]);
                if (o != t && !o.trigger && meets(t, o) && heightsOverlap(t, o) && bodiesOverlap(t, o)) {
                    now.add(o.entity);
                }
            }
            now.sort();   // events in entity order: deterministic
            scratch.clear();
            IntSet.IntSetIterator it = t.inside.iterator();
            while (it.hasNext) {
                int e = it.next();
                if (!now.contains(e)) {
                    scratch.add(e);
                }
            }
            scratch.sort();
            for (int i = 0; i < scratch.size; i++) {
                t.inside.remove(scratch.get(i));
                events.queue(new TriggerExited(t.entity, scratch.get(i)));
            }
            for (int i = 0; i < now.size; i++) {
                if (t.inside.add(now.get(i))) {
                    events.queue(new TriggerEntered(t.entity, now.get(i)));
                }
            }
        }
    }

    /** Builds (or rebuilds) the entity's body and re-indexes it when its bounds changed. */
    private Body sync(int entity, Collider c) {
        Body b = bodies.get(entity);
        if (b == null) {
            b = pool.size > 0 ? pool.pop() : new Body();
            b.entity = entity;
            b.indexed = false;
            b.reported = false;
            b.queryStamp = 0;
            b.castStamp = 0;
            if (b.inside != null) {
                b.inside.clear();
            }
            bodies.put(entity, b);
            list.add(b);
        }
        b.mover = world.has(entity, Mover.class);
        String problem = b.build(c, world.transforms().getWorldMatrix(entity, matrix));
        if (problem != null) {
            if (!b.reported) {
                b.reported = true;
                LOG.error("entity " + entity + ": " + problem + "; the collider is ignored");
            }
            b.valid = false;
            unindex(b);
            return b;
        }
        b.valid = true;
        b.reported = false;
        int x0 = cell(b.minX);
        int z0 = cell(b.minZ);
        int x1 = cell(b.maxX);
        int z1 = cell(b.maxZ);
        if (!b.indexed || x0 != b.cellX0 || z0 != b.cellZ0 || x1 != b.cellX1 || z1 != b.cellZ1) {
            unindex(b);
            index(b);
        }
        return b;
    }

    private void remove(Body b) {
        unindex(b);
        bodies.remove(b.entity);
        list.removeValue(b, true);
        if (b.inside != null) {   // a trigger that went: everything inside leaves it
            scratch.clear();
            IntSet.IntSetIterator it = b.inside.iterator();
            while (it.hasNext) {
                scratch.add(it.next());
            }
            scratch.sort();
            for (int i = 0; i < scratch.size; i++) {
                events.queue(new TriggerExited(b.entity, scratch.get(i)));
            }
            b.inside.clear();
        }
        for (Body t : list) {   // an entity that went: it leaves every trigger it was in
            if (t.inside != null && t.inside.remove(b.entity)) {
                events.queue(new TriggerExited(t.entity, b.entity));
            }
        }
        pool.add(b);
    }

    // ------------------------------------------------------------------------------------------------
    // The grid
    // ------------------------------------------------------------------------------------------------

    private int cell(float v) {
        return (int) Math.floor(v / cellSize);
    }

    private static long key(int x, int z) {
        return ((long) x << 32) ^ (z & 0xffffffffL);
    }

    private void index(Body b) {
        b.cellX0 = cell(b.minX);
        b.cellZ0 = cell(b.minZ);
        b.cellX1 = cell(b.maxX);
        b.cellZ1 = cell(b.maxZ);
        for (int z = b.cellZ0; z <= b.cellZ1; z++) {
            for (int x = b.cellX0; x <= b.cellX1; x++) {
                long k = key(x, z);
                IntArray c = cells.get(k);
                if (c == null) {
                    c = cellPool.size > 0 ? cellPool.pop() : new IntArray(4);
                    cells.put(k, c);
                }
                c.add(b.entity);
            }
        }
        b.indexed = true;
    }

    private void unindex(Body b) {
        if (!b.indexed) {
            return;
        }
        for (int z = b.cellZ0; z <= b.cellZ1; z++) {
            for (int x = b.cellX0; x <= b.cellX1; x++) {
                long k = key(x, z);
                IntArray c = cells.get(k);
                if (c != null) {
                    c.removeValue(b.entity);
                    if (c.size == 0) {
                        cells.remove(k);
                        cellPool.add(c);
                    }
                }
            }
        }
        b.indexed = false;
    }

    /** The entities in the cells covering the area, each once, into {@code out} (cleared first). */
    private void gather(float minX, float minZ, float maxX, float maxZ, IntArray out) {
        out.clear();
        int stamp = ++queryStamp;
        int x0 = cell(minX);
        int z0 = cell(minZ);
        int x1 = cell(maxX);
        int z1 = cell(maxZ);
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                IntArray c = cells.get(key(x, z));
                if (c == null) {
                    continue;
                }
                for (int i = 0; i < c.size; i++) {
                    Body b = bodies.get(c.items[i]);
                    if (b.queryStamp != stamp) {
                        b.queryStamp = stamp;
                        out.add(b.entity);
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------------------------------------
    // Filters and shape tests
    // ------------------------------------------------------------------------------------------------

    private static boolean meets(Body a, Body b) {
        return (a.mask & (1 << b.layer)) != 0 && (b.mask & (1 << a.layer)) != 0;
    }

    private static boolean heightsOverlap(Body a, Body b) {
        return a.bottom < b.top && b.bottom < a.top;
    }

    private boolean accepts(Body o, float y, int mask) {
        return o.valid && (mask & (1 << o.layer)) != 0 && y >= o.bottom && y <= o.top && (queryTriggers || !o.trigger);
    }

    /**
     * Whether the circle overlaps the body (strictly); if so, {@link #hitNormalX}, {@link #hitNormalZ} is the
     * direction to push the circle out and {@link #hitDepth} how far.
     */
    private boolean circleOverlap(float x, float z, float r, Body o) {
        if (o.circle) {
            float dx = x - o.cx;
            float dz = z - o.cz;
            float sum = r + o.r;
            float d2 = dx * dx + dz * dz;
            if (d2 >= sum * sum) {
                return false;
            }
            float d = (float) Math.sqrt(d2);
            if (d > 1e-9f) {
                hitNormalX = dx / d;
                hitNormalZ = dz / d;
            } else {
                hitNormalX = 1f;
                hitNormalZ = 0f;
            }
            hitDepth = sum - d;
            return true;
        }
        float maxSep = Float.NEGATIVE_INFINITY;
        int edge = 0;
        for (int i = 0; i < o.count; i++) {
            float s = o.nx[i] * (x - o.px[i]) + o.nz[i] * (z - o.pz[i]);
            if (s > maxSep) {
                maxSep = s;
                edge = i;
            }
        }
        if (maxSep >= r) {
            return false;
        }
        if (maxSep <= 0f) {   // centre inside: out through the nearest edge
            hitNormalX = o.nx[edge];
            hitNormalZ = o.nz[edge];
            hitDepth = r - maxSep;
            return r > 0f || maxSep < 0f;
        }
        float bestD2 = Float.POSITIVE_INFINITY;
        float qx = 0f;
        float qz = 0f;
        for (int i = 0; i < o.count; i++) {
            int j = (i + 1) % o.count;
            float ex = o.px[j] - o.px[i];
            float ez = o.pz[j] - o.pz[i];
            float l2 = ex * ex + ez * ez;
            float t = l2 > 0f ? ((x - o.px[i]) * ex + (z - o.pz[i]) * ez) / l2 : 0f;
            t = Math.max(0f, Math.min(1f, t));
            float cx = o.px[i] + ex * t;
            float cz = o.pz[i] + ez * t;
            float d2 = (x - cx) * (x - cx) + (z - cz) * (z - cz);
            if (d2 < bestD2) {
                bestD2 = d2;
                qx = cx;
                qz = cz;
            }
        }
        if (bestD2 >= r * r) {
            return false;
        }
        float d = (float) Math.sqrt(bestD2);
        if (d > 1e-9f) {
            hitNormalX = (x - qx) / d;
            hitNormalZ = (z - qz) / d;
        } else {
            hitNormalX = o.nx[edge];
            hitNormalZ = o.nz[edge];
        }
        hitDepth = r - d;
        return true;
    }

    /** Whether the point is inside or on the body. */
    private static boolean contains(Body o, float x, float z) {
        if (o.circle) {
            float dx = x - o.cx;
            float dz = z - o.cz;
            return dx * dx + dz * dz <= o.r * o.r;
        }
        for (int i = 0; i < o.count; i++) {
            if (o.nx[i] * (x - o.px[i]) + o.nz[i] * (z - o.pz[i]) > 0f) {
                return false;
            }
        }
        return true;
    }

    /** Whether two bodies overlap (shapes only). */
    private boolean bodiesOverlap(Body a, Body b) {
        if (a.circle) {
            return circleOverlap(a.cx, a.cz, a.r, b) || a.r == 0f && contains(b, a.cx, a.cz);
        }
        if (b.circle) {
            return circleOverlap(b.cx, b.cz, b.r, a) || b.r == 0f && contains(a, b.cx, b.cz);
        }
        return !separated(a, b) && !separated(b, a);
    }

    /** Whether one of {@code a}'s edges separates the polygons. */
    private static boolean separated(Body a, Body b) {
        for (int i = 0; i < a.count; i++) {
            float min = Float.POSITIVE_INFINITY;
            for (int k = 0; k < b.count; k++) {
                min = Math.min(min, a.nx[i] * (b.px[k] - a.px[i]) + a.nz[i] * (b.pz[k] - a.pz[i]));
            }
            if (min >= 0f) {
                return true;
            }
        }
        return false;
    }

    /**
     * Casts a circle of radius {@code r} (0: a ray) from (x, z) along the unit (ux, uz) against the body; on a hit
     * within {@code max}, {@link #castT} is the distance and {@link #hitNormalX}, {@link #hitNormalZ} the normal.
     */
    private boolean cast(Body o, float x, float z, float ux, float uz, float r, float max) {
        if (circleOverlap(x, z, r, o) || contains(o, x, z)) {   // starts inside or touching inside
            castT = 0f;
            hitNormalX = -ux;
            hitNormalZ = -uz;
            return true;
        }
        if (o.circle) {
            return castCircle(o.cx, o.cz, o.r + r, x, z, ux, uz, max);
        }
        float best = Float.POSITIVE_INFINITY;
        float bnx = 0f;
        float bnz = 0f;
        for (int i = 0; i < o.count; i++) {
            float nx = o.nx[i];
            float nz = o.nz[i];
            float den = nx * ux + nz * uz;
            if (den >= 0f) {
                continue;   // the edge faces away from the motion
            }
            float s0 = nx * (x - o.px[i]) + nz * (z - o.pz[i]);
            float t = (r - s0) / den;
            if (t < 0f || t > max || t >= best) {
                continue;
            }
            int j = (i + 1) % o.count;
            float ex = o.px[j] - o.px[i];
            float ez = o.pz[j] - o.pz[i];
            float l2 = ex * ex + ez * ez;
            float hx = x + ux * t - nx * r - o.px[i];
            float hz = z + uz * t - nz * r - o.pz[i];
            float along = hx * ex + hz * ez;
            if (along >= 0f && along <= l2) {
                best = t;
                bnx = nx;
                bnz = nz;
            }
        }
        if (r > 0f) {
            for (int i = 0; i < o.count; i++) {
                if (castCircle(o.px[i], o.pz[i], r, x, z, ux, uz, Math.min(max, best)) && castT < best) {
                    best = castT;
                    bnx = hitNormalX;
                    bnz = hitNormalZ;
                }
            }
        }
        if (best == Float.POSITIVE_INFINITY) {
            return false;
        }
        castT = best;
        hitNormalX = bnx;
        hitNormalZ = bnz;
        return true;
    }

    /** A ray from (x, z) along unit (ux, uz) against a circle of radius r at (cx, cz), from outside. */
    private boolean castCircle(float cx, float cz, float r, float x, float z, float ux, float uz, float max) {
        float fx = x - cx;
        float fz = z - cz;
        float b = fx * ux + fz * uz;
        float c = fx * fx + fz * fz - r * r;
        if (c > 0f && b > 0f) {
            return false;
        }
        float disc = b * b - c;
        if (disc < 0f) {
            return false;
        }
        float t = -b - (float) Math.sqrt(disc);
        if (t < 0f) {
            t = 0f;
        }
        if (t > max) {
            return false;
        }
        castT = t;
        float px = x + ux * t - cx;
        float pz = z + uz * t - cz;
        float len = (float) Math.sqrt(px * px + pz * pz);
        if (len > 1e-9f) {
            hitNormalX = px / len;
            hitNormalZ = pz / len;
        } else {
            hitNormalX = -ux;
            hitNormalZ = -uz;
        }
        return true;
    }

    // ------------------------------------------------------------------------------------------------
    // Debug drawing
    // ------------------------------------------------------------------------------------------------

    /**
     * Writes the world XZ outline of the entity's collider into {@code out} (cleared first) as x, z pairs (a circle
     * as 24 corners); returns {@code out}, empty when the entity has no valid collider. For debug drawing; allocates.
     */
    public static FloatArray outline(World world, int entity, FloatArray out) {
        Objects.requireNonNull(out, "out");
        out.clear();
        Collider c = world.get(entity, Collider.class);
        if (c == null || world.get(entity, Transform.class) == null) {
            return out;
        }
        Body b = new Body();
        if (b.build(c, world.transforms().getWorldMatrix(entity, new Matrix4())) != null) {
            return out;
        }
        if (b.circle) {
            for (int i = 0; i < CIRCLE_SEGMENTS; i++) {
                double a = Math.PI * 2 * i / CIRCLE_SEGMENTS;
                out.add(b.cx + b.r * (float) Math.cos(a), b.cz + b.r * (float) Math.sin(a));
            }
        } else {
            for (int i = 0; i < b.count; i++) {
                out.add(b.px[i], b.pz[i]);
            }
        }
        return out;
    }

    /** The world height range of the entity's collider ({@code out[0]} bottom, {@code out[1]} top); for drawing. */
    public static float[] heights(World world, int entity, float[] out) {
        Collider c = world.get(entity, Collider.class);
        if (c != null && world.get(entity, Transform.class) != null) {
            float y = world.transforms().getWorldMatrix(entity, new Matrix4()).val[Matrix4.M13];
            out[0] = y + c.minY;
            out[1] = y + c.maxY;
        }
        return out;
    }
}
