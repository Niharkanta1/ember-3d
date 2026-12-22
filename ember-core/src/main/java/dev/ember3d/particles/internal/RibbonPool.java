package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.internal.BillboardSource;
import dev.ember3d.render.internal.BoneLookup;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

/**
 * The trails, blade trails and beams of a game (F3-121), without GL: each is a strip of points, written as quads that
 * share their sides. Points come from arrays that are used again.
 */
public final class RibbonPool implements BillboardSource {

    static final int MOST_BRANCHES = 8;
    /** Most points of a trail; when its style asks for more, they are farther apart. */
    static final int POINTS = 64;
    private static final int SLOT_BITS = 12;
    private static final int MOST = 1 << SLOT_BITS;
    private static final int BEAM_POINTS = 33;
    private static final float LIFT = 0.03f;
    private static final Log LOG = Log.get("particles");

    enum Kind { TRAIL, BLADE, BEAM }

    /** One trail or beam; used again for others. */
    static final class Ribbon {
        final int slot;
        int generation = 1;
        boolean used;
        Kind kind;
        TrailData data;
        World world;
        boolean fading;             // nothing makes it longer any more
        // what it follows
        int entity;
        String bone;
        final Vector3 a = new Vector3();
        final Vector3 b = new Vector3();
        boolean boneless;           // the model has no such bone
        boolean given;              // a and b are places, not parts of an entity
        long asked;
        // a ring of points: x y z of one side (or the middle), of the other side, time, metres from the start
        final float[] points = new float[POINTS * 8];
        final double[] born = new double[POINTS];
        int first;
        int count;
        final float[] head = new float[8];
        double headBorn;
        boolean started;
        // beams
        float lasts;                // seconds; 0 until it is removed
        double until;
        long shape = Long.MIN_VALUE;
        int beamPoints;
        int branches;
        float[] offsets;            // for the beam and each branch: along, and two sideways, for each point

        Ribbon(int slot) {
            this.slot = slot;
        }

        int handle() {
            return generation << SLOT_BITS | slot;
        }

        int at(int i) {
            return (first + i) % POINTS;
        }
    }

    private final EffectLibrary library;
    private final Array<Ribbon> slots = new Array<>(true, 16);
    private final Array<Ribbon> living = new Array<>(true, 16);
    private final QuadLooks looks = new QuadLooks();
    private final RandomXS128 random = new RandomXS128();
    private final Set<String> warned = new HashSet<>();
    private EffectHost host = EffectHost.NONE;
    private BoneLookup bones;
    private double time;
    private long frame;
    private boolean simple;
    private int most = 256;
    private int written;

    private final Matrix4 matrix = new Matrix4();
    private final Vector3 v1 = new Vector3();
    private final Vector3 v2 = new Vector3();
    private final Vector3 v3 = new Vector3();
    private final float[] now = new float[8];
    // the strip that is written: its points and what is worked out for each
    private float[] strip = new float[POINTS * 7 * 8];
    private float[] ages = new float[POINTS * 7];
    private final Vector3 eye = new Vector3();
    private final Vector3 look = new Vector3();
    private boolean parallel;

    RibbonPool(EffectLibrary library) {
        this.library = library;
    }

    void host(EffectHost host) {
        this.host = host;
    }

    /** Fewer points and no smoothing, for the weakest devices. */
    void simple(boolean simple) {
        this.simple = simple;
    }

    void setSeed(long seed) {
        random.setSeed(seed ^ 0x5DEECE66DL);
    }

    // ---- starting and ending ----

    /** Starts a trail that {@link #follow} or {@link #place} moves; 0 when there is no such style or no room. */
    public int start(String style, World world) {
        TrailData data = library.trail(style);
        return data == null ? 0 : start(data, world);
    }

    int start(TrailData data, World world) {
        Ribbon r = free();
        if (r == null) {
            return 0;
        }
        r.kind = Kind.TRAIL;
        r.data = data;
        r.world = world;
        r.asked = frame;
        return r.handle();
    }

