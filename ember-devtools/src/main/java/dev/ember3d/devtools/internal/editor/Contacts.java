package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * What stands round a moving thing (F3-169): the triangles of the scene, and where boxes meet them. Exact, by the
 * separating axes of a box and a triangle; boxes are moved, never turned. Made when a move begins.
 */
final class Contacts {

    /** So deep in something is not in it: maps keep places in millimetres. */
    static final float SKIN = 0.001f;
    private static final int PAIR_TRIANGLES = 3000;
    private static final int PAIR_ENDS = 8;
    private static final int PAIR_BOXES = 4;

    /** A model of the scene. @param tree is asked when something comes near @param box in the space of {@code pose} */
    record Solid(int entity, Supplier<TriangleTree> tree, BoundingBox box, Matrix4 pose, Matrix4 back,
            BoundingBox bounds) {

        Solid(int entity, Supplier<TriangleTree> tree, BoundingBox box, Matrix4 pose) {
            this(entity, tree, box, pose, new Matrix4(pose).inv(), new BoundingBox(box).mul(pose));
        }

        TriangleTree triangles() {
            return tree.get();
        }
    }

    /** @param share of the way until it touches @param normal of what is touched, against the way */
    record Touch(float share, Vector3 normal, int entity) {
    }

    private final List<Solid> solids;

    // The triangles near the thing: nine numbers each, and whose they are.
    private double[] near = new double[9 * 64];
    private int[] owner = new int[64];
    private int count;
    private boolean single;     // they are those near one box of the shape
    private final List<Solid> close = new ArrayList<>();   // whose boxes come near
    private final Map<SolidShape.Box, List<Solid>> closeTo = new IdentityHashMap<>();   // the same for one box of many
    private final IntArray found = new IntArray();
    private final BoundingBox box = new BoundingBox();
    private final double[] low = new double[3];    // of the space one box goes through, see through()
    private final double[] high = new double[3];
    private final Vector3 v = new Vector3();

    // What between() found.
    private double enter;       // of the box without its skin; only says whether it is met
    private double exit;
    private double enterFull;   // of the whole box
    private double exitFull;
    private double nx;
    private double ny;
    private double nz;
    private final double[] local = new double[9];
    private final double[] way = new double[3];
    private final double[] half = new double[3];
    private final double[] axis = new double[3];
    private boolean entered;    // on some axis, which is kept in axis, against the way
    private final double[] normal = new double[3];

    Contacts(List<Solid> solids) {
        this.solids = solids;
    }

    /** The models whose boxes come this near to a box in the world. */
    List<Solid> around(BoundingBox place, float distance) {
        BoundingBox wide = new BoundingBox(new Vector3(place.min).sub(distance), new Vector3(place.max).add(distance));
        return solids.stream().filter(s -> meets(s.bounds(), wide.min, wide.max)).toList();
    }

    /** How far of the way the shape gets, or null when it meets nothing. What it stands in already does not count. */
    Touch sweep(SolidShape shape, Vector3 from, Vector3 by) {
        BoundingBox space = shape.bounds();
        space.min.add(from);
        space.max.add(from);
        space.ext(new Vector3(space.min).add(by));
        space.ext(new Vector3(space.max).add(by));
        collect(shape, space, SKIN);
        return sweepNear(shape, from, by);
    }

    private Touch sweepNear(SolidShape shape, Vector3 from, Vector3 by) {
        double least = Double.MAX_VALUE;
        Vector3 against = new Vector3();
        int whose = -1;
        for (SolidShape.Box box : shape.boxes()) {
            through(box, from, by, Math.max(0, Math.min(1, least)));   // nothing behind the nearest matters
            for (int t = 0; t < count; t++) {
                if (isNear(t) && between(box, from, t, by, SKIN) && enter >= 0 && enter <= 1 && enterFull < least) {
                    least = enterFull;
                    against.set((float) nx, (float) ny, (float) nz);
                    whose = owner[t];
                }
            }
        }
        return whose < 0 && least == Double.MAX_VALUE ? null
                : new Touch((float) Math.max(0, Math.min(1, least)), against.nor(), whose);
    }

    /** Whether the shape is deeper than this in anything. */
    boolean overlaps(SolidShape shape, Vector3 at, float deeper) {
        return !shape.isEmpty() && overlapped(shape, at, deeper, true).size > 0;
    }

    /** The entities the shape is deeper than this in. */
    IntSet overlapped(SolidShape shape, Vector3 at, float deeper) {
        return overlapped(shape, at, deeper, false);
    }

