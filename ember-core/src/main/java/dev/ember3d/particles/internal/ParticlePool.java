package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Log;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.internal.BillboardSource;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The particles (F3-031), without GL: emitting, moving, ageing and removing them in reused arrays (live particles are
 * packed at the front; a dead one is replaced by the last), and writing them as camera-facing quads grouped by texture
 * and blend mode for the world pass.
 */
public final class ParticlePool implements Particles, BillboardSource {

    /** Particles at start. */
    public static final int DEFAULT_CAPACITY = 2048;
    /** Particles at most: 4 vertices each must fit short indices. */
    public static final int MAX_CAPACITY = 1 << 14;

    private static final Log LOG = Log.get("particles");
    /** Below this speed (m/s) a stretched particle is drawn as a plain quad. */
    private static final float STILL = 1e-3f;

    private int capacity;
    private int count;
    private long dropped;
    // state per particle
    private float[] position;   // xyz
    private float[] velocity;   // xyz
    private float[] age;
    private float[] life;
    private float[] size;       // start, end
    private float[] color;      // start rgba, end rgba
    private float[] rotation;   // angle, spin (degrees, degrees per second)
    private float[] motion;     // gravity, drag, stretch
    private int[] group;

    /** Groups met so far: texture (null for the built-in dot) and blend mode. Grow, never shrink. */
    private final Array<String> groupTextures = new Array<>(true, 4);
    private boolean[] groupAdditive = new boolean[4];
    private int[] groupCount = new int[4];
    private int[] groupStart = new int[4];
    private int[] groupCursor = new int[4];

    private final Map<String, ParticleEffect> effects = new HashMap<>();
    private final Set<String> warned = new HashSet<>();
    private final RandomXS128 random = new RandomXS128();

    public ParticlePool() {
        allocate(DEFAULT_CAPACITY);
    }

    private void allocate(int n) {
        capacity = n;
        position = new float[n * 3];
        velocity = new float[n * 3];
        age = new float[n];
        life = new float[n];
        size = new float[n * 2];
        color = new float[n * 8];
        rotation = new float[n * 2];
        motion = new float[n * 3];
        group = new int[n];
        count = 0;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Particles
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void define(String name, ParticleEffect effect) {
        Objects.requireNonNull(name, "name");
        check(effect);
        effects.put(name, effect);
    }

    @Override
    public ParticleEffect effect(String name) {
        return effects.get(name);
    }

    @Override
    public int burst(ParticleEffect effect, float x, float y, float z, float dirX, float dirY, float dirZ) {
        check(effect);
        return emit(effect, x, y, z, dirX, dirY, dirZ, effect.count);
    }

    @Override
    public int burst(String name, float x, float y, float z, float dirX, float dirY, float dirZ) {
        ParticleEffect effect = named(name);
        return effect == null ? 0 : burst(effect, x, y, z, dirX, dirY, dirZ);
    }

    @Override
    public int emit(String name, float x, float y, float z, float dirX, float dirY, float dirZ, int n) {
        ParticleEffect effect = named(name);
        return effect == null ? 0 : emit(effect, x, y, z, dirX, dirY, dirZ, n);
    }

    private ParticleEffect named(String name) {
        ParticleEffect effect = effects.get(name);
        if (effect == null && warned.add(String.valueOf(name))) {
            LOG.warn("Unknown particle effect \"" + name + "\"; defined: " + effects.keySet());
        }
        return effect;
    }

    @Override
    public int emit(ParticleEffect effect, float x, float y, float z, float dirX, float dirY, float dirZ, int n) {
        check(effect);
        if (n < 0) {
            throw new IllegalArgumentException("Particle count must be >= 0, got " + n);
        }
        int room = capacity - count;
        int emitted = Math.min(n, room);
        dropped += n - emitted;
        if (emitted == 0) {
            return 0;
        }
        // the direction and two axes across it
        float length = (float) Math.sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ);
        float dx = 0f;
        float dy = 1f;
        float dz = 0f;
        if (length > 1e-6f) {
            dx = dirX / length;
            dy = dirY / length;
            dz = dirZ / length;
        }
        // a = (up or x) × d, b = d × a
        float rx = Math.abs(dy) < 0.99f ? 0f : 1f;
        float ry = Math.abs(dy) < 0.99f ? 1f : 0f;
        float ax = ry * dz;
        float ay = -rx * dz;
        float az = rx * dy - ry * dx;
        float al = (float) Math.sqrt(ax * ax + ay * ay + az * az);
        ax /= al;
        ay /= al;
        az /= al;
        float bx = dy * az - dz * ay;
        float by = dz * ax - dx * az;
        float bz = dx * ay - dy * ax;
        float minCos = MathUtils.cosDeg(MathUtils.clamp(effect.spread, 0f, 180f));
        if (effect.spread >= 180f) {
            minCos = -1f;
        }
        int g = groupOf(effect.texture, effect.additive);

        for (int k = 0; k < emitted; k++) {
            int i = count++;
            float cos = 1f - random.nextFloat() * (1f - minCos);
            float sin = (float) Math.sqrt(Math.max(0f, 1f - cos * cos));
            float phi = random.nextFloat() * MathUtils.PI2;
            float c = MathUtils.cos(phi) * sin;
            float s = MathUtils.sin(phi) * sin;
            float speed = between(effect.minSpeed, effect.maxSpeed);
            int p = i * 3;
            position[p] = x;
            position[p + 1] = y;
            position[p + 2] = z;
            velocity[p] = (dx * cos + ax * c + bx * s) * speed;
            velocity[p + 1] = (dy * cos + ay * c + by * s) * speed;
            velocity[p + 2] = (dz * cos + az * c + bz * s) * speed;
            age[i] = 0f;
            life[i] = between(effect.minLifetime, effect.maxLifetime);
            size[i * 2] = effect.startSize;
            size[i * 2 + 1] = effect.endSize;
            int o = i * 8;
            color[o] = effect.startColor.r;
            color[o + 1] = effect.startColor.g;
            color[o + 2] = effect.startColor.b;
            color[o + 3] = effect.startColor.a;
            color[o + 4] = effect.endColor.r;
            color[o + 5] = effect.endColor.g;
            color[o + 6] = effect.endColor.b;
            color[o + 7] = effect.endColor.a;
            rotation[i * 2] = effect.randomRotation ? random.nextFloat() * 360f : 0f;
            rotation[i * 2 + 1] = between(effect.minSpin, effect.maxSpin);
            motion[p] = effect.gravity;
            motion[p + 1] = Math.max(0f, effect.drag);
            motion[p + 2] = Math.max(0f, effect.stretch);
            group[i] = g;
        }
        return emitted;
    }