    /** Starts a beam; {@code seconds} 0 lasts while {@link #hold} is called. */
    public int beam(String style, World world, float seconds) {
        TrailData data = library.trail(style);
        Ribbon r = data == null ? null : free();
        if (r == null) {
            return 0;
        }
        r.kind = Kind.BEAM;
        r.data = data;
        r.world = world;
        r.asked = frame;
        r.lasts = seconds;
        r.until = time + seconds;
        r.shape = Long.MIN_VALUE;
        return r.handle();
    }

    int beam(String style, Vector3 from, Vector3 to, float seconds) {
        int handle = beam(style, host.world(), Math.max(0.001f, seconds));
        hold(handle, from, to);
        return handle;
    }

    private Ribbon free() {
        Ribbon out = null;
        for (int i = 0; i < slots.size && out == null; i++) {
            out = slots.get(i).used ? null : slots.get(i);
        }
        if (out == null) {
            if (slots.size >= MOST) {
                return null;
            }
            out = new Ribbon(slots.size);
            slots.add(out);
        }
        out.used = true;
        out.fading = false;
        out.given = false;
        out.boneless = false;
        out.started = false;
        out.count = 0;
        out.first = 0;
        out.entity = World.NONE;
        out.bone = null;
        living.add(out);
        return out;
    }

    private Ribbon of(int handle) {
        int slot = handle & MOST - 1;
        if (handle <= 0 || slot >= slots.size) {
            return null;
        }
        Ribbon r = slots.get(slot);
        return r.used && r.generation == handle >>> SLOT_BITS ? r : null;
    }

    /** Says in this frame what a trail follows; {@code b} is a blade's tip, or null for a trail. */
    public void follow(int handle, int entity, String bone, Vector3 a, Vector3 b) {
        Ribbon r = of(handle);
        if (r == null) {
            return;
        }
        r.entity = entity;
        r.bone = bone;
        r.a.set(a);
        r.kind = b == null ? Kind.TRAIL : Kind.BLADE;
        if (b != null) {
            r.b.set(b);
        }
        r.asked = frame;
    }

    /** Moves a trail to a place. */
    void place(int handle, float x, float y, float z) {
        Ribbon r = of(handle);
        if (r != null) {
            r.given = true;
            r.a.set(x, y, z);
        }
    }

    /** Puts a beam between two places. */
    public void hold(int handle, Vector3 from, Vector3 to) {
        Ribbon r = of(handle);
        if (r != null) {
            r.a.set(from);
            r.b.set(to);
            r.asked = frame;
        }
    }

    /** Lets a trail fade; a beam is gone. */
    public void release(int handle) {
        Ribbon r = of(handle);
        if (r != null) {
            r.fading = true;
        }
    }

    /** Takes it away at once. */
    public void remove(int handle) {
        Ribbon r = of(handle);
        if (r != null) {
            end(r);
        }
    }

    void end() {
        while (living.size > 0) {
            end(living.peek());
        }
    }

    private void end(Ribbon r) {
        r.used = false;
        r.world = null;
        r.data = null;
        r.count = 0;
        r.generation = Math.max(1, r.generation + 1 & (1 << 31 - SLOT_BITS) - 1);
        living.removeValue(r, true);
    }

    int living() {
        return living.size;
    }

    Ribbon ribbon(int handle) {
        return of(handle);
    }

    // ---- a frame ----

    @Override
    public void bones(BoneLookup bones) {
        this.bones = bones;
    }

    /** For tools (F3-122): how fast it goes. */
    float pace = 1f;
    private long updating;
    private long writing;

    /** What the last frame took. */
    long nanos() {
        return updating + writing;
    }

    @Override
    public void update(float delta) {
        if (!(delta * pace > 0f)) {
            return;
        }
        long start = System.nanoTime();
        advance(delta * pace);
        updating = System.nanoTime() - start;
    }

