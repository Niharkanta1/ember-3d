package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntMap;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.World;
import dev.ember3d.particles.ParticleCollider;
import dev.ember3d.particles.internal.EmitterData.Draw;
import dev.ember3d.particles.internal.EmitterData.Event;
import dev.ember3d.particles.internal.EmitterData.Hit;
import dev.ember3d.render.internal.BillboardSource;
import dev.ember3d.render.internal.EffectSink;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The effects that play (F3-120), without GL: their emitters make particles, which are moved in one pass an emitter,
 * hit things, start other emitters, and are written as quads, lights and copies of models. Nothing is allocated once
 * the arrays of an effect's size were used before.
 */
public final class EffectPool implements BillboardSource, EffectSink {

    static final int SLOT_BITS = 12;
    private static final int MOST_EFFECTS = 1 << SLOT_BITS;
    private static final int SMALLEST = 5;
    private static final float LEAST_HIT = 0.4f;    // metres a second: slower ones rest
    private static final Log LOG = Log.get("particles");

    private final EffectLibrary effects;
    private final Wind wind;
    private final QuadWriter quads = new QuadWriter();
    private final RandomXS128 random = new RandomXS128();
    private EffectHost host = EffectHost.NONE;
    private Assets assets;

    private final Array<PlayedEffect> slots = new Array<>(true, 16);
    private final Array<PlayedEffect> playing = new Array<>(true, 16);
    private final IntMap<Array<Cloud>> spare = new IntMap<>();
    private int alive;
    private int limit = 20_000;
    private float share = 1f;
    private int rays = 256;
    private int raysLeft;
    private int rayTurn;
    private long dropped;
    private long frame;
    private double time;
    private int most = 1024;                        // quads that the renderer keeps room for

    private final QuadLooks looks = new QuadLooks();
    private int[] cursor = new int[8];
    private final RibbonPool ribbons;

    private final Map<String, ParticleCollider> colliders = new HashMap<>();
    private final Map<String, World> colliderWorlds = new HashMap<>();
    private final Map<String, Surface> surfaces = new HashMap<>();
    private final Set<String> warned = new HashSet<>();

    private final Vector3 eye = new Vector3();
    private final Vector3 v1 = new Vector3();
    private final Vector3 v2 = new Vector3();
    private final Vector3 v3 = new Vector3();
    private final Vector3 v4 = new Vector3();
    private final float[] at = new float[3];
    private final float[] way = new float[3];
    private float lightR = 1f;
    private float lightG = 1f;
    private float lightB = 1f;

    private final FloatArray lights = new FloatArray(32);       // xyz, rgb, strength, range
    private final FloatArray copies = new FloatArray(256);      // xyz, size, turn, random
    private final Array<EmitterData> copyOf = new Array<>(true, 32);

    EffectPool(EffectLibrary effects, Wind wind, RibbonPool ribbons) {
        this.ribbons = ribbons;
        this.effects = effects;
        this.wind = wind;
    }

    void bind(Assets assets) {
        this.assets = assets;
        surfaces.clear();
    }

    /** Connects it with the game around it. */
    public void host(EffectHost host) {
        this.host = Objects.requireNonNull(host, "host");
        ribbons.host(host);
    }

    /**
     * {@inheritDoc}
     *
     * @param limit particles of all effects together
     * @param share of each emitter's particles that are made
     * @param rays ways asked of colliders in a frame
     */
    @Override
    public void limits(int limit, float share, int rays) {
        this.limit = limit;
        this.share = share;
        this.rays = rays;
        ribbons.simple(share < 0.5f);
    }

    void collideWith(String name, ParticleCollider collider) {
        if (collider == null) {
            colliders.remove(name);
            colliderWorlds.remove(name);
        } else {
            colliders.put(name, collider);
            colliderWorlds.put(name, host.world());
        }
    }

    void setSeed(long seed) {
        random.setSeed(seed);
    }

    // ---- playing ----

    int play(String name, float x, float y, float z, Vector3 direction, boolean once) {
        EffectData data = effects.data(name);
        if (data == null) {
            return 0;
        }
        float dx = x - eye.x;
        float dy = y - eye.y;
        float dz = z - eye.z;
        if (looked && (once || !data.loops()) && dx * dx + dy * dy + dz * dz > data.maxDistance * data.maxDistance) {
            return 0;   // over before anyone comes near
        }
        PlayedEffect p = free();
        if (p == null) {
            return 0;
        }
        begin(p, data);
        p.used = true;
        p.id = name;
        p.world = host.world();
        p.speed = 1f;
        p.scale = 1f;
        p.once = once;
        p.stopped = false;
        p.asleep = false;
        p.followed = false;
        p.x = p.wasX = x;
        p.y = p.wasY = y;
        p.z = p.wasZ = z;
        if (direction == null || direction.isZero()) {
            Arrays.fill(p.turn, 0f);
            p.turn[0] = p.turn[4] = p.turn[8] = 1f;
        } else {
            turn(p, new4().setFromCross(Vector3.Y, v1.set(direction).nor()));
        }
        playing.add(p);
        return p.handle();
    }

    /** From its start, without any particles. */
    private static void begin(PlayedEffect p, EffectData data) {
        int n = data.emitters.length;
        if (p.clouds.length < n) {
            p.clouds = new Cloud[n];
            p.carry = new float[n];
            p.walked = new float[n];
            p.shownLight = new float[n];
        }
        Arrays.fill(p.carry, 0f);
        Arrays.fill(p.walked, 0f);
        Arrays.fill(p.shownLight, 0f);
        p.data = data;
        p.time = 0;
    }

    private final Quaternion quaternion = new Quaternion();

    private Quaternion new4() {
        return quaternion.idt();
    }