    private float between(float min, float max) {
        return min == max ? min : min + random.nextFloat() * (max - min);
    }

    /** Throws when the effect cannot be emitted, naming the value. */
    private static void check(ParticleEffect e) {
        if (e == null) {
            throw new IllegalArgumentException("Particle effect is null");
        }
        if (e.count < 0) {
            throw new IllegalArgumentException("ParticleEffect.count must be >= 0, got " + e.count);
        }
        if (!(e.minLifetime > 0f) || !(e.maxLifetime >= e.minLifetime)) {
            throw new IllegalArgumentException("ParticleEffect lifetimes must be > 0 with min <= max, got "
                    + e.minLifetime + " to " + e.maxLifetime);
        }
        if (!(e.minSpeed >= 0f) || !(e.maxSpeed >= e.minSpeed)) {
            throw new IllegalArgumentException("ParticleEffect speeds must be >= 0 with min <= max, got "
                    + e.minSpeed + " to " + e.maxSpeed);
        }
        if (!(e.startSize >= 0f) || !(e.endSize >= 0f)) {
            throw new IllegalArgumentException("ParticleEffect sizes must be >= 0, got " + e.startSize + " and "
                    + e.endSize);
        }
        if (!(e.maxSpin >= e.minSpin)) {
            throw new IllegalArgumentException("ParticleEffect spin must have min <= max, got " + e.minSpin + " to "
                    + e.maxSpin);
        }
    }

    /** The group of a texture and blend mode, added on first use. */
    private int groupOf(String texture, boolean additive) {
        for (int g = 0; g < groupTextures.size; g++) {
            if (groupAdditive[g] == additive && Objects.equals(groupTextures.get(g), texture)) {
                return g;
            }
        }
        int g = groupTextures.size;
        groupTextures.add(texture);
        if (g >= groupAdditive.length) {
            groupAdditive = java.util.Arrays.copyOf(groupAdditive, g * 2);
            groupCount = java.util.Arrays.copyOf(groupCount, g * 2);
            groupStart = java.util.Arrays.copyOf(groupStart, g * 2);
            groupCursor = java.util.Arrays.copyOf(groupCursor, g * 2);
        }
        groupAdditive[g] = additive;
        return g;
    }