    private void advance(float delta) {
        World world = host.world();
        double before = time;
        time += delta;
        int quads = 0;
        for (int i = living.size - 1; i >= 0; i--) {
            Ribbon r = living.get(i);
            if (r.world != world) {
                if (!host.lives(r.world)) {
                    end(r);
                }
                continue;
            }
            if (r.kind == Kind.BEAM) {
                if (r.fading || (r.lasts > 0f ? time >= r.until : r.asked < frame - 1)) {
                    end(r);
                    continue;
                }
                shape(r);
                quads += (r.beamPoints - 1) * (1 + r.branches);
                continue;
            }
            if (!r.given && !r.fading) {
                r.fading = r.asked < frame - 1 || !world.isAlive(r.entity);
            }
            if (!r.fading) {
                extend(r, before);
            }
            while (r.count > 1 && time - r.born[r.at(1)] >= r.data.seconds) {   // the last one shortens smoothly
                r.first = r.at(1);
                r.count--;
            }
            if (r.fading && (!r.started || time - r.headBorn >= r.data.seconds)) {
                end(r);
                continue;
            }
            quads += (r.count + 1) * (r.kind == Kind.BLADE ? 6 : 1);
        }
        frame++;
        while (most < quads) {
            most *= 2;
        }
    }

    /** Where the source is now, into {@link #now}; false when it cannot be told. */
    private boolean source(Ribbon r) {
        if (r.given) {
            now[0] = r.a.x;
            now[1] = r.a.y;
            now[2] = r.a.z;
            return true;
        }
        Transform t = r.world.get(r.entity, Transform.class);
        if (t == null) {
            return false;
        }
        Matrix4 m = t.renderMatrix();
        if (r.bone != null && !r.boneless && bones != null) {
            String model = bones.model(r.entity);
            if (model != null && bones.bone(r.entity, r.bone, matrix)) {
                m = matrix;
            } else if (model != null) {
                r.boneless = true;
                if (warned.add(model + " " + r.bone)) {
                    LOG.warn("A trail of " + name(r) + " follows the bone \"" + r.bone + "\", which the model '" + model
                            + "' does not have; it follows the entity");
                }
            }
        }
        v1.set(r.a).mul(m);
        now[0] = v1.x;
        now[1] = v1.y;
        now[2] = v1.z;
        if (r.kind == Kind.BLADE) {
            v1.set(r.b).mul(m);
        }
        now[3] = v1.x;
        now[4] = v1.y;
        now[5] = v1.z;
        return true;
    }

    private static String name(Ribbon r) {
        String name = r.world.name(r.entity);
        return name == null ? "entity " + r.entity : "'" + name + "'";
    }

    /** New points on the way since the last frame, evenly by distance and time, however long the frame was. */
    private void extend(Ribbon r, double before) {
        if (!source(r)) {
            r.fading = true;
            return;
        }
        if (!r.started) {
            r.started = true;
            now[6] = 0f;
            System.arraycopy(now, 0, r.head, 0, 8);
            r.headBorn = time;
            point(r, now, time);
            return;
        }
        float[] h = r.head;
        int side = r.kind == Kind.BLADE ? 3 : 0;   // the tip moves most
        float dx = now[side] - h[side];
        float dy = now[side + 1] - h[side + 1];
        float dz = now[side + 2] - h[side + 2];
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        now[6] = h[6] + length;
        int newest = r.at(r.count - 1);
        if (length < 1e-5f && now[6] - r.points[newest * 8 + 6] < 1e-5f) {   // it stands
            r.born[newest] = time;
            r.headBorn = time;
            return;
        }
        float every = r.data.pointEvery * (simple ? 2f : 1f);
        double apart = r.data.seconds / (POINTS - 4);
        double dt = time - before;
        if (r.kind == Kind.BLADE) {   // points between frames would lie on straight lines; write() makes the curve
            double waited = time - r.born[newest];
            if (waited >= apart && (now[6] - r.points[newest * 8 + 6] >= every || waited >= r.data.seconds / 8f)) {
                point(r, now, time);
            }
            System.arraycopy(now, 0, h, 0, 8);
            r.headBorn = time;
            return;
        }
        for (int guard = 0; guard < POINTS; guard++) {
            int last = r.at(r.count - 1);
            float gone = h[6] - r.points[last * 8 + 6];
            double waited = before - r.born[last];
            float byWay = length > 1e-6f ? (every - gone) / length : Float.MAX_VALUE;
            double byTime = (apart - waited) / dt;
            double slow = length > 1e-5f ? (r.data.seconds / 8f - waited) / dt : Double.MAX_VALUE;
            double part = Math.max(Math.min(byWay, slow), byTime);
            if (part > 1.0) {
                break;
            }
            float f = (float) Math.max(0.0, part);
            for (int k = 0; k < 7; k++) {
                scratch[k] = h[k] + (now[k] - h[k]) * f;
            }
            point(r, scratch, before + dt * f);
        }
        System.arraycopy(now, 0, h, 0, 8);
        r.headBorn = time;
    }