    private IntSet overlapped(SolidShape shape, Vector3 at, float deeper, boolean one) {
        BoundingBox space = shape.bounds();
        space.min.add(at);
        space.max.add(at);
        collect(shape, space, 0f);
        IntSet out = new IntSet();
        for (SolidShape.Box box : shape.boxes()) {
            through(box, at, Vector3.Zero, 0);
            for (int t = 0; t < count; t++) {
                if (isNear(t) && !out.contains(owner[t]) && between(box, at, t, Vector3.Zero, deeper)) {
                    out.add(owner[t]);
                    if (one) {
                        return out;
                    }
                }
            }
        }
        for (SolidShape.Box box : shape.boxes()) {
            Vector3 middle = new Vector3(box.middle()).add(at);
            for (Solid solid : closeTo(box)) {
                if (!out.contains(solid.entity()) && solid.bounds().contains(middle) && inside(solid, middle)) {
                    out.add(solid.entity());
                }
            }
        }
        return out;
    }

    /** Whether a place is within a closed model: whichever way one looks, one sees it from behind. */
    private boolean inside(Solid solid, Vector3 place) {
        boolean mirrored = solid.pose().det3x3() < 0f;
        for (int side = 0; side < 4; side++) {   // up, down, right, left
            boolean up = side < 2;
            float far = side % 2 == 0 ? 1f : -1f;
            Vector3 to = new Vector3(place);
            BoundingBox b = solid.bounds();
            if (up) {
                to.y = far > 0f ? b.max.y : b.min.y;
            } else {
                to.x = far > 0f ? b.max.x : b.min.x;
            }
            BoundingBox line = new BoundingBox(place, to).mul(solid.back());
            found.clear();
            solid.triangles().near(line.min.sub(1e-4f), line.max.add(1e-4f), found);
            double nearest = Double.MAX_VALUE;
            boolean behind = false;
            for (int i = 0; i < found.size; i++) {
                corners(solid, found.get(i), local, 0);
                // The triangle seen along the line: does it hold the point, and how far is it?
                int p = up ? 0 : 1;
                int q = 2;
                int along = up ? 1 : 0;
                double px = up ? place.x : place.y;
                double pz = place.z;
                double a = cross(px, pz, local[p], local[q], local[3 + p], local[3 + q]);
                double c = cross(px, pz, local[3 + p], local[3 + q], local[6 + p], local[6 + q]);
                double d = cross(px, pz, local[6 + p], local[6 + q], local[p], local[q]);
                double whole = a + c + d;
                if (Math.abs(whole) < 1e-12 || !(a >= 0 && c >= 0 && d >= 0 || a <= 0 && c <= 0 && d <= 0)) {
                    continue;
                }
                double hit = (c * local[along] + d * local[3 + along] + a * local[6 + along]) / whole;
                double distance = (hit - (up ? place.y : place.x)) * far;
                if (distance >= 0 && distance < nearest) {
                    nearest = distance;
                    faceNormal();
                    behind = normal[along] * far * (mirrored ? -1 : 1) > 0;
                }
            }
            if (!behind) {
                return false;
            }
        }
        return true;
    }

    private static double cross(double px, double pz, double ax, double az, double bx, double bz) {
        return (ax - px) * (bz - pz) - (az - pz) * (bx - px);
    }

    /** Of the triangle in {@link #local}, by its winding; not of length 1. */
    private void faceNormal() {
        double ax = local[3] - local[0];
        double ay = local[4] - local[1];
        double az = local[5] - local[2];
        double bx = local[6] - local[0];
        double by = local[7] - local[1];
        double bz = local[8] - local[2];
        normal[0] = ay * bz - az * by;
        normal[1] = az * bx - ax * bz;
        normal[2] = ax * by - ay * bx;
    }

