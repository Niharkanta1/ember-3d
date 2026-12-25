package dev.ember3d.kit.cover;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.CoverKind;
import dev.ember3d.kit.ai.CoverPoints;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.combat.ShotHit;
import dev.ember3d.kit.combat.ShotQueries;
import java.util.Objects;

/**
 * Finds the {@link CoverEdge}s of a level (F3-162), from the places where its soldiers hide: from each it feels its way
 * along the wall to both sides. Call {@link #update} while the level loads, after the {@code CoverFinder}s are done, until
 * it is true.
 *
 * <pre>{@code
 * CoverEdges edges = new CoverEdges(world, cover, new PhysicsShots(physics));
 * while (!edges.update(5f)) { }         // milliseconds
 * CoverEdge e = edges.lookedAt(feet, look, 2.2f);
 * }</pre>
 */
@PublicApi
public final class CoverEdges {

    /** Heights above the ground where the cover has to be, in metres. */
    private static final float KNEE = 0.4f;
    private static final float LOW = 0.9f;
    private static final float HIGH = 1.5f;
    /** Between two feels along a wall. */
    private static final float STEP = 0.25f;
    /** An end is found this exactly. */
    private static final float EXACT = 0.02f;
    /** Longer edges end here. */
    private static final float LONGEST = 30f;
    /** A wall may turn by so much, as the cosine, or go back by so many metres in a step, and go on. */
    private static final float STRAIGHT = 0.985f;
    private static final float SAME_LINE = 0.06f;
    /** The ground may rise or fall by so much in a step. */
    private static final float GROUND = 0.2f;
    /** The place of a navmesh may be so much above or below the ground. */
    private static final float MESH = 0.4f;
    /** Narrower covers hide nobody. */
    private static final float NARROWEST = 0.5f;
    /** Two ends so near to each other are one corner, in metres. */
    private static final float CORNER = 1.35f;

    /** Layers that hide, and that stand in the way. */
    public int mask = ~0;
    /** The middle of the character is so far from the cover, in metres. */
    public float gap = 0.42f;
    /** Half its width: it stops so far before the end of the cover. */
    public float half = 0.33f;

    private final World world;
    private final CoverPoints points;
    private final ShotQueries shots;
    private final Array<CoverEdge> edges = new Array<>();
    private final ShotHit hit = new ShotHit();
    private final ShotHit other = new ShotHit();
    /** Characters hide nothing and are in nobody's way: they go on. */
    private final IntArray passed = new IntArray();
    private final Vector3 a = new Vector3();
    private final Vector3 b = new Vector3();
    private final Vector3 n = new Vector3();
    private final Vector3 t = new Vector3();
    private final Vector3 wall = new Vector3();
    private final Vector3 place = new Vector3();
    private final Vector3 place2 = new Vector3();
    private final Vector3 facing = new Vector3();
    private int next;
    private boolean linked;

    public CoverEdges(World world, CoverPoints points, ShotQueries shots) {
        this.world = Objects.requireNonNull(world, "world");
        this.points = Objects.requireNonNull(points, "points");
        this.shots = Objects.requireNonNull(shots, "shots");
    }

    /**
     * Goes on finding.
     *
     * @param millis about how long it may take now
     * @return whether it is done
     */
    public boolean update(float millis) {
        long until = System.nanoTime() + (long) (millis * 1e6f);
        for (; next < points.size(); next++) {
            if (System.nanoTime() > until) {
                return false;
            }
            if (points.kind(next) != null) {
                find(points.place(next, place), points.facing(next, facing), points.kind(next));
            }
        }
        if (!linked) {
            link();
            linked = true;
        }
        return true;
    }

    /** Forgets all of them and begins again. */
    public void clear() {
        for (CoverEdge e : edges) {
            e.gone = true;
        }
        edges.clear();
        next = 0;
        linked = false;
    }

    public int size() {
        return edges.size;
    }

    public CoverEdge get(int index) {
        return edges.get(index);
    }

    /** The cover broke, or was taken away. */
    public void remove(CoverEdge edge) {
        edge.gone = true;
        edges.removeValue(edge, true);
    }

    /**
     * The cover that one looks at: the nearest whose line is within {@code reach} metres and not more than 50 degrees
     * aside, or that one stands at already.
     *
     * @param feet where one stands
     * @param look the way of the view; its height does not matter
     * @return null if there is none
     */
    public CoverEdge lookedAt(Vector3 feet, Vector3 look, float reach) {
        return lookedAt(feet, look, reach, 0.64f, null);
    }