    private static void turn(PlayedEffect p, Quaternion q) {
        float x = q.x;
        float y = q.y;
        float z = q.z;
        float w = q.w;
        p.turn[0] = 1f - 2f * (y * y + z * z);
        p.turn[1] = 2f * (x * y - z * w);
        p.turn[2] = 2f * (x * z + y * w);
        p.turn[3] = 2f * (x * y + z * w);
        p.turn[4] = 1f - 2f * (x * x + z * z);
        p.turn[5] = 2f * (y * z - x * w);
        p.turn[6] = 2f * (x * z - y * w);
        p.turn[7] = 2f * (y * z + x * w);
        p.turn[8] = 1f - 2f * (x * x + y * y);
    }

    private PlayedEffect free() {
        for (int i = 0; i < slots.size; i++) {
            if (!slots.get(i).used) {
                return slots.get(i);
            }
        }
        if (slots.size >= MOST_EFFECTS) {
            if (warned.add("slots")) {
                LOG.warn(MOST_EFFECTS + " effects play at once; no more are started. Does something start one each "
                        + "frame that loops?");
            }
            return null;
        }
        PlayedEffect out = new PlayedEffect(slots.size);
        slots.add(out);
        return out;
    }

    private PlayedEffect of(int handle) {
        int slot = handle & MOST_EFFECTS - 1;
        if (handle <= 0 || slot >= slots.size) {
            return null;
        }
        PlayedEffect p = slots.get(slot);
        return p.used && p.generation == handle >>> SLOT_BITS ? p : null;
    }

    void move(int handle, float x, float y, float z) {
        PlayedEffect p = of(handle);
        if (p != null) {
            p.x = x;
            p.y = y;
            p.z = z;
        }
    }

    void follow(int handle, Vector3 position, Quaternion q, float speed, float scale) {
        PlayedEffect p = of(handle);
        if (p == null) {
            return;
        }
        if (!p.followed) {   // not from where it was before it had a source
            p.wasX = position.x;
            p.wasY = position.y;
            p.wasZ = position.z;
        }
        p.followed = true;
        p.asked = frame;
        p.speed = Math.max(0f, speed);
        p.scale = Math.max(0f, scale);
        move(handle, position.x, position.y, position.z);
        turn(p, q);
    }

    void stop(int handle) {
        PlayedEffect p = of(handle);
        if (p != null) {
            p.stopped = true;
        }
    }

    void remove(int handle) {
        PlayedEffect p = of(handle);
        if (p != null) {
            end(p);
        }
    }

    boolean isPlaying(int handle) {
        return of(handle) != null;
    }

    int effectCount() {
        return playing.size;
    }

    long dropped() {
        return dropped;
    }

    void end() {
        while (playing.size > 0) {
            end(playing.peek());
        }
    }

    private void end(PlayedEffect p) {
        clear(p);
        p.used = false;
        p.data = null;
        p.world = null;
        p.generation = p.generation + 1 & (1 << 31 - SLOT_BITS) - 1;
        p.generation = Math.max(1, p.generation);
        playing.removeValue(p, true);
    }

    private void clear(PlayedEffect p) {
        for (int i = 0; i < p.data.emitters.length; i++) {
            Cloud c = p.clouds[i];
            if (c != null) {
                alive -= c.count;
                for (int k = 0; k < c.count; k++) {
                    ribbons.release(c.trail[k]);
                }
                c.count = 0;
                spare(c.size).add(c);
                p.clouds[i] = null;
            }
        }
    }

    private Array<Cloud> spare(int size) {
        Array<Cloud> its = spare.get(size);
        if (its == null) {
            its = new Array<>(false, 8);
            spare.put(size, its);
        }
        return its;
    }

    private Cloud cloud(PlayedEffect p, int emitter) {
        Cloud c = p.clouds[emitter];
        if (c == null) {
            int bits = Math.max(SMALLEST, 32 - Integer.numberOfLeadingZeros(p.data.emitters[emitter].max - 1));
            Array<Cloud> its = spare(1 << bits);
            c = its.size > 0 ? its.pop() : new Cloud(1 << bits);
            p.clouds[emitter] = c;
        } else if (c.size < p.data.emitters[emitter].max) {   // its file asks for more since it began
            p.clouds[emitter] = null;
            Cloud larger = cloud(p, emitter);
            larger.take(c);
            c.count = 0;
            spare(c.size).add(c);
            return larger;
        }
        return c;
    }

    // ---- a frame ----

    private boolean looked;

    @Override
    public void look(Camera camera) {
        eye.set(camera.position);
        looked = true;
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
        time += delta;
        raysLeft = rays;
        rayTurn++;
        for (int i = playing.size - 1; i >= 0; i--) {
            PlayedEffect p = i < playing.size ? playing.get(i) : null;   // one may have ended another
            if (p == null || p.stepped == frame) {
                continue;
            }
            p.stepped = frame;
            p.away = p.world != world;
            if (p.away) {
                if (!host.lives(p.world)) {
                    end(p);
                }
                continue;
            }
            EffectData now = effects.data(p.id);
            if (now == null) {
                end(p);
                continue;
            }
            if (now != p.data && now.emitters.length != p.data.emitters.length) {
                clear(p);
                begin(p, now);   // its file has other emitters now: from the start
            }
            p.data = now;
            if (p.followed && p.asked < frame - 1) {
                p.stopped = true;   // its entity is gone
            }
            step(p, delta * p.speed);
        }
        frame++;
        gather();
        while (most < alive) {
            most *= 2;
        }
    }