    /**
     * The shortest move after which the shape stands in nothing, or null when {@code furthest} is not enough. It goes
     * one or two straight ways, as out of a corner.
     *
     * @param off the side of a surface it has to stay on, or null
     */
    Vector3 free(SolidShape shape, Vector3 at, float furthest, Vector3 off) {
        if (!overlaps(shape, at, SKIN)) {
            return new Vector3();
        }
        BoundingBox space = shape.bounds();
        space.min.add(at);
        space.max.add(at);
        collect(shape, space, SKIN);
        List<Vector3> ways = new ArrayList<>();
        int sides = single ? 2 : 6;   // of what it stands in; with many boxes each way costs much
        for (SolidShape.Box box : shape.boxes()) {
            through(box, at, Vector3.Zero, 0);
            for (int t = 0; t < count; t++) {
                if (ways.size() < sides && isNear(t) && between(box, at, t, Vector3.Zero, SKIN)) {
                    System.arraycopy(near, t * 9, local, 0, 9);
                    faceNormal();
                    add(ways, new Vector3((float) normal[0], (float) normal[1], (float) normal[2]).nor(), off);
                }
            }
        }
        for (int i = 0; i < 6; i++) {
            add(ways, new Vector3(shape.boxes().get(0).axis(i / 2)).scl(i % 2 == 0 ? 1f : -1f), off);
        }
        collect(shape, space, furthest + SKIN);
        Vector3 best = null;
        double least = furthest;
        for (Vector3 one : ways) {
            double t = clear(shape, at, one, least);
            if (t < least) {
                least = t;
                best = new Vector3(one).scl((float) t);
            }
        }
        if (count > PAIR_TRIANGLES || shape.boxes().size() > PAIR_BOXES) {
            return best;
        }
        for (Vector3 one : ways) {
            for (double first : ends(shape, at, one, least)) {
                Vector3 there = new Vector3(at).mulAdd(one, (float) first);
                for (Vector3 two : ways) {
                    double same = one.dot(two);
                    if (Math.abs(same) > 0.99) {
                        continue;
                    }
                    double t = clear(shape, there, two, least);
                    double length = Math.sqrt(first * first + t * t + 2 * first * t * same);
                    if (length < least - 1e-5) {
                        least = length;
                        best = new Vector3(one).scl((float) first).mulAdd(two, (float) t);
                    }
                }
            }
        }
        return best;
    }

    private static void add(List<Vector3> ways, Vector3 way, Vector3 off) {
        if (off != null && way.dot(off) < -0.1f || way.isZero(0.5f)) {
            return;
        }
        for (Vector3 each : ways) {
            if (each.dot(way) > 0.999f) {
                return;
            }
        }
        ways.add(way);
    }

    /** How far the shape has to go that way until it is out of everything near; the largest number for never. */
    double exit(SolidShape shape, Vector3 at, Vector3 unit, float furthest) {
        BoundingBox space = shape.bounds();
        space.min.add(at);
        space.max.add(at);
        space.ext(new Vector3(space.min).mulAdd(unit, furthest));
        space.ext(new Vector3(space.max).mulAdd(unit, furthest));
        collect(shape, space, SKIN);
        return clear(shape, at, unit, furthest);
    }

    private double clear(SolidShape shape, Vector3 at, Vector3 unit, double furthest) {
        List<double[]> held = new ArrayList<>();
        for (SolidShape.Box box : shape.boxes()) {
            int first = held.size();
            through(box, at, unit, furthest);
            for (int t = 0; t < count; t++) {
                if (isNear(t) && between(box, at, t, unit, SKIN) && exit > 0 && enter < furthest) {
                    held.add(new double[] {enter, exitFull});
                }
            }
            List<double[]> its = held.subList(first, held.size());
            its.sort(Comparator.comparingDouble(e -> e[0]));
            double to = 0;
            for (double[] each : its) {
                to = each[0] < to + 1e-7 ? Math.max(to, each[1]) : to;
            }
            if (to >= furthest) {
                return Double.MAX_VALUE;   // this box alone does not get out
            }
        }
        held.sort(Comparator.comparingDouble(e -> e[0]));
        double to = 0;
        int next = 0;
        while (to < furthest) {
            while (next < held.size() && held.get(next)[0] < to + 1e-7) {
                to = Math.max(to, held.get(next++)[1]);
            }
            if (to >= furthest) {
                break;
            }
            if (!within(shape, new Vector3(at).mulAdd(unit, (float) to))) {
                return to;
            }
            if (next >= held.size()) {
                break;
            }
            to = Math.max(to, held.get(next++)[1]);   // it is in the middle of something thick: on to its far side
        }
        return Double.MAX_VALUE;
    }