    @Override
    public void clear() {
        count = 0;
    }

    @Override
    public int count() {
        return count;
    }

    @Override
    public int capacity() {
        return capacity;
    }

    @Override
    public void setCapacity(int capacity) {
        if (capacity < 1 || capacity > MAX_CAPACITY) {
            throw new IllegalArgumentException("Particle capacity must be 1 to " + MAX_CAPACITY + ", got " + capacity);
        }
        if (capacity == this.capacity) {
            return;
        }
        int keep = Math.min(count, capacity);
        float[] oldPosition = position;
        float[] oldVelocity = velocity;
        float[] oldAge = age;
        float[] oldLife = life;
        float[] oldSize = size;
        float[] oldColor = color;
        float[] oldRotation = rotation;
        float[] oldMotion = motion;
        int[] oldGroup = group;
        allocate(capacity);
        System.arraycopy(oldPosition, 0, position, 0, keep * 3);
        System.arraycopy(oldVelocity, 0, velocity, 0, keep * 3);
        System.arraycopy(oldAge, 0, age, 0, keep);
        System.arraycopy(oldLife, 0, life, 0, keep);
        System.arraycopy(oldSize, 0, size, 0, keep * 2);
        System.arraycopy(oldColor, 0, color, 0, keep * 8);
        System.arraycopy(oldRotation, 0, rotation, 0, keep * 2);
        System.arraycopy(oldMotion, 0, motion, 0, keep * 3);
        System.arraycopy(oldGroup, 0, group, 0, keep);
        count = keep;
    }

    @Override
    public long dropped() {
        return dropped;
    }