    private void step(PlayedEffect p, float dt) {
        float ex = p.x - eye.x;
        float ey = p.y - eye.y;
        float ez = p.z - eye.z;
        p.distance = (float) Math.sqrt(ex * ex + ey * ey + ez * ez);
        p.asleep = looked && p.distance > p.data.maxDistance;
        double from = p.time;
        p.time += dt;
        boolean over = true;
        EmitterData[] all = p.data.emitters;
        for (int i = 0; i < all.length; i++) {
            EmitterData e = all[i];
            Cloud c = p.clouds[i];
            if (c != null) {
                if (e.withSource && c.count > 0) {
                    carryAlong(c, p.x - p.wasX, p.y - p.wasY, p.z - p.wasZ);
                }
                move(p, i, e, c, dt);
                if (!p.used) {
                    return;   // it was the least important, and its own event needed room
                }
            }
            if (!e.onlyByEvent && !p.stopped) {
                boolean loops = e.loop && !p.once;
                double end = e.delay + e.length;
                over &= !loops && p.time >= end;
                if (!p.asleep && (loops || from <= end)) {
                    make(p, i, e, (float) (from - e.delay), (float) (p.time - e.delay), loops);
                }
            }
            over &= p.clouds[i] == null || p.clouds[i].count == 0;
        }
        p.wasX = p.x;
        p.wasY = p.y;
        p.wasZ = p.z;
        if (over) {
            end(p);
        }
    }

    private static void carryAlong(Cloud c, float x, float y, float z) {
        for (int i = 0; i < c.count; i++) {
            c.position[i * 3] += x;
            c.position[i * 3 + 1] += y;
            c.position[i * 3 + 2] += z;
            c.checked[i * 3] += x;
            c.checked[i * 3 + 1] += y;
            c.checked[i * 3 + 2] += z;
        }
    }

    // ---- making particles ----

    /** What the emitter makes between two of its times. */
    private void make(PlayedEffect p, int number, EmitterData e, float from, float to, boolean loops) {
        if (to < 0f || to <= from) {
            return;
        }
        float dt = to - from;
        float begin = Math.max(0f, from);
        float end = loops ? to : Math.min(to, e.length);
        if (e.bursts.length > 0) {
            int first = loops ? (int) Math.floor(begin / e.length) : 0;
            int last = loops ? (int) Math.floor(to / e.length) : 0;
            for (int cycle = Math.max(first, last - 8); cycle <= last; cycle++) {
                for (int b = 0; b < e.bursts.length; b += 3) {
                    float when = e.bursts[b] + cycle * (loops ? e.length : 0f);
                    if (when >= from && when < to && (when >= 0f)) {
                        int n = Math.round(between(e.bursts[b + 1], e.bursts[b + 2]));
                        many(p, number, e, n > 0 ? Math.max(1, Math.round(n * share)) : 0, when, when, from, dt);
                    }
                }
            }
        }
        if (e.rate > 0f && end > begin) {
            float over = e.rateOver == null ? 1f : e.rateOver.at(loops ? begin / e.length % 1f : begin / e.length);
            p.carry[number] += e.rate * over * share * (end - begin);
            int n = (int) p.carry[number];
            p.carry[number] -= n;
            many(p, number, e, n, begin, end, from, dt);
        }
        if (e.perMetre > 0f && end > begin) {
            float x = p.x - p.wasX;
            float y = p.y - p.wasY;
            float z = p.z - p.wasZ;
            p.walked[number] += (float) Math.sqrt(x * x + y * y + z * z) * e.perMetre * share;
            int n = (int) p.walked[number];
            p.walked[number] -= n;
            many(p, number, e, n, begin, end, from, dt);
        }
    }

    /** So many, spread over a part of the frame and over the source's way in it. */
    private void many(PlayedEffect p, int number, EmitterData e, int n, float begin, float end, float from, float dt) {
        n = Math.min(n, e.max);
        for (int k = 0; k < n; k++) {
            float when = end > begin ? begin + (end - begin) * (k + random.nextFloat()) / n : begin;
            float part = Math.max(0f, Math.min(1f, (when - from) / dt));
            float x = e.withSource ? p.x : p.wasX + (p.x - p.wasX) * part;
            float y = e.withSource ? p.y : p.wasY + (p.y - p.wasY) * part;
            float z = e.withSource ? p.z : p.wasZ + (p.z - p.wasZ) * part;
            float vx = e.inherit > 0f ? (p.x - p.wasX) / dt * e.inherit : 0f;
            float vy = e.inherit > 0f ? (p.y - p.wasY) / dt * e.inherit : 0f;
            float vz = e.inherit > 0f ? (p.z - p.wasZ) / dt * e.inherit : 0f;
            if (!one(p, number, e, x, y, z, null, vx, vy, vz, (1f - part) * dt)) {
                return;
            }
        }
    }

    /**
     * One particle. @param normal instead of the effect's own direction, for an event
     *
     * @return false when there is no room
     */
    private boolean one(PlayedEffect p, int number, EmitterData e, float x, float y, float z, Vector3 normal,
            float withX, float withY, float withZ, float old) {
        Cloud c = cloud(p, number);
        if (c.count >= e.max) {
            return false;
        }
        if (alive >= limit && !room(p)) {
            dropped++;
            return false;
        }
        born(e);
        float s = p.scale;
        turned(e.turned, at);
        turned(e.turned, way);
        at[0] += e.offset[0];
        at[1] += e.offset[1];
        at[2] += e.offset[2];
        if (normal == null) {
            turned(p.turn, at);
            turned(p.turn, way);
        } else {
            along(normal, at);
            along(normal, way);
        }
        int i = c.count++;
        alive++;
        int o = i * 3;
        float speed = between(e.minSpeed, e.maxSpeed) * s;
        c.velocity[o] = way[0] * speed + withX;
        c.velocity[o + 1] = way[1] * speed + withY;
        c.velocity[o + 2] = way[2] * speed + withZ;
        c.position[o] = c.checked[o] = x + at[0] * s;
        c.position[o + 1] = c.checked[o + 1] = y + at[1] * s;
        c.position[o + 2] = c.checked[o + 2] = z + at[2] * s;
        c.position[o] += c.velocity[o] * old;
        c.position[o + 1] += c.velocity[o + 1] * old;
        c.position[o + 2] += c.velocity[o + 2] * old;
        c.age[i] = old;
        c.life[i] = between(e.minLife, e.maxLife);
        c.large[i] = between(e.minSize, e.maxSize) * s;
        c.turn[i] = between(e.minTurn, e.maxTurn);
        c.spin[i] = between(e.minSpin, e.maxSpin);
        c.mix[i] = random.nextFloat();
        c.hits[i] = 0;
        c.trail[i] = 0;
        if (e.trail != null || e.trailName != null) {
            c.trail[i] = e.trail != null ? ribbons.start(e.trail, p.world) : ribbons.start(e.trailName, p.world);
            ribbons.place(c.trail[i], c.position[o], c.position[o + 1], c.position[o + 2]);
        }
        if (e.birth != null) {
            happens(p, e.birth, c.position[o], c.position[o + 1], c.position[o + 2], v4.set(way));
        }
        return true;
    }

