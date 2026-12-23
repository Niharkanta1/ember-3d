package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A closed way round, smooth through its {@link TrackPoint}s (F3-139). Places on it are said with a distance in metres
 * from the line along the middle, which may be below 0 or over {@link #length()}, and with a side in metres from the
 * middle, right positive. It is read once and does not change. No call but {@link #read} allocates.
 */
@PublicApi
public final class Track {

    /** Metres between two samples, about. */
    private static final float STEP = 1f;
    private static final int FINE = 24;
    /** How far from where something was it is looked for first, in samples. */
    private static final int NEAR = 25;
    /** Metres over which a bend is measured. */
    private static final int BEND = 4;
    private static final float TOO_CLOSE = 2f;

    private final float length;
    private final float step;
    private final int count;
    private final float[] x;
    private final float[] y;
    private final float[] z;
    private final float[] half;
    private final float[] bend;

    private Track(List<float[]> points) {
        int n = points.size();
        List<float[]> fine = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            float[] a = points.get((i + n - 1) % n);
            float[] b = points.get(i);
            float[] c = points.get((i + 1) % n);
            float[] d = points.get((i + 2) % n);
            for (int k = 0; k < FINE; k++) {
                float t = k / (float) FINE;
                fine.add(new float[] {curve(a[0], b[0], c[0], d[0], t), curve(a[1], b[1], c[1], d[1], t),
                        curve(a[2], b[2], c[2], d[2], t), MathUtils.lerp(b[3], c[3], t)});
            }
        }
        fine.add(fine.get(0));
        float all = 0f;
        for (int i = 1; i < fine.size(); i++) {
            all += apart(fine.get(i - 1), fine.get(i));
        }
        length = all;
        count = Math.max(8, Math.round(all / STEP));
        step = all / count;
        x = new float[count];
        y = new float[count];
        z = new float[count];
        half = new float[count];
        bend = new float[count];
        int at = 1;
        float before = 0f;
        for (int i = 0; i < count; i++) {
            float want = i * step;
            float part = apart(fine.get(at - 1), fine.get(at));
            while (before + part < want && at < fine.size() - 1) {
                before += part;
                at++;
                part = apart(fine.get(at - 1), fine.get(at));
            }
            float t = part == 0f ? 0f : MathUtils.clamp((want - before) / part, 0f, 1f);
            float[] a = fine.get(at - 1);
            float[] b = fine.get(at);
            x[i] = MathUtils.lerp(a[0], b[0], t);
            y[i] = MathUtils.lerp(a[1], b[1], t);
            z[i] = MathUtils.lerp(a[2], b[2], t);
            half[i] = MathUtils.lerp(a[3], b[3], t);
        }
        for (int i = 0; i < count; i++) {
            int a = (i + count - BEND) % count;
            int c = (i + BEND) % count;
            float ax = x[i] - x[a];
            float az = z[i] - z[a];
            float bx = x[c] - x[i];
            float bz = z[c] - z[i];
            bend[i] = (float) Math.atan2(ax * bz - az * bx, ax * bx + az * bz) / (BEND * step);
        }
    }

    /**
     * The track of a world, from its {@link TrackPoint}s.
     *
     * @throws IllegalArgumentException if it has mistakes; {@link #problem} says the same
     */
    public static Track read(World world, String name) {
        List<float[]> points = points(world, name);
        String problem = problem(world, name);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        return new Track(points);
    }

    /** What is wrong with the points of a track, or null. */
    public static String problem(World world, String name) {
        List<float[]> points = points(world, name);
        String of = "the track \"" + name + "\" ";
        if (points.size() < 4) {
            return of + "needs at least 4 points (has " + points.size() + ")";
        }
        for (int i = 0; i < points.size(); i++) {
            float[] a = points.get(i);
            float[] b = points.get((i + 1) % points.size());
            if (i + 1 < points.size() && a[4] == b[4]) {
                return of + "has two points with order " + (int) a[4];
            }
            if (apart(a, b) < TOO_CLOSE) {
                return of + "has the points " + (int) a[4] + " and " + (int) b[4] + " less than 2 m apart";
            }
            if (!(a[3] > 0f)) {
                return of + "has no width at point " + (int) a[4];
            }
        }
        return null;
    }

    /** x, y, z, half width and order of each, in order. */
    private static List<float[]> points(World world, String name) {
        List<float[]> out = new ArrayList<>();
        Vector3 at = new Vector3();
        IntArray entities = world.family(TrackPoint.class, Transform.class).entities();
        for (int i = 0; i < entities.size; i++) {
            int e = entities.get(i);
            TrackPoint p = world.get(e, TrackPoint.class);
            if (name.equals(p.track)) {
                world.transforms().getWorldPosition(e, at);
                out.add(new float[] {at.x, at.y, at.z, p.halfWidth, p.order});
            }
        }
        out.sort(Comparator.comparingDouble(p -> p[4]));
        return out;
    }

    private static float curve(float a, float b, float c, float d, float t) {
        return 0.5f * (2f * b + (c - a) * t + (2f * a - 5f * b + 4f * c - d) * t * t
                + (3f * b - a - 3f * c + d) * t * t * t);
    }

    private static float apart(float[] a, float[] b) {
        return Vector3.dst(a[0], a[1], a[2], b[0], b[1], b[2]);
    }

    /** Metres once round. */
    public float length() {
        return length;
    }

    /** The same distance, from 0 to below {@link #length()}. */
    public float wrap(float distance) {
        float d = distance % length;
        d = d < 0f ? d + length : d;
        return d >= length ? 0f : d;
    }

    /** The shorter way from one distance to another, forwards positive. */
    public float way(float from, float to) {
        float d = wrap(to - from);
        return d > length / 2f ? d - length : d;
    }

    /** The place at a distance and a side. */
    public Vector3 at(float distance, float side, Vector3 out) {
        float at = wrap(distance) / step;
        int i = Math.min(count - 1, (int) at);
        int j = (i + 1) % count;
        float t = at - i;
        float dx = x[j] - x[i];
        float dz = z[j] - z[i];
        float flat = (float) Math.sqrt(dx * dx + dz * dz);
        float px = MathUtils.lerp(x[i], x[j], t);
        float py = MathUtils.lerp(y[i], y[j], t);
        float pz = MathUtils.lerp(z[i], z[j], t);
        return flat == 0f ? out.set(px, py, pz) : out.set(px - dz / flat * side, py, pz + dx / flat * side);
    }

    /** The way it goes there, of length 1. */
    public Vector3 direction(float distance, Vector3 out) {
        int i = sample(distance);
        int a = (i + count - 1) % count;
        int b = (i + 1) % count;
        return out.set(x[b] - x[a], y[b] - y[a], z[b] - z[a]).nor();
    }

    /** Degrees around Y that look along it there; 0 is +Z. */
    public float yaw(float distance) {
        int i = sample(distance);
        int a = (i + count - 1) % count;
        int b = (i + 1) % count;
        return MathUtils.atan2(x[b] - x[a], z[b] - z[a]) * MathUtils.radiansToDegrees;
    }

    /** Metres from the middle to the edge there. */
    public float halfWidth(float distance) {
        return half[sample(distance)];
    }

    /** How much it bends there: 1 over the radius in metres, to the right positive. */
    public float bend(float distance) {
        return bend[sample(distance)];
    }

    private int sample(float distance) {
        return Math.min(count - 1, Math.round(wrap(distance) / step) % count);
    }

    /** The distance nearest to a place, looked for everywhere: for the first time. */
    public float nearest(Vector3 place) {
        return refine(best(place, 0, count), place);
    }

    /**
     * The distance nearest to a place, looked for around where it was: so a way that crosses over or passes close by is
     * not taken for this one. Everywhere, if it is far from the track there.
     */
    public float nearest(Vector3 place, float hint) {
        int from = sample(hint) - NEAR;
        int i = best(place, from, 2 * NEAR + 1);
        float far = half[i] * 3f + 10f;
        if (gap(i, place) > far * far) {
            i = best(place, 0, count);
        }
        return refine(i, place);
    }

    /** Metres from the middle, right positive. */
    public float side(Vector3 place, float distance) {
        int i = Math.min(count - 1, (int) (wrap(distance) / step));
        int j = (i + 1) % count;
        float dx = x[j] - x[i];
        float dz = z[j] - z[i];
        float flat = (float) Math.sqrt(dx * dx + dz * dz);
        return flat == 0f ? 0f : ((place.z - z[i]) * dx - (place.x - x[i]) * dz) / flat;
    }

    private int best(Vector3 place, int from, int samples) {
        int best = 0;
        float least = Float.MAX_VALUE;
        for (int k = 0; k < samples; k++) {
            int i = Math.floorMod(from + k, count);
            float gap = gap(i, place);
            if (gap < least) {
                least = gap;
                best = i;
            }
        }
        return best;
    }

    /** The square; heights count for less, so that a jump does not leave the track. */
    private float gap(int i, Vector3 place) {
        float dx = place.x - x[i];
        float dy = (place.y - y[i]) * 0.7f;
        float dz = place.z - z[i];
        return dx * dx + dy * dy + dz * dz;
    }

    private float refine(int i, Vector3 place) {
        int a = (i + count - 1) % count;
        int b = (i + 1) % count;
        float dx = x[b] - x[a];
        float dz = z[b] - z[a];
        float square = dx * dx + dz * dz;
        float t = square == 0f ? 0f : ((place.x - x[i]) * dx + (place.z - z[i]) * dz) / square * 2f;
        return wrap((i + MathUtils.clamp(t, -0.5f, 0.5f)) * step);
    }
}