    @Override
    public void setSeed(long seed) {
        random.setSeed(seed);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // BillboardSource
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void update(float delta) {
        if (!(delta > 0f)) {
            return;
        }
        int i = 0;
        while (i < count) {
            age[i] += delta;
            if (age[i] >= life[i]) {
                move(--count, i);   // the last takes its place, and is updated next
                continue;
            }
            int p = i * 3;
            velocity[p + 1] -= motion[p] * delta;
            float drag = motion[p + 1];
            if (drag > 0f) {
                float keep = Math.max(0f, 1f - drag * delta);
                velocity[p] *= keep;
                velocity[p + 1] *= keep;
                velocity[p + 2] *= keep;
            }
            position[p] += velocity[p] * delta;
            position[p + 1] += velocity[p + 1] * delta;
            position[p + 2] += velocity[p + 2] * delta;
            rotation[i * 2] += rotation[i * 2 + 1] * delta;
            i++;
        }
    }

    /** Copies particle {@code from} into slot {@code to}. */
    private void move(int from, int to) {
        if (from == to) {
            return;
        }
        System.arraycopy(position, from * 3, position, to * 3, 3);
        System.arraycopy(velocity, from * 3, velocity, to * 3, 3);
        age[to] = age[from];
        life[to] = life[from];
        size[to * 2] = size[from * 2];
        size[to * 2 + 1] = size[from * 2 + 1];
        System.arraycopy(color, from * 8, color, to * 8, 8);
        rotation[to * 2] = rotation[from * 2];
        rotation[to * 2 + 1] = rotation[from * 2 + 1];
        System.arraycopy(motion, from * 3, motion, to * 3, 3);
        group[to] = group[from];
    }

    @Override
    public int groups() {
        return groupTextures.size;
    }

    @Override
    public String groupTexture(int g) {
        return groupTextures.get(g);
    }

    @Override
    public boolean groupAdditive(int g) {
        return groupAdditive[g];
    }

    @Override
    public int groupCount(int g) {
        return groupCount[g];
    }

    @Override
    public int groupStart(int g) {
        return groupStart[g];
    }

    @Override
    public int write(float[] out, Camera camera) {
        int groups = groupTextures.size;
        for (int g = 0; g < groups; g++) {
            groupCount[g] = 0;
        }
        for (int i = 0; i < count; i++) {
            groupCount[group[i]]++;
        }
        int start = 0;
        for (int g = 0; g < groups; g++) {
            groupStart[g] = start;
            groupCursor[g] = start;
            start += groupCount[g];
        }
        // the view: d forward, r right = d × up, u up = r × d
        float fx = camera.direction.x;
        float fy = camera.direction.y;
        float fz = camera.direction.z;
        float rx = fy * camera.up.z - fz * camera.up.y;
        float ry = fz * camera.up.x - fx * camera.up.z;
        float rz = fx * camera.up.y - fy * camera.up.x;
        float rl = (float) Math.sqrt(rx * rx + ry * ry + rz * rz);
        if (rl < 1e-6f) {
            rx = 1f;
            ry = 0f;
            rz = 0f;
        } else {
            rx /= rl;
            ry /= rl;
            rz /= rl;
        }
        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;

        for (int i = 0; i < count; i++) {
            float t = Math.min(1f, age[i] / life[i]);
            float half = 0.5f * (size[i * 2] + (size[i * 2 + 1] - size[i * 2]) * t);
            int p = i * 3;
            float ax;
            float ay;
            float az;
            float bx;
            float by;
            float bz;
            float stretch = motion[p + 2];
            float vx = velocity[p];
            float vy = velocity[p + 1];
            float vz = velocity[p + 2];
            boolean stretched = false;
            if (stretch > 0f) {
                // the motion across the view
                float along = vx * fx + vy * fy + vz * fz;
                float sx = vx - fx * along;
                float sy = vy - fy * along;
                float sz = vz - fz * along;
                float across = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
                if (across > STILL) {
                    float speed = (float) Math.sqrt(vx * vx + vy * vy + vz * vz);
                    float length = half + 0.5f * speed * stretch;
                    sx /= across;
                    sy /= across;
                    sz /= across;
                    ax = sx * length;
                    ay = sy * length;
                    az = sz * length;
                    // across the motion, in the view plane: d × s
                    bx = (fy * sz - fz * sy) * half;
                    by = (fz * sx - fx * sz) * half;
                    bz = (fx * sy - fy * sx) * half;
                    stretched = true;
                } else {
                    ax = ay = az = bx = by = bz = 0f;
                }
            } else {
                ax = ay = az = bx = by = bz = 0f;
            }
            if (!stretched) {
                float angle = rotation[i * 2];
                float cos = MathUtils.cosDeg(angle);
                float sin = MathUtils.sinDeg(angle);
                ax = (rx * cos + ux * sin) * half;
                ay = (ry * cos + uy * sin) * half;
                az = (rz * cos + uz * sin) * half;
                bx = (ux * cos - rx * sin) * half;
                by = (uy * cos - ry * sin) * half;
                bz = (uz * cos - rz * sin) * half;
            }
            int c = i * 8;
            float r = color[c] + (color[c + 4] - color[c]) * t;
            float gr = color[c + 1] + (color[c + 5] - color[c + 1]) * t;
            float b = color[c + 2] + (color[c + 6] - color[c + 2]) * t;
            float a = color[c + 3] + (color[c + 7] - color[c + 3]) * t;
            float px = position[p];
            float py = position[p + 1];
            float pz = position[p + 2];
            int o = groupCursor[group[i]]++ * 4 * VERTEX_FLOATS;
            o = vertex(out, o, px - ax - bx, py - ay - by, pz - az - bz, 0f, 1f, r, gr, b, a);
            o = vertex(out, o, px + ax - bx, py + ay - by, pz + az - bz, 1f, 1f, r, gr, b, a);
            o = vertex(out, o, px + ax + bx, py + ay + by, pz + az + bz, 1f, 0f, r, gr, b, a);
            vertex(out, o, px - ax + bx, py - ay + by, pz - az + bz, 0f, 0f, r, gr, b, a);
        }
        return count;
    }

    private static int vertex(float[] out, int o, float x, float y, float z, float u, float v, float r, float g,
            float b, float a) {
        out[o] = x;
        out[o + 1] = y;
        out[o + 2] = z;
        out[o + 3] = u;
        out[o + 4] = v;
        out[o + 5] = r;
        out[o + 6] = g;
        out[o + 7] = b;
        out[o + 8] = a;
        return o + VERTEX_FLOATS;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // For tests
    // ---------------------------------------------------------------------------------------------------------------

    /** Particle {@code i}'s position into {@code out} (x, y, z). */
    public void position(int i, float[] out) {
        System.arraycopy(position, i * 3, out, 0, 3);
    }

    /** Particle {@code i}'s velocity into {@code out} (x, y, z). */
    public void velocity(int i, float[] out) {
        System.arraycopy(velocity, i * 3, out, 0, 3);
    }

    /** Particle {@code i}'s age and lifetime into {@code out}. */
    public void age(int i, float[] out) {
        out[0] = age[i];
        out[1] = life[i];
    }

    /** Particle {@code i}'s angle in degrees. */
    public float angle(int i) {
        return rotation[i * 2];
    }
}