    /** Ends the least important effect when it is less important than this one. */
    private boolean room(PlayedEffect p) {
        PlayedEffect least = null;
        for (int i = 0; i < playing.size; i++) {
            PlayedEffect other = playing.get(i);
            if (other.data.priority < p.data.priority && other.alive() > 0 && (least == null
                    || other.data.priority < least.data.priority || other.data.priority == least.data.priority
                    && other.distance > least.distance)) {
                least = other;
            }
        }
        if (least == null) {
            return false;
        }
        end(least);
        return alive < limit;
    }

    private float between(float a, float b) {
        return a == b ? a : a + random.nextFloat() * (b - a);
    }

    private static void turned(float[] m, float[] v) {
        if (m == null) {
            return;
        }
        float x = v[0];
        float y = v[1];
        float z = v[2];
        v[0] = m[0] * x + m[1] * y + m[2] * z;
        v[1] = m[3] * x + m[4] * y + m[5] * z;
        v[2] = m[6] * x + m[7] * y + m[8] * z;
    }

    /** Turns a vector so that up becomes {@code n}. */
    private static void along(Vector3 n, float[] v) {
        float x = v[0];
        float y = v[1];
        float z = v[2];
        // two directions across n
        float ax = Math.abs(n.y) < 0.99f ? n.z : 0f;
        float ay = Math.abs(n.y) < 0.99f ? 0f : -n.z;
        float az = Math.abs(n.y) < 0.99f ? -n.x : n.y;
        float l = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= l;
        ay /= l;
        az /= l;
        float bx = n.y * az - n.z * ay;
        float by = n.z * ax - n.x * az;
        float bz = n.x * ay - n.y * ax;
        v[0] = ax * x + n.x * y + bx * z;
        v[1] = ay * x + n.y * y + by * z;
        v[2] = az * x + n.z * y + bz * z;
    }

    /** Where in the shape one begins ({@link #at}) and which way it flies ({@link #way}), up being y. */
    private void born(EmitterData e) {
        at[0] = at[1] = at[2] = 0f;
        way[0] = way[2] = 0f;
        way[1] = 1f;
        switch (e.shape) {
            case POINT -> { }
            case BALL, HALF_BALL -> {
                float y = e.shape == EmitterData.Shape.BALL ? random.nextFloat() * 2f - 1f : random.nextFloat();
                float r = (float) Math.sqrt(1f - y * y);
                float a = random.nextFloat() * MathUtils.PI2;
                way[0] = MathUtils.cos(a) * r;
                way[1] = y;
                way[2] = MathUtils.sin(a) * r;
                float far = e.radius * (e.edge ? 1f : (float) Math.cbrt(random.nextFloat()));
                at[0] = way[0] * far;
                at[1] = way[1] * far;
                at[2] = way[2] * far;
            }
            case CONE -> {
                float a = random.nextFloat() * MathUtils.PI2;
                float part = e.edge ? 1f : (float) Math.sqrt(random.nextFloat());
                float lean = e.angle * part;
                float out = MathUtils.sinDeg(lean);
                at[0] = MathUtils.cos(a) * part * e.radius;
                at[2] = MathUtils.sin(a) * part * e.radius;
                way[0] = MathUtils.cos(a) * out;
                way[1] = MathUtils.cosDeg(lean);
                way[2] = MathUtils.sin(a) * out;
            }
            case BOX -> {
                at[0] = (random.nextFloat() - 0.5f) * e.sizeX;
                at[1] = (random.nextFloat() - 0.5f) * e.sizeY;
                at[2] = (random.nextFloat() - 0.5f) * e.sizeZ;
                if (e.edge) {
                    int side = random.nextInt(3);
                    float half = (side == 0 ? e.sizeX : side == 1 ? e.sizeY : e.sizeZ) / 2f;
                    at[side] = random.nextBoolean() ? half : -half;
                }
            }
            case RING -> {
                float a = random.nextFloat() * MathUtils.PI2;
                float r = e.radius + (random.nextFloat() - 0.5f) * e.wide;
                way[0] = MathUtils.cos(a);
                way[1] = 0f;
                way[2] = MathUtils.sin(a);
                at[0] = way[0] * r;
                at[2] = way[2] * r;
            }
            case LINE -> at[0] = (random.nextFloat() - 0.5f) * e.long1;
            case MODEL -> {
                Surface its = surface(e.shapeModel);
                if (its != null) {
                    its.pick(random, at, way);
                }
            }
        }
        if (e.spread > 0f) {
            float cos = 1f - random.nextFloat() * (1f - (e.spread >= 180f ? -1f : MathUtils.cosDeg(e.spread)));
            float sin = (float) Math.sqrt(Math.max(0f, 1f - cos * cos));
            float a = random.nextFloat() * MathUtils.PI2;
            v3.set(way[0], way[1], way[2]);
            way[0] = MathUtils.cos(a) * sin;
            way[1] = cos;
            way[2] = MathUtils.sin(a) * sin;
            along(v3, way);
        }
    }

    /** The triangles of a model, to start from. */
    private static final class Surface {
        final float[] v;
        final int[] indices;
        final float[] upTo;       // area of this triangle and all before it