    /** The same, within an angle given as its cosine, and without one edge. */
    CoverEdge lookedAt(Vector3 feet, Vector3 look, float reach, float cos, CoverEdge not) {
        float length = (float) Math.sqrt(look.x * look.x + look.z * look.z);
        if (length < 1e-4f) {
            return null;
        }
        float lx = look.x / length;
        float lz = look.z / length;
        CoverEdge best = null;
        float least = Float.MAX_VALUE;
        for (int i = 0; i < edges.size; i++) {
            CoverEdge e = edges.get(i);
            if (e == not || Math.min(Math.abs(e.from.y - feet.y), Math.abs(e.to.y - feet.y)) > 1f) {
                continue;
            }
            if (e.normal.x * lx + e.normal.z * lz > -0.15f) {   // seen from behind, or along it
                continue;
            }
            // where the view meets its line, held to the edge
            float into = -(e.normal.x * lx + e.normal.z * lz);
            float before = (feet.x - e.from.x) * e.normal.x + (feet.z - e.from.z) * e.normal.z;
            a.set(feet).add(lx * Math.max(0f, before) / into, 0f, lz * Math.max(0f, before) / into);
            e.at(e.nearest(a), b);
            float dx = b.x - feet.x;
            float dz = b.z - feet.z;
            float away = (float) Math.sqrt(dx * dx + dz * dz);
            if (before < -0.6f || away > reach || away > 0.5f && (dx * lx + dz * lz) / away < cos) {
                continue;
            }
            float aside = away > 1e-3f ? 1f - (dx * lx + dz * lz) / away : 0f;
            float score = away * (1f + 2f * aside);
            if (score < least) {
                least = score;
                best = e;
            }
        }
        return best;
    }

    private boolean ray(Vector3 from, Vector3 way, float distance, ShotHit out) {
        passed.clear();
        while (shots.raycast(from, way, distance, mask, passed, out)) {
            if (!goesOn(out)) {
                return true;
            }
        }
        return false;
    }

    private boolean ball(Vector3 from, float radius, Vector3 way, float distance, ShotHit out) {
        passed.clear();
        while (shots.sphereCast(from, radius, way, distance, mask, passed, out)) {
            if (!goesOn(out)) {
                return true;
            }
        }
        return false;
    }

    /** Whether it met a character, which it passes next time. */
    private boolean goesOn(ShotHit met) {
        if (met.entity == World.NONE || passed.contains(met.entity)
                || !world.has(met.entity, CharacterController.class)) {
            return false;
        }
        passed.add(met.entity);
        return true;
    }

    private boolean cast(Vector3 from, float up, float x, float z, float distance) {
        return ray(a.set(from.x, from.y + up, from.z), b.set(x, 0f, z), distance, hit);
    }

    private void find(Vector3 at, Vector3 to, CoverKind kind) {
        if (!cast(at, KNEE, to.x, to.z, 1.6f) || Math.abs(hit.normal.y) > 0.3f) {
            return;
        }
        n.set(hit.normal.x, 0f, hit.normal.z).nor();
        if (-(n.x * to.x + n.z * to.z) < 0.7f) {
            return;
        }
        t.set(n.z, 0f, -n.x);
        wall.set(hit.point.x, at.y, hit.point.z);
        for (CoverEdge e : edges) {   // found from another place already
            float off = (wall.x + n.x * gap - e.from.x) * e.normal.x + (wall.z + n.z * gap - e.from.z) * e.normal.z;
            float along = (wall.x - e.from.x) * e.normal.z - (wall.z - e.from.z) * e.normal.x;
            if (e.normal.dot(n) > STRAIGHT && Math.abs(off) < 0.15f && along > -0.4f && along < e.length() + 0.4f
                    && Math.abs(e.from.y - at.y) < 1.2f && e.kind == kind) {
                return;
            }
        }
        float ground = ground(0f, at.y, MESH);
        if (Float.isNaN(ground) || !covers(0f, ground, kind)) {
            return;
        }
        CoverEdge edge = new CoverEdge();
        edge.normal.set(n);
        edge.kind = kind;
        edge.body = hit.entity;
        edge.gap = gap;
        end(edge, kind, ground, -1f);
        end(edge, kind, ground, 1f);
        float whole = (edge.to.x - edge.from.x) * t.x + (edge.to.z - edge.from.z) * t.z;
        if (whole < 0f) {   // narrower than the character is wide
            if (whole + 2f * half < NARROWEST) {
                return;
            }
            edge.from.lerp(edge.to, 0.5f);
            edge.to.set(edge.from);
            edge.overFrom += whole / 2f;
            edge.overTo += whole / 2f;
        }
        edges.add(edge);
    }

    /** Where one stands behind the wall, so many metres along it; its height is not set. */
    private Vector3 stand(float along, Vector3 out) {
        return out.set(wall.x + n.x * gap + t.x * along, 0f, wall.z + n.z * gap + t.z * along);
    }

    /** The height of the ground there, near to a height, or NaN. */
    private float ground(float along, float near, float off) {
        stand(along, a).y = near + 0.5f;
        return ray(a, b.set(0f, -1f, 0f), 0.5f + off + 0.1f, other) && other.normal.y > 0.7f
                && Math.abs(other.point.y - near) < off ? other.point.y : Float.NaN;
    }

    private boolean covers(float along, float ground, CoverKind kind) {
        stand(along, place2).y = ground;
        if (!cast(place2, LOW, -n.x, -n.z, gap + 0.3f) || !straight()
                || !cast(place2, KNEE, -n.x, -n.z, gap + 0.3f) || !straight()) {
            return false;
        }
        // a high one is as high there; a low one goes on before a higher wall as well
        return kind == CoverKind.LOW ? !cast(place2, HIGH, -n.x, -n.z, gap + 0.3f)
                : cast(place2, HIGH, -n.x, -n.z, gap + 0.3f) && straight();
    }