    private final float[] scratch = new float[8];

    private static void point(Ribbon r, float[] at, double born) {
        if (r.count == POINTS) {
            r.first = r.at(1);
            r.count--;
        }
        int i = r.at(r.count++);
        System.arraycopy(at, 0, r.points, i * 8, 8);
        r.born[i] = born;
    }

    // ---- the shape of beams ----

    private void shape(Ribbon r) {
        long wanted = r.data.shapes > 0f && r.data.jagged > 0f ? (long) (time * r.data.shapes) : 0L;
        if (r.shape == wanted) {
            return;
        }
        r.shape = wanted;
        float length = r.a.dst(r.b);
        int parts = 4;   // enough for the colours along a straight one
        int limit = simple ? 8 : BEAM_POINTS - 1;
        while (r.data.jagged > 0f && parts < limit && parts * r.data.pointEvery < length) {
            parts *= 2;
        }
        r.beamPoints = parts + 1;
        r.branches = r.data.jagged > 0f ? simple ? Math.min(1, r.data.branches) : r.data.branches : 0;
        if (r.offsets == null) {
            r.offsets = new float[(1 + MOST_BRANCHES) * BEAM_POINTS * 3];
        }
        jagged(random, r.offsets, 0, parts, r.data.jagged);
        for (int b = 1; b <= r.branches; b++) {
            branch(r, b, parts);
        }
    }

    /** Offsets of a line from 0 to 1 along itself that strays less the finer it gets; both ends stay. */
    static void jagged(RandomXS128 random, float[] out, int at, int parts, float amount) {
        for (int i = 0; i <= parts; i++) {
            out[at + i * 3] = (float) i / parts;
            out[at + i * 3 + 1] = 0f;
            out[at + i * 3 + 2] = 0f;
        }
        float stray = amount;
        for (int step = parts; step > 1; step /= 2) {
            for (int i = step / 2; i < parts; i += step) {
                for (int k = 1; k < 3; k++) {
                    out[at + i * 3 + k] = (out[at + (i - step / 2) * 3 + k] + out[at + (i + step / 2) * 3 + k]) / 2f
                            + (random.nextFloat() * 2f - 1f) * stray;
                }
            }
            stray *= 0.5f;
        }
    }

    /** A smaller one that leaves the beam somewhere and ends in the air. */
    private void branch(Ribbon r, int which, int parts) {
        int at = which * BEAM_POINTS * 3;
        int from = 1 + random.nextInt(Math.max(1, parts * 3 / 4));
        float long1 = (0.15f + 0.25f * random.nextFloat()) * (1f - r.offsets[from * 3]);
        float side = (random.nextFloat() * 2f - 1f) * long1;
        float up = (random.nextFloat() * 2f - 1f) * long1;
        jagged(random, r.offsets, at, parts, r.data.jagged * long1);
        for (int i = 0; i <= parts; i++) {
            float t = (float) i / parts;
            r.offsets[at + i * 3] = r.offsets[from * 3] + long1 * t;
            r.offsets[at + i * 3 + 1] += r.offsets[from * 3 + 1] + side * t;
            r.offsets[at + i * 3 + 2] += r.offsets[from * 3 + 2] + up * t;
        }
    }