        Surface(ModelGeometry g) {
            v = g.vertices;
            indices = g.indices;
            upTo = new float[indices.length / 3];
            float sum = 0f;
            for (int i = 0; i < upTo.length; i++) {
                int a = indices[i * 3] * 3;
                int b = indices[i * 3 + 1] * 3;
                int c = indices[i * 3 + 2] * 3;
                sum += new Vector3(v[b] - v[a], v[b + 1] - v[a + 1], v[b + 2] - v[a + 2])
                        .crs(v[c] - v[a], v[c + 1] - v[a + 1], v[c + 2] - v[a + 2]).len();
                upTo[i] = sum;
            }
        }

        void pick(RandomXS128 random, float[] at, float[] way) {
            if (upTo.length == 0) {
                return;
            }
            int i = Arrays.binarySearch(upTo, random.nextFloat() * upTo[upTo.length - 1]);
            i = Math.min(upTo.length - 1, i < 0 ? -i - 1 : i);
            int a = indices[i * 3] * 3;
            int b = indices[i * 3 + 1] * 3;
            int c = indices[i * 3 + 2] * 3;
            float s = random.nextFloat();
            float t = random.nextFloat();
            if (s + t > 1f) {
                s = 1f - s;
                t = 1f - t;
            }
            float ux = v[b] - v[a];
            float uy = v[b + 1] - v[a + 1];
            float uz = v[b + 2] - v[a + 2];
            float wx = v[c] - v[a];
            float wy = v[c + 1] - v[a + 1];
            float wz = v[c + 2] - v[a + 2];
            at[0] = v[a] + ux * s + wx * t;
            at[1] = v[a + 1] + uy * s + wy * t;
            at[2] = v[a + 2] + uz * s + wz * t;
            float nx = uy * wz - uz * wy;
            float ny = uz * wx - ux * wz;
            float nz = ux * wy - uy * wx;
            float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            if (l > 1e-12f) {
                way[0] = nx / l;
                way[1] = ny / l;
                way[2] = nz / l;
            }
        }
    }

    private Surface surface(String model) {
        Surface out = surfaces.get(model);
        if (out == null && !surfaces.containsKey(model) && assets != null) {
            try {
                out = new Surface(ModelGeometry.read(assets, model));
            } catch (IllegalArgumentException e) {
                LOG.warn("An effect starts from the surface of '" + model + "': " + e.getMessage());
            }
            surfaces.put(model, out);
        }
        return out;
    }

    // ---- moving them ----

    private void move(PlayedEffect p, int number, EmitterData e, Cloud c, float dt) {
        float keep = e.drag > 0f ? Math.max(0f, 1f - e.drag * dt) : 1f;
        float windX = wind.now.x * e.wind * dt;
        float windY = wind.now.y * e.wind * dt;
        float windZ = wind.now.z * e.wind * dt;
        float cos = e.swirl == 0f ? 1f : MathUtils.cosDeg(e.swirl * dt);
        float sin = e.swirl == 0f ? 0f : (float) Math.sin(Math.toRadians(e.swirl * dt));
        float cx = p.x + e.offset[0];
        float cy = p.y + e.offset[1];
        float cz = p.z + e.offset[2];
        float tx = p.x + e.pullTo[0] * p.scale;
        float ty = p.y + e.pullTo[1] * p.scale;
        float tz = p.z + e.pullTo[2] * p.scale;
        float wave = (float) (time * e.turbulenceSpeed % 6283.1853);
        float gustiness = e.turbulence * p.scale * dt;
        float dense = 1f / e.turbulenceScale;
        boolean hits = e.collide != null;
        ParticleCollider walls = hits ? walls(e.collide) : null;
        c.noBounds();
        int i = 0;
        while (i < c.count) {
            float age = c.age[i] += dt;
            int o = i * 3;
            float[] pos = c.position;
            float[] vel = c.velocity;
            if (age >= c.life[i]) {
                if (e.death != null) {
                    v4.set(vel[o], vel[o + 1], vel[o + 2]);
                    happens(p, e.death, pos[o], pos[o + 1], pos[o + 2], v4.isZero(1e-6f) ? v4.set(Vector3.Y)
                            : v4.nor());
                    if (!p.used) {
                        return;
                    }
                }
                ribbons.release(c.trail[i]);
                c.end(i);
                alive--;
                continue;
            }
            float t = age / c.life[i];
            c.turn[i] += c.spin[i] * (e.spin == null ? 1f : e.spin.at(t)) * dt;
            if (c.hits[i] == Cloud.STUCK) {
                c.bound(pos[o], pos[o + 1], pos[o + 2]);
                i++;
                continue;
            }
            vel[o + 1] -= e.gravity * dt;
            if (e.pull != 0f) {
                float x = tx - pos[o];
                float y = ty - pos[o + 1];
                float z = tz - pos[o + 2];
                float l = (float) Math.sqrt(x * x + y * y + z * z);
                if (l < e.pullEnd * p.scale) {
                    c.age[i] = c.life[i];   // gone in the next step
                }
                float a = l < 1e-4f ? 0f : e.pull * p.scale * dt / l;
                vel[o] += x * a;
                vel[o + 1] += y * a;
                vel[o + 2] += z * a;
            }
            if (keep < 1f) {
                vel[o] *= keep;
                vel[o + 1] *= keep;
                vel[o + 2] *= keep;
            }
            if (sin != 0f) {
                float x = pos[o] - cx;
                float y = pos[o + 1] - cy;
                float z = pos[o + 2] - cz;
                around(e, x, y, z, cos, sin);
                pos[o] = cx + at[0];
                pos[o + 1] = cy + at[1];
                pos[o + 2] = cz + at[2];
                around(e, vel[o], vel[o + 1], vel[o + 2], cos, sin);
                vel[o] = at[0];
                vel[o + 1] = at[1];
                vel[o + 2] = at[2];
            }
            float step = e.speed == null ? dt : dt * e.speed.at(t);
            pos[o] += vel[o] * step + windX;
            pos[o + 1] += vel[o + 1] * step + windY;
            pos[o + 2] += vel[o + 2] * step + windZ;
            if (gustiness > 0f) {   // a flow that neither gathers nor thins them out
                float x = pos[o] * dense;
                float y = pos[o + 1] * dense;
                float z = pos[o + 2] * dense;
                pos[o] += (MathUtils.sin(z + wave) + MathUtils.cos(y * 1.3f - wave)) * gustiness;
                pos[o + 1] += (MathUtils.sin(x + wave * 0.8f) + MathUtils.cos(z * 1.3f + wave)) * gustiness;
                pos[o + 2] += (MathUtils.sin(y - wave * 0.9f) + MathUtils.cos(x * 1.3f + wave)) * gustiness;
            }
            if (e.wander > 0f) {
                ParticlePool.wander(pos, o, e.wander * dt, time, c.mix[i] * 100f);
            }
            if (pos[o + 1] < e.floor) {
                c.age[i] = c.life[i];
            }
            if (hits) {
                boolean met = walls == null ? ground(p, e, c, i) : (i + rayTurn) % checks(c) == 0
                        && raysLeft-- > 0 && wall(walls, e, c, i);
                if (met && !hit(p, e, c, i)) {
                    if (!p.used) {
                        return;
                    }
                    ribbons.release(c.trail[i]);
                    c.end(i);
                    alive--;
                    continue;
                }
                if (!p.used) {
                    return;
                }
            }
            c.bound(pos[o], pos[o + 1], pos[o + 2]);
            if (c.trail[i] != 0) {
                ribbons.place(c.trail[i], pos[o], pos[o + 1], pos[o + 2]);
            }
            i++;
        }
    }