    private boolean straight() {
        return hit.normal.x * n.x + hit.normal.z * n.z > STRAIGHT && Math.abs(hit.distance - gap) < SAME_LINE;
    }

    /** Nothing in the way of the body from one place to the next. */
    private boolean free(float from, float to, float ground) {
        stand(from, a).y = ground + 0.75f;
        return !ball(a, half - 0.05f, b.set(t).scl(Math.signum(to - from)), Math.abs(to - from), other);
    }

    private void end(CoverEdge edge, CoverKind kind, float ground, float sign) {
        float good = 0f;
        float height = ground;
        boolean blocked = false;
        boolean wallEnds = false;
        while (good < LONGEST) {
            float to = good + STEP;
            if (!free(sign * good, sign * to, height)) {
                blocked = true;
                break;
            }
            float g = ground(sign * to, height, GROUND);
            if (Float.isNaN(g)) {
                break;   // a step or an abyss
            }
            if (!covers(sign * to, g, kind)) {
                float bad = to;
                while (bad - good > EXACT) {
                    float middle = (good + bad) / 2f;
                    if (covers(sign * middle, height, kind)) {
                        good = middle;
                    } else {
                        bad = middle;
                    }
                }
                wallEnds = true;
                break;
            }
            good = to;
            height = g;
        }
        float stop = wallEnds ? good - half : good;
        boolean open = wallEnds && opens(sign, good, height);
        Vector3 out = sign < 0f ? edge.from : edge.to;
        stand(sign * stop, out).y = height;
        float over = blocked || !wallEnds ? 0f : half;
        if (sign < 0f) {
            edge.openFrom = open;
            edge.overFrom = over;
        } else {
            edge.openTo = open;
            edge.overTo = over;
        }
    }

    /** Whether one can lean out there and shoot past the end of the wall. */
    private boolean opens(float sign, float end, float height) {
        stand(sign * (end + 0.45f), a).y = height + 1.3f;
        if (ray(a, b.set(-n.x, 0f, -n.z), gap + 2f, other)) {
            return false;
        }
        stand(sign * (end - half), a).y = height + 1.3f;
        return !ray(a, b.set(t).scl(sign), half + 0.45f, other);
    }

    private void link() {
        for (int i = 0; i < edges.size; i++) {
            CoverEdge e = edges.get(i);
            e.nextTo = corner(e, e.to, e.along(t).cpy());
            e.nextFrom = corner(e, e.from, e.along(t).cpy().scl(-1f));
        }
    }

    private CoverEdge corner(CoverEdge e, Vector3 end, Vector3 way) {
        CoverEdge best = null;
        float least = CORNER;
        for (int i = 0; i < edges.size; i++) {
            CoverEdge o = edges.get(i);
            if (o == e || o.normal.dot(e.normal) > 0.9f || o.normal.dot(e.normal) < -0.3f) {
                continue;
            }
            float away = Math.min(o.from.dst(end), o.to.dst(end));
            if (away >= least) {
                continue;
            }
            boolean turnsBack = o.normal.dot(way) < -0.3f;   // an inner corner: its wall stands in the way
            Vector3 near = o.from.dst2(end) < o.to.dst2(end) ? o.from : o.to;
            if (turnsBack || walks(end, turn(e, o, end, near), near)) {
                least = away;
                best = o;
            }
        }
        return best;
    }

    /** The outer corner that one goes round: where the lines of both edges meet. */
    static Vector3 turn(CoverEdge e, CoverEdge o, Vector3 end, Vector3 near) {
        // end + s * along(e) is on the line of o
        float ax = e.normal.z;
        float az = -e.normal.x;
        float d = ax * o.normal.x + az * o.normal.z;
        if (Math.abs(d) < 0.1f) {
            return new Vector3(end).lerp(near, 0.5f);
        }
        float s = ((near.x - end.x) * o.normal.x + (near.z - end.z) * o.normal.z) / d;
        return new Vector3(end.x + ax * s, (end.y + near.y) / 2f, end.z + az * s);
    }

    private boolean walks(Vector3 from, Vector3 over, Vector3 to) {
        return clear(from, over) && clear(over, to);
    }

    private boolean clear(Vector3 from, Vector3 to) {
        b.set(to).sub(from);
        b.y = 0f;
        float far = b.len();
        return far < 0.02f || !ball(a.set(from).add(0f, 0.75f, 0f), half - 0.05f, b, far, other);
    }

    /** Whether the cover still stands behind an edge at a place; a ray. */
    boolean stands(CoverEdge edge, Vector3 feet) {
        return ray(a.set(feet).add(0f, KNEE + 0.1f, 0f), b.set(edge.normal).scl(-1f), gap + 0.6f, other);
    }

    /** Nobody in the way of a run from place to place; walls only. */
    boolean freeWay(Vector3 from, Vector3 to) {
        return clear(from, to);
    }
}