    private boolean within(SolidShape shape, Vector3 at) {
        for (SolidShape.Box box : shape.boxes()) {
            Vector3 middle = new Vector3(box.middle()).add(at);
            for (Solid solid : closeTo(box)) {
                if (solid.bounds().contains(middle) && inside(solid, middle)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Where the triangles it stands in now end that way. */
    private double[] ends(SolidShape shape, Vector3 at, Vector3 unit, double furthest) {
        double[] out = new double[PAIR_ENDS];
        int n = 0;
        for (SolidShape.Box box : shape.boxes()) {
            through(box, at, Vector3.Zero, 0);
            for (int t = 0; t < count && n < PAIR_ENDS; t++) {
                if (isNear(t) && between(box, at, t, unit, SKIN) && enter <= 0 && exit > 0 && exitFull < furthest) {
                    boolean known = false;
                    for (int i = 0; i < n; i++) {
                        known |= Math.abs(out[i] - exitFull) < 1e-4;
                    }
                    if (!known) {
                        out[n++] = exitFull;
                    }
                }
            }
        }
        return Arrays.copyOf(out, n);
    }

    // ---- Triangles near ----

    private static boolean meets(BoundingBox b, Vector3 min, Vector3 max) {
        return b.min.x <= max.x && b.max.x >= min.x && b.min.y <= max.y && b.max.y >= min.y && b.min.z <= max.z
                && b.max.z >= min.z;
    }

    /** What is in a space. Of a shape of many boxes, {@link #through} reads the triangles near each by itself. */
    private void collect(SolidShape shape, BoundingBox space, float wider) {
        Vector3 min = new Vector3(space.min).sub(wider);
        Vector3 max = new Vector3(space.max).add(wider);
        close.clear();
        for (Solid solid : solids) {
            if (meets(solid.bounds(), min, max)) {
                close.add(solid);
            }
        }
        count = 0;
        single = shape.boxes().size() > PAIR_BOXES;
        if (!single) {
            triangles(close, min, max);
            return;
        }
        closeTo.clear();
        BoundingBox whole = shape.bounds();
        Vector3 less = new Vector3(min).sub(whole.min);   // as much as the space is larger than the shape
        Vector3 more = new Vector3(max).sub(whole.max);
        for (SolidShape.Box each : shape.boxes()) {
            Vector3 reach = new Vector3(each.reach(Vector3.X), each.reach(Vector3.Y), each.reach(Vector3.Z));
            Vector3 low = new Vector3(each.middle()).sub(reach).add(less);
            Vector3 high = new Vector3(each.middle()).add(reach).add(more);
            List<Solid> its = new ArrayList<>();
            for (Solid solid : close) {
                if (meets(solid.bounds(), low, high)) {
                    its.add(solid);
                }
            }
            closeTo.put(each, its);
        }
    }

    private List<Solid> closeTo(SolidShape.Box box) {
        return single ? closeTo.get(box) : close;
    }

    private void triangles(List<Solid> of, Vector3 min, Vector3 max) {
        count = 0;
        for (Solid solid : of) {
            if (!meets(solid.bounds(), min, max)) {
                continue;
            }
            box.min.set(min);
            box.max.set(max);
            box.update();
            box.mul(solid.back());
            found.clear();
            solid.triangles().near(box.min, box.max, found);
            for (int i = 0; i < found.size; i++) {
                if (count == owner.length) {
                    owner = Arrays.copyOf(owner, count * 2);
                    near = Arrays.copyOf(near, count * 18);
                }
                corners(solid, found.get(i), near, count * 9);
                if (outside(count, min, max)) {
                    continue;
                }
                owner[count++] = solid.entity();
            }
        }
    }

    /** Sets the space that a box goes through, for {@link #isNear}. */
    private void through(SolidShape.Box box, Vector3 at, Vector3 by, double times) {
        for (int a = 0; a < 3; a++) {
            Vector3 world = a == 0 ? Vector3.X : a == 1 ? Vector3.Y : Vector3.Z;
            double middle = (double) box.middle().dot(world) + at.dot(world);
            double reach = box.reach(world) + 1e-5;
            double gone = by.dot(world) * times;
            low[a] = middle - reach + Math.min(0, gone);
            high[a] = middle + reach + Math.max(0, gone);
        }
        if (single) {
            triangles(closeTo(box), new Vector3((float) low[0], (float) low[1], (float) low[2]).sub(SKIN),
                    new Vector3((float) high[0], (float) high[1], (float) high[2]).add(SKIN));
        }
    }

    private boolean isNear(int triangle) {
        int i = triangle * 9;
        for (int a = 0; a < 3; a++, i++) {
            double p = near[i];
            double q = near[i + 3];
            double r = near[i + 6];
            if (p < low[a] && q < low[a] && r < low[a] || p > high[a] && q > high[a] && r > high[a]) {
                return false;
            }
        }
        return true;
    }

    private boolean outside(int triangle, Vector3 min, Vector3 max) {
        for (int a = 0; a < 3; a++) {
            double p = near[triangle * 9 + a];
            double q = near[triangle * 9 + 3 + a];
            double r = near[triangle * 9 + 6 + a];
            if (Math.max(p, Math.max(q, r)) < (a == 0 ? min.x : a == 1 ? min.y : min.z)
                    || Math.min(p, Math.min(q, r)) > (a == 0 ? max.x : a == 1 ? max.y : max.z)) {
                return true;
            }
        }
        return false;
    }

    private void corners(Solid solid, int triangle, double[] out, int at) {
        TriangleTree tree = solid.triangles();
        for (int c = 0; c < 3; c++) {
            int i = tree.indices[triangle * 3 + c] * 3;
            v.set(tree.vertices[i], tree.vertices[i + 1], tree.vertices[i + 2]).mul(solid.pose());
            out[at + c * 3] = v.x;
            out[at + c * 3 + 1] = v.y;
            out[at + c * 3 + 2] = v.z;
        }
    }

    // ---- A box and a triangle ----

    /**
     * When a moving box is in a triangle, in parts of {@code by}: from {@link #enter} to {@link #exit}. False when
     * never. A box that does not move is in it always or never.
     *
     * @param skin the box is this much smaller on every side
     */
    private boolean between(SolidShape.Box box, Vector3 at, int triangle, Vector3 by, float skin) {
        double mx = box.middle().x + (double) at.x;
        double my = box.middle().y + (double) at.y;
        double mz = box.middle().z + (double) at.z;
        for (int a = 0; a < 3; a++) {
            Vector3 u = box.axis(a);
            for (int c = 0; c < 3; c++) {
                int i = triangle * 9 + c * 3;
                local[c * 3 + a] = (near[i] - mx) * u.x + (near[i + 1] - my) * u.y + (near[i + 2] - mz) * u.z;
            }
            way[a] = by.x * (double) u.x + by.y * (double) u.y + by.z * (double) u.z;
        }
        half[0] = box.half().x;
        half[1] = box.half().y;
        half[2] = box.half().z;
        enter = Double.NEGATIVE_INFINITY;
        exit = Double.POSITIVE_INFINITY;
        enterFull = Double.NEGATIVE_INFINITY;
        exitFull = Double.POSITIVE_INFINITY;
        entered = false;
        for (int a = 0; a < 3; a++) {
            if (!along(a == 0 ? 1 : 0, a == 1 ? 1 : 0, a == 2 ? 1 : 0, skin)) {
                return false;
            }
        }
        faceNormal();
        if (!along(normal[0], normal[1], normal[2], skin)) {
            return false;
        }
        for (int e = 0; e < 3; e++) {
            int p = e * 3;
            int q = (e + 1) % 3 * 3;
            double x = local[q] - local[p];
            double y = local[q + 1] - local[p + 1];
            double z = local[q + 2] - local[p + 2];
            if (!along(0, -z, y, skin) || !along(z, 0, -x, skin) || !along(-y, x, 0, skin)) {
                return false;
            }
        }
        if (entered) {   // back to the world
            nx = axis[0] * box.x().x + axis[1] * box.y().x + axis[2] * box.z().x;
            ny = axis[0] * box.x().y + axis[1] * box.y().y + axis[2] * box.z().y;
            nz = axis[0] * box.x().z + axis[1] * box.y().z + axis[2] * box.z().z;
        }
        return true;
    }

    /** One axis: false when they are apart on it all the time. */
    private boolean along(double x, double y, double z, double skin) {
        double length = Math.sqrt(x * x + y * y + z * z);
        if (length < 1e-9) {
            return true;   // an edge along the box's own: another axis says it
        }
        x /= length;
        y /= length;
        z /= length;
        double p = local[0] * x + local[1] * y + local[2] * z;
        double q = local[3] * x + local[4] * y + local[5] * z;
        double r = local[6] * x + local[7] * y + local[8] * z;
        double low = Math.min(p, Math.min(q, r));
        double high = Math.max(p, Math.max(q, r));
        double full = Math.abs(x) * half[0] + Math.abs(y) * half[1] + Math.abs(z) * half[2];
        double less = Math.max(full * 0.05, full - skin);
        double speed = way[0] * x + way[1] * y + way[2] * z;
        if (Math.abs(speed) < 1e-9) {
            return low < less && high > -less;
        }
        double in = (speed > 0 ? low - less : high + less) / speed;
        double out = (speed > 0 ? high + less : low - less) / speed;
        double inFull = (speed > 0 ? low - full : high + full) / speed;
        enter = Math.max(enter, in);
        if (inFull > enterFull + 1e-7) {   // the first of equal ones: a side goes before a corner
            enterFull = inFull;
            entered = true;
            double back = speed > 0 ? -1 : 1;
            axis[0] = x * back;
            axis[1] = y * back;
            axis[2] = z * back;
        }
        exit = Math.min(exit, out);
        exitFull = Math.min(exitFull, (speed > 0 ? high + full : low - full) / speed);
        return enter < exit;
    }
}