    /** Turns a vector round the emitter's axis into {@link #at}. */
    private void around(EmitterData e, float x, float y, float z, float cos, float sin) {
        float d = (x * e.swirlX + y * e.swirlY + z * e.swirlZ) * (1f - cos);
        at[0] = x * cos + (e.swirlY * z - e.swirlZ * y) * sin + e.swirlX * d;
        at[1] = y * cos + (e.swirlZ * x - e.swirlX * z) * sin + e.swirlY * d;
        at[2] = z * cos + (e.swirlX * y - e.swirlY * x) * sin + e.swirlZ * d;
    }

    // ---- hitting things ----

    /** The collider of that name; null for the ground and for a plane. */
    private ParticleCollider walls(String name) {
        if (name.equals("ground") || name.equals("plane")) {
            return null;
        }
        ParticleCollider its = colliders.get(name);
        World of = colliderWorlds.get(name);
        if (its != null && of != host.world()) {
            if (!host.lives(of)) {
                colliders.remove(name);
                colliderWorlds.remove(name);
            }
            its = null;
        }
        if (its == null) {
            if (warned.add("walls " + name)) {
                LOG.warn("An effect collides with \"" + name + "\", which this scene does not have; give it with "
                        + "particles().collideWith(\"" + name + "\", ...). Its particles use the ground");
            }
        }
        return its;
    }

    /** Every so many frames each particle's way is asked for, so that all have their turn within the limit. */
    private int checks(Cloud c) {
        return Math.max(1, (c.count + Math.max(1, rays) - 1) / Math.max(1, rays));
    }

    private float groundHeight(PlayedEffect p, EmitterData e, float x, float z) {
        if (e.collide.equals("plane")) {
            return e.plane;
        }
        float h = host.ground(x, z);
        return Float.isNaN(h) ? host.hasGround() ? Float.NEGATIVE_INFINITY : p.y : h;
    }

    private boolean ground(PlayedEffect p, EmitterData e, Cloud c, int i) {
        int o = i * 3;
        float x = c.position[o];
        float z = c.position[o + 2];
        float h = groundHeight(p, e, x, z) + e.thick;
        if (c.position[o + 1] >= h) {
            return false;
        }
        c.position[o + 1] = h;
        v2.set(0f, 1f, 0f);
        if (host.hasGround() && !e.collide.equals("plane")) {
            float a = groundHeight(p, e, x - 0.2f, z);
            float b = groundHeight(p, e, x + 0.2f, z);
            float d = groundHeight(p, e, x, z - 0.2f);
            float f = groundHeight(p, e, x, z + 0.2f);
            v2.set(a - b, 0.4f, d - f).nor();
            if (Float.isNaN(v2.x) || Float.isInfinite(a + b + d + f)) {
                v2.set(0f, 1f, 0f);
            }
        }
        return true;
    }

    private boolean wall(ParticleCollider walls, EmitterData e, Cloud c, int i) {
        int o = i * 3;
        v1.set(c.checked[o], c.checked[o + 1], c.checked[o + 2]);
        v3.set(c.position[o], c.position[o + 1], c.position[o + 2]);
        if (v1.epsilonEquals(v3, 1e-5f)) {
            return false;
        }
        boolean met = walls.hit(v1, v3, v4, v2);
        if (met) {
            c.position[o] = v4.x + v2.x * e.thick;
            c.position[o + 1] = v4.y + v2.y * e.thick;
            c.position[o + 2] = v4.z + v2.z * e.thick;
        }
        c.checked[o] = c.position[o];
        c.checked[o + 1] = c.position[o + 1];
        c.checked[o + 2] = c.position[o + 2];
        return met;
    }

    /** What a hit does; {@link #v2} is away from the thing. False when the particle ends. */
    private boolean hit(PlayedEffect p, EmitterData e, Cloud c, int i) {
        int o = i * 3;
        float vx = c.velocity[o];
        float vy = c.velocity[o + 1];
        float vz = c.velocity[o + 2];
        float into = -(vx * v2.x + vy * v2.y + vz * v2.z);
        boolean hard = into > LEAST_HIT;
        if (into > 0f) {
            float back = hard && e.onHit == Hit.BOUNCE ? 1f + e.bounce : 1f;
            vx += v2.x * into * back;
            vy += v2.y * into * back;
            vz += v2.z * into * back;
            float along = vx * v2.x + vy * v2.y + vz * v2.z;   // what is across the surface slows down
            float slide = hard ? 1f - e.friction : 1f - e.friction * 0.1f;
            c.velocity[o] = v2.x * along + (vx - v2.x * along) * slide;
            c.velocity[o + 1] = v2.y * along + (vy - v2.y * along) * slide;
            c.velocity[o + 2] = v2.z * along + (vz - v2.z * along) * slide;
        }
        boolean first = c.hits[i] == 0;
        if (hard || first) {
            c.hits[i]++;
        }
        boolean ends = e.onHit == Hit.DIE || c.hits[i] >= e.hits;
        if (e.onHit == Hit.STICK) {
            c.hits[i] = Cloud.STUCK;
        }
        if (e.hit != null && (hard || first)) {
            happens(p, e.hit, c.position[o], c.position[o + 1], c.position[o + 2], v2);
        }
        return p.used && !ends;
    }