    // ---- writing ----

    @Override
    public void look(Camera camera) {
    }

    @Override
    public void clear() {   // a new world is drawn: update() ends what is not of it
    }

    @Override
    public int count() {
        return living.size;
    }

    @Override
    public int capacity() {
        return most;
    }

    @Override
    public int groups() {
        return looks.size();
    }

    @Override
    public String groupTexture(int g) {
        return looks.texture(g);
    }

    @Override
    public boolean groupAdditive(int g) {
        return looks.additive(g);
    }

    @Override
    public float groupSoft(int g) {
        return looks.soft(g);
    }

    @Override
    public boolean groupRepeats(int g) {
        return true;
    }

    @Override
    public int groupCount(int g) {
        return looks.count[g];
    }

    @Override
    public int groupStart(int g) {
        return looks.start[g];
    }

    @Override
    public int write(float[] out, Camera camera) {
        long start = System.nanoTime();
        int n = quads(out, camera);
        writing = System.nanoTime() - start;
        return n;
    }

    private int quads(float[] out, Camera camera) {
        eye.set(camera.position);
        look.set(camera.direction);
        parallel = camera.projection.val[Matrix4.M33] != 0f;
        written = 0;
        looks.reset();
        for (int i = 0; i < living.size; i++) {
            Ribbon r = living.get(i);
            if (r.world == host.world()) {
                looks.of(r.data.texture, r.data.additive, r.data.soft);
            }
        }
        for (int g = 0; g < looks.size(); g++) {   // one look after the other, for one draw call each
            looks.start[g] = written;
            for (int i = 0; i < living.size; i++) {
                Ribbon r = living.get(i);
                if (r.world == host.world() && looks.of(r.data.texture, r.data.additive, r.data.soft) == g) {
                    write(out, camera, r);
                }
            }
            looks.count[g] = written - looks.start[g];
        }
        return written;
    }

    private void write(float[] out, Camera camera, Ribbon r) {
        if (r.kind == Kind.BEAM) {
            for (int line = 0; line <= r.branches && r.beamPoints > 0; line++) {
                beam(r, line);
                quads(out, camera, r, r.beamPoints, line == 0 ? 1f : 0.5f);
            }
            return;
        }
        if (r.count == 0) {
            return;
        }
        // from the head, which is where the thing is now, to the oldest
        int n = 0;
        if (r.head[6] - r.points[r.at(r.count - 1) * 8 + 6] > 1e-4f) {
            n = put(n, r.head, 0, r.headBorn, r.data.seconds);
        }
        for (int i = r.count - 1; i >= 0; i--) {
            int k = r.at(i);
            n = put(n, r.points, k * 8, r.born[k], r.data.seconds);
        }
        if (n > 1 && ages[n - 1] > 1f) {   // cut where it is just gone
            float f = ages[n - 2] >= 1f ? 0f : (1f - ages[n - 2]) / (ages[n - 1] - ages[n - 2]);
            for (int k = 0; k < 7; k++) {
                strip[(n - 1) * 8 + k] = strip[(n - 2) * 8 + k]
                        + (strip[(n - 1) * 8 + k] - strip[(n - 2) * 8 + k]) * f;
            }
            ages[n - 1] = 1f;
        }
        if (n > 2 && r.kind == Kind.BLADE && !simple) {
            n = smooth(n);
        }
        quads(out, camera, r, n, 1f);
    }

    private int put(int n, float[] from, int at, double born, float seconds) {
        System.arraycopy(from, at, strip, n * 8, 8);
        ages[n] = (float) ((time - born) / seconds);
        return n + 1;
    }

    /** Five more points in each part, on a curve through all of them (Catmull-Rom); back to front in the same array. */
    private int smooth(int n) {
        int parts = 6;
        System.arraycopy(strip, 0, curved, 0, n * 8);
        System.arraycopy(ages, 0, curvedAges, 0, n);
        int m = 0;
        for (int i = 0; i < n - 1; i++) {
            int a = Math.max(0, i - 1) * 8;
            int b = i * 8;
            int c = (i + 1) * 8;
            int d = Math.min(n - 1, i + 2) * 8;
            for (int p = 0; p < parts; p++) {
                float t = (float) p / parts;
                for (int k = 0; k < 6; k++) {
                    float p0 = curved[a + k];
                    float p1 = curved[b + k];
                    float p2 = curved[c + k];
                    float p3 = curved[d + k];
                    if (i == 0) {
                        p0 = 3f * p1 - 3f * p2 + p3;   // goes on bending beyond the ends
                    } else if (i == n - 2) {
                        p3 = 3f * p2 - 3f * p1 + p0;
                    }
                    strip[m * 8 + k] = 0.5f * (2f * p1 + (p2 - p0) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t * t
                            + (3f * p1 - p0 - 3f * p2 + p3) * t * t * t);
                }
                strip[m * 8 + 6] = curved[b + 6] + (curved[c + 6] - curved[b + 6]) * t;
                ages[m] = curvedAges[i] + (curvedAges[i + 1] - curvedAges[i]) * t;
                m++;
            }
        }
        System.arraycopy(curved, (n - 1) * 8, strip, m * 8, 8);
        ages[m] = curvedAges[n - 1];
        return m + 1;
    }

    private final float[] curved = new float[(POINTS + 1) * 8];
    private final float[] curvedAges = new float[POINTS + 1];

    private void beam(Ribbon r, int line) {
        v1.set(r.b).sub(r.a);
        float length = v1.len();
        v2.set(Math.abs(v1.y) > 0.9f * length ? Vector3.X : Vector3.Y).crs(v1).nor().scl(length);
        v3.set(v1).crs(v2).nor().scl(length);
        int at = line * BEAM_POINTS * 3;
        for (int i = 0; i < r.beamPoints; i++) {
            float t = r.offsets[at + i * 3];
            float s = r.offsets[at + i * 3 + 1];
            float u = r.offsets[at + i * 3 + 2];
            strip[i * 8] = r.a.x + v1.x * t + v2.x * s + v3.x * u;
            strip[i * 8 + 1] = r.a.y + v1.y * t + v2.y * s + v3.y * u;
            strip[i * 8 + 2] = r.a.z + v1.z * t + v2.z * s + v3.z * u;
            strip[i * 8 + 6] = length * t;
            ages[i] = Math.min(1f, line == 0 ? t : (float) i / (r.beamPoints - 1));
        }
    }

    /** Writes the strip: each part is a quad whose ends are the sides of the points, which its neighbours share. */
    private void quads(float[] out, Camera camera, Ribbon r, int n, float scale) {
        if (n < 2 || !seen(camera, r, n)) {
            return;
        }
        TrailData d = r.data;
        float alpha = r.kind == Kind.BEAM && r.lasts > 0f ? (float) Math.max(0.0, (r.until - time) / r.lasts) : 1f;
        float slide = (float) (time * d.flow % Math.max(1e-3f, d.repeat > 0f ? d.repeat : 1f));
        for (int i = 0; i < n; i++) {
            if (r.kind != Kind.BLADE) {
                sides(r, i, n, 0.5f * scale * d.width.at(Math.min(1f, ages[i])));
            }
        }
        for (int i = 0; i < n - 1; i++) {
            int o = written * 4 * VERTEX_FLOATS;
            if (o + 4 * VERTEX_FLOATS > out.length) {
                return;
            }
            o = vertex(out, o, i, 0, d, alpha, slide);
            o = vertex(out, o, i + 1, 0, d, alpha, slide);
            o = vertex(out, o, i + 1, 3, d, alpha, slide);
            vertex(out, o, i, 3, d, alpha, slide);
            written++;
        }
    }