    private void happens(PlayedEffect p, Event event, float x, float y, float z, Vector3 normal) {
        if (event.chance < 1f && random.nextFloat() >= event.chance) {
            return;
        }
        if (event.sound != null) {
            host.sound(event.sound, x, y, z, event.volume);
        }
        if (event.decal != null) {
            host.decal(event.decal, x, y, z, normal.x, normal.y, normal.z, random.nextFloat() * 360f);
        }
        if (event.emitter < 0) {
            return;
        }
        EmitterData next = p.data.emitters[event.emitter];
        float nx = normal.x;   // an event of the next one may use the same vector
        float ny = normal.y;
        float nz = normal.z;
        for (int b = 0; b < next.bursts.length; b += 3) {
            int n = Math.round(between(next.bursts[b + 1], next.bursts[b + 2]) * share);
            n = next.bursts[b + 2] > 0f ? Math.max(1, n) : 0;
            for (int k = 0; k < n && p.used; k++) {
                if (!one(p, event.emitter, next, x, y, z, away.set(nx, ny, nz), 0f, 0f, 0f, 0f)) {
                    break;
                }
            }
        }
        normal.set(nx, ny, nz);
    }

    private final Vector3 away = new Vector3();

    // ---- lights and models ----

    private void gather() {
        lights.clear();
        copies.clear();
        copyOf.clear();
        for (int n = 0; n < playing.size; n++) {
            PlayedEffect p = playing.get(n);
            for (int k = 0; !p.away && k < p.data.emitters.length; k++) {
                EmitterData e = p.data.emitters[k];
                Cloud c = p.clouds[k];
                if (c == null || c.count == 0) {
                    continue;
                }
                if (e.lightRange > 0f) {
                    light(p, k, e, c);
                }
                if (e.draw == Draw.MODEL) {
                    for (int i = 0; i < c.count; i++) {
                        float size = c.large[i] * e.size.at(c.age[i] / c.life[i]);
                        copies.addAll(c.position[i * 3], c.position[i * 3 + 1], c.position[i * 3 + 2], size);
                        copies.addAll(c.turn[i], c.mix[i]);
                        copyOf.add(e);
                    }
                }
            }
        }
    }

    /** In the middle of the particles, as strong as they are many and young. */
    private void light(PlayedEffect p, int k, EmitterData e, Cloud c) {
        float x = 0f;
        float y = 0f;
        float z = 0f;
        float young = 0f;
        for (int i = 0; i < c.count; i++) {
            float w = Math.max(0f, 1f - c.age[i] / c.life[i]);
            x += c.position[i * 3] * w;
            y += c.position[i * 3 + 1] * w;
            z += c.position[i * 3 + 2] * w;
            young += w;
        }
        if (young < 1e-3f) {
            return;
        }
        float strength = Math.min(1f, 2f * young / Math.max(1f, Math.min(e.max, e.typical()) * share));
        if (e.lightFlicker > 0f) {
            float a = (float) (time * 9.0 % 6283.1853);
            strength *= 1f - e.lightFlicker * (0.5f + 0.25f * MathUtils.sin(a + p.slot)
                    + 0.25f * MathUtils.sin(a * 2.3f + p.slot * 2f));
        }
        lights.addAll(x / young, y / young, z / young, e.lightColor.r);
        lights.addAll(e.lightColor.g, e.lightColor.b, e.lightIntensity * strength, e.lightRange * p.scale);
    }

    @Override
    public int lights() {
        return lights.size / 8;
    }

    @Override
    public float light(int i, Vector3 position, Color color) {
        int o = i * 8;
        position.set(lights.items[o], lights.items[o + 1], lights.items[o + 2]);
        color.set(lights.items[o + 3], lights.items[o + 4], lights.items[o + 5], 1f);
        return lights.items[o + 6];
    }

    @Override
    public float lightRange(int i) {
        return lights.items[i * 8 + 7];
    }

    @Override
    public int copies() {
        return copyOf.size;
    }

    @Override
    public String copyModel(int i) {
        return copyOf.get(i).model;
    }

    @Override
    public String copyMaterial(int i) {
        return copyOf.get(i).material;
    }

    @Override
    public void copyAt(int i, Matrix4 out) {
        int o = i * 6;
        float r = copies.items[o + 5] * 1000f;   // each turns round an axis of its own
        v1.set(MathUtils.sin(r), MathUtils.sin(r * 1.7f) + 0.2f, MathUtils.cos(r)).nor();
        float size = copies.items[o + 3];
        out.idt().set(copies.items[o], copies.items[o + 1], copies.items[o + 2],
                quaternion.set(v1, copies.items[o + 4]).x, quaternion.y, quaternion.z, quaternion.w, size, size, size);
    }

    // ---- quads ----

    @Override
    public void light(float r, float g, float b) {
        lightR = r;
        lightG = g;
        lightB = b;
    }

    @Override
    public void clear() {   // a new world is drawn: update() ends what is not of it
    }