    private int vertex(float[] out, int o, int i, int side, TrailData d, float alpha, float slide) {
        int s = i * 8;
        float t = Math.min(1f, Math.max(0f, ages[i]));
        out[o] = strip[s + side];
        out[o + 1] = strip[s + side + 1];
        out[o + 2] = strip[s + side + 2];
        out[o + 3] = d.texture == null ? 0.5f : d.repeat > 0f ? (strip[s + 6] - slide) / d.repeat : t - slide;
        out[o + 4] = side == 0 ? 1f : 0f;
        out[o + 5] = d.color.at(t, 0);
        out[o + 6] = d.color.at(t, 1);
        out[o + 7] = d.color.at(t, 2);
        out[o + 8] = d.color.at(t, 3) * alpha;
        return o + VERTEX_FLOATS;
    }

    /** Puts the two sides of a point into the strip: across its direction and the view, or across it on the ground. */
    private void sides(Ribbon r, int i, int n, float half) {
        // the points before it are moved to their sides already; those after it are not
        float x = strip[i * 8];
        float y = strip[i * 8 + 1];
        float z = strip[i * 8 + 2];
        float nx = i < n - 1 ? strip[(i + 1) * 8] - x : 0f;
        float ny = i < n - 1 ? strip[(i + 1) * 8 + 1] - y : 0f;
        float nz = i < n - 1 ? strip[(i + 1) * 8 + 2] - z : 0f;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l > 1e-6f) {
            nx /= l;
            ny /= l;
            nz /= l;
        } else if (i > 0) {
            nx = wayX;
            ny = wayY;
            nz = wayZ;
        }
        float px = i == 0 ? nx : wayX;
        float py = i == 0 ? ny : wayY;
        float pz = i == 0 ? nz : wayZ;
        wayX = nx;
        wayY = ny;
        wayZ = nz;
        v1.set(px + nx, py + ny, pz + nz);
        float joined = v1.len() / 2f;    // the cosine of half the corner
        if (joined < 1e-3f) {
            v1.set(nx, ny, nz);
            joined = 1f;
        }
        if (r.data.flat) {
            v2.set(0f, 1f, 0f);
        } else if (parallel) {
            v2.set(look);
        } else {
            v2.set(x - eye.x, y - eye.y, z - eye.z);
        }
        v1.crs(v2);
        float across = v1.len();
        if (across < 1e-6f) {
            v1.set(lastSide);
            across = Math.max(1e-6f, v1.len());
        }
        v1.scl(half / (across * Math.max(0.5f, joined)));   // a sharp corner is not drawn out
        lastSide.set(v1);
        if (r.data.flat) {
            y += LIFT;
        }
        strip[i * 8] = x - v1.x;
        strip[i * 8 + 1] = y - v1.y;
        strip[i * 8 + 2] = z - v1.z;
        strip[i * 8 + 3] = x + v1.x;
        strip[i * 8 + 4] = y + v1.y;
        strip[i * 8 + 5] = z + v1.z;
    }

    private float wayX;
    private float wayY;
    private float wayZ;
    private final Vector3 lastSide = new Vector3(1f, 0f, 0f);

    private boolean seen(Camera camera, Ribbon r, int n) {
        float minX = Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (int side = 0; side <= (r.kind == Kind.BLADE ? 3 : 0); side += 3) {
            for (int i = 0; i < n; i++) {
                float x = strip[i * 8 + side];
                float y = strip[i * 8 + side + 1];
                float z = strip[i * 8 + side + 2];
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
                maxZ = Math.max(maxZ, z);
            }
        }
        float dx = maxX - minX;
        float dy = maxY - minY;
        float dz = maxZ - minZ;
        return camera.frustum.sphereInFrustum((minX + maxX) / 2f, (minY + maxY) / 2f, (minZ + maxZ) / 2f,
                0.5f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 0.5f);
    }
}