    @Override
    public int count() {
        return alive;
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
    public int groupCount(int g) {
        return looks.count[g];
    }

    @Override
    public int groupStart(int g) {
        return looks.start[g];
    }

    private int look(EmitterData e) {
        return looks.of(e.texture, e.additive, e.soft);
    }

    private static boolean quads(EmitterData e) {
        return e.draw != Draw.MODEL && e.draw != Draw.NONE;
    }

    private boolean isSeen(Camera camera, EmitterData e, Cloud c) {
        float x = (c.minX + c.maxX) / 2f;
        float y = (c.minY + c.maxY) / 2f;
        float z = (c.minZ + c.maxZ) / 2f;
        float dx = c.maxX - x;
        float dy = c.maxY - y;
        float dz = c.maxZ - z;
        float reach = (float) Math.sqrt(dx * dx + dy * dy + dz * dz) + 2f * e.maxSize * e.size.highest() + 0.5f;
        return camera.frustum.sphereInFrustum(x, y, z, reach);
    }

    @Override
    public int write(float[] out, Camera camera) {
        long start = System.nanoTime();
        int n = quads(out, camera);
        writing = System.nanoTime() - start;
        return n;
    }

    private int quads(float[] out, Camera camera) {
        looks.reset();
        far(camera);
        int all = 0;
        for (int n = 0; n < playing.size; n++) {
            PlayedEffect p = playing.get(n);
            for (int k = 0; k < p.data.emitters.length; k++) {
                EmitterData e = p.data.emitters[k];
                Cloud c = p.clouds[k];
                if (c == null || c.count == 0 || !quads(e)) {
                    continue;
                }
                c.seen = !p.away && isSeen(camera, e, c);
                if (c.seen) {
                    int g = look(e);
                    looks.count[g] += c.count;
                }
            }
        }
        if (cursor.length < looks.size()) {
            cursor = new int[looks.start.length];
        }
        for (int g = 0; g < looks.size(); g++) {
            looks.start[g] = cursor[g] = all;
            all += looks.count[g];
        }
        quads.look(camera);
        for (int n = 0; n < playing.size; n++) {
            PlayedEffect p = playing.get(n);
            for (int k = 0; k < p.data.emitters.length; k++) {
                EmitterData e = p.data.emitters[k];
                Cloud c = p.clouds[k];
                if (c != null && c.count > 0 && quads(e) && c.seen) {
                    write(out, camera, p, e, c, look(e));
                }
            }
        }
        quads.wholePicture();
        return all;
    }

    /** The effects that are farther away are drawn first; nearly in order from the frame before. */
    private void far(Camera camera) {
        for (int i = 1; i < playing.size; i++) {
            PlayedEffect p = playing.get(i);
            int k = i;
            while (k > 0 && playing.get(k - 1).distance < p.distance) {
                playing.set(k, playing.get(k - 1));
                k--;
            }
            playing.set(k, p);
        }
    }

    private void write(float[] out, Camera camera, PlayedEffect p, EmitterData e, Cloud c, int look) {
        boolean sorted = e.sort && !e.additive;
        if (sorted) {
            for (int i = 0; i < c.count; i++) {
                c.order[i] = i;
                c.depth[i] = (c.position[i * 3] - camera.position.x) * camera.direction.x
                        + (c.position[i * 3 + 1] - camera.position.y) * camera.direction.y
                        + (c.position[i * 3 + 2] - camera.position.z) * camera.direction.z;
            }
            c.sort();
        }
        float litR = 1f + (lightR - 1f) * e.lit;
        float litG = 1f + (lightG - 1f) * e.lit;
        float litB = 1f + (lightB - 1f) * e.lit;
        float stretch = e.draw == Draw.STRETCHED ? e.stretch : 0f;
        quads.wholePicture();
        float[] sizes = e.size.table;
        float[] colors = e.color.table;
        for (int n = 0; n < c.count; n++) {
            int i = sorted ? c.order[n] : n;
            float t = Math.min(1f, c.age[i] / c.life[i]);
            int o = i * 3;
            float x = t * Curve.STEPS;   // once for all curves: this runs for every particle
            int k = Math.min(Curve.STEPS - 1, (int) x);
            float u = x - k;
            float half = 0.5f * c.large[i] * (sizes[k] + (sizes[k + 1] - sizes[k]) * u);
            k *= 4;
            float r = colors[k] + (colors[k + 4] - colors[k]) * u;
            float g = colors[k + 1] + (colors[k + 5] - colors[k + 1]) * u;
            float b = colors[k + 2] + (colors[k + 6] - colors[k + 2]) * u;
            float a = colors[k + 3] + (colors[k + 7] - colors[k + 3]) * u;
            if (e.color2 != null) {
                float mix = c.mix[i];
                r += (e.color2.at(t, 0) - r) * mix;
                g += (e.color2.at(t, 1) - g) * mix;
                b += (e.color2.at(t, 2) - b) * mix;
                a += (e.color2.at(t, 3) - a) * mix;
            }
            if (e.frames > 1) {
                int shown = e.randomFrame ? (int) (c.mix[i] * e.frames) : e.framesPerSecond > 0f
                        ? (int) (c.age[i] * e.framesPerSecond) % e.frames : (int) (t * e.frames);
                quads.picture(Math.min(shown, e.frames - 1), e.columns, e.rows);
            }
            int quad = cursor[look]++;
            if (e.draw == Draw.FLAT || e.draw == Draw.UPRIGHT) {
                quads.standing(out, quad, c.position[o], c.position[o + 1], c.position[o + 2], half, c.turn[i],
                        e.draw == Draw.FLAT, r * litR, g * litG, b * litB, a);
            } else {
                quads.write(out, quad, c.position[o], c.position[o + 1], c.position[o + 2], c.velocity[o],
                        c.velocity[o + 1], c.velocity[o + 2], stretch, half, c.turn[i], r * litR, g * litG, b * litB,
                                a);
            }
        }
    }

    // ---- for tests and tools ----

    /** The particles of one emitter of an effect. */
    Cloud cloudOf(int handle, int emitter) {
        PlayedEffect p = of(handle);
        return p == null ? null : p.clouds[emitter];
    }
}
