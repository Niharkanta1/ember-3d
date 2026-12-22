package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.assets.Assets;
import dev.ember3d.particles.EffectPreview;
import dev.ember3d.particles.ParticleCollider;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.Particles;
import dev.ember3d.particles.TrailStyle;
import dev.ember3d.render.internal.BillboardSource;
import java.util.Objects;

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

    /** The engine's picture of a leaf, as a texture of an effect (F3-074). */
    public static final String LEAF = BillboardSource.LEAF;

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
    private float[] air;        // wind share, wander, floor (F3-074)
    private float[] fadeIn;
    private float[] phase;      // of its wandering
    private int phases;

    /** Groups met so far: texture (null for the built-in dot) and blend mode. Grow, never shrink. */
    private final Array<String> groupTextures = new Array<>(true, 4);
    private boolean[] groupAdditive = new boolean[4];
    private int[] groupCount = new int[4];
    private int[] groupStart = new int[4];
    private int[] groupCursor = new int[4];

    private final EffectLibrary effects = new EffectLibrary();
    private final Wind wind = new Wind();
    private final QuadWriter quads = new QuadWriter();
    private final SurroundPool surrounding = new SurroundPool(effects, wind);
    private final RibbonPool ribbons = new RibbonPool(effects);
    private final EffectPool playing = new EffectPool(effects, wind, ribbons);
    private double time;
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
        air = new float[n * 3];
        fadeIn = new float[n];
        phase = new float[n];
        count = 0;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Particles
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void define(String name, ParticleEffect effect) {
        Objects.requireNonNull(name, "name");
        check(effect);
        effects.define(name, effect);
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
        if (effects.isWhole(name)) {   // F3-120: once, also when it would loop
            return playing.play(name, x, y, z, whole.set(dirX, dirY, dirZ), true) == 0 ? 0 : 1;
        }
        ParticleEffect effect = named(name);
        return effect == null ? 0 : burst(effect, x, y, z, dirX, dirY, dirZ);
    }

    @Override
    public int emit(String name, float x, float y, float z, float dirX, float dirY, float dirZ, int n) {
        ParticleEffect effect = named(name);
        return effect == null ? 0 : emit(effect, x, y, z, dirX, dirY, dirZ, n);
    }

    /** Gives it the game's assets, for effect files; {@code strict} makes a file with problems throw (dev runs). */
    public void bind(Assets assets, boolean strict) {
        effects.bind(assets, strict);
        playing.bind(assets);
    }

    private final Vector3 whole = new Vector3();

    /** The effects that play (F3-120), which are drawn beside these. */
    public EffectPool playing() {
        return playing;
    }

    @Override
    public int play(String effect, float x, float y, float z) {
        return playing.play(effect, x, y, z, null, false);
    }

    @Override
    public int play(String effect, Vector3 position, Vector3 direction) {
        return playing.play(effect, position.x, position.y, position.z, direction, false);
    }

    @Override
    public void move(int handle, float x, float y, float z) {
        playing.move(handle, x, y, z);
    }

    @Override
    public void follow(int handle, Vector3 position, Quaternion turn, float speed, float scale) {
        playing.follow(handle, position, turn, speed, scale);
    }

    @Override
    public void stop(int handle) {
        playing.stop(handle);
    }

    @Override
    public void remove(int handle) {
        playing.remove(handle);
    }

    @Override
    public boolean isPlaying(int handle) {
        return playing.isPlaying(handle);
    }

    /** Trails and beams (F3-121), which are drawn after the effects. */
    public RibbonPool ribbons() {
        return ribbons;
    }

    @Override
    public void defineTrail(String name, TrailStyle style) {
        effects.defineTrail(Objects.requireNonNull(name, "name"), TrailData.of(style));
    }

    @Override
    public int beam(String style, Vector3 from, Vector3 to, float seconds) {
        return ribbons.beam(style, from, to, seconds);
    }

    private final Preview preview = new Preview(effects, playing, ribbons);

    @Override
    public EffectPreview preview() {
        return preview;
    }

    @Override
    public int trails() {
        return ribbons.living();
    }

    @Override
    public int effects() {
        return playing.effectCount();
    }

    @Override
    public int effectParticles() {
        return playing.count();
    }

    @Override
    public void collideWith(String name, ParticleCollider collider) {
        playing.collideWith(Objects.requireNonNull(name, "name"), collider);
    }

    /** The particles around the camera (F3-074), which are drawn beside these. */
    public SurroundPool surrounding() {
        return surrounding;
    }

    @Override
    public void surround(String effect, int amount) {
        surrounding.surround(effect, amount, SurroundPool.BOX, SurroundPool.DOWN);
    }

    @Override
    public void surround(String effect, int amount, Vector3 box, Vector3 direction) {
        surrounding.surround(effect, amount, box, direction);
    }

    @Override
    public Vector3 wind() {
        return wind.steady;
    }

    @Override
    public void setGusts(float share) {
        if (!(share >= 0f && share <= 1f)) {
            throw new IllegalArgumentException("Gusts must be from 0 to 1, got " + share);
        }
        wind.gusts = share;
    }

    @Override
    public void setDensity(float share) {
        surrounding.setDensity(share);
    }

    @Override
    public float density() {
        return surrounding.density();
    }

    /**
     * Moves what is at {@code p} in {@code xyz} by about {@code way} metres on a path of its own. Three slow waves;
     * {@code phase} tells one path from another.
     */
    static void wander(float[] xyz, int p, float way, double time, float phase) {
        float t = (float) (time % 6283.1853);   // whole turns of all three waves
        xyz[p] += way * MathUtils.sin(t * 1.1f + phase);
        xyz[p + 1] += way * 0.6f * MathUtils.sin(t * 1.7f + phase * 1.3f + 2f);
        xyz[p + 2] += way * MathUtils.sin(t * 0.9f + phase * 1.7f + 4f);
    }

    private ParticleEffect named(String name) {
        return effects.named(name);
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
            air[p] = effect.windShare;
            air[p + 1] = effect.wander;
            air[p + 2] = effect.floor;
            fadeIn[i] = effect.fadeIn;
            phase[i] = phases++ % 1000 * 2.4f;
        }
        return emitted;
    }

    private float between(float min, float max) {
        return min == max ? min : min + random.nextFloat() * (max - min);
    }

    /** Throws when the effect cannot be emitted, naming the value. */
    static void check(ParticleEffect e) {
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
        if (!(e.wander >= 0f) || !(e.windShare >= 0f) || !(e.fadeIn >= 0f && e.fadeIn <= 1f)) {
            throw new IllegalArgumentException("ParticleEffect.wander and windShare must be >= 0 and fadeIn 0 to 1, got "
                    + e.wander + ", " + e.windShare + " and " + e.fadeIn);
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
        float[] oldAir = air;
        float[] oldFadeIn = fadeIn;
        float[] oldPhase = phase;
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
        System.arraycopy(oldAir, 0, air, 0, keep * 3);
        System.arraycopy(oldFadeIn, 0, fadeIn, 0, keep);
        System.arraycopy(oldPhase, 0, phase, 0, keep);
        count = keep;
    }

    @Override
    public long dropped() {
        return dropped;
    }

    @Override
    public void setSeed(long seed) {
        random.setSeed(seed);
        playing.setSeed(seed);
        ribbons.setSeed(seed);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // BillboardSource
    // ---------------------------------------------------------------------------------------------------------------

    @Override
    public void update(float delta) {
        if (!(delta > 0f)) {
            return;
        }
        wind.advance(delta);
        time += delta;
        int i = 0;
        while (i < count) {
            age[i] += delta;
            if (age[i] >= life[i]) {
                fill(--count, i);   // the last takes its place, and is updated next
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
            if (air[p] > 0f) {
                position[p] += wind.now.x * air[p] * delta;
                position[p + 1] += wind.now.y * air[p] * delta;
                position[p + 2] += wind.now.z * air[p] * delta;
            }
            if (air[p + 1] > 0f) {
                wander(position, p, air[p + 1] * delta, time, phase[i]);
            }
            if (position[p + 1] < air[p + 2]) {
                age[i] = life[i];   // gone in the next step
            }
            rotation[i * 2] += rotation[i * 2 + 1] * delta;
            i++;
        }
    }

    /** Copies particle {@code from} into slot {@code to}. */
    private void fill(int from, int to) {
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
        System.arraycopy(air, from * 3, air, to * 3, 3);
        fadeIn[to] = fadeIn[from];
        phase[to] = phase[from];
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
        quads.look(camera);
        for (int i = 0; i < count; i++) {
            float t = Math.min(1f, age[i] / life[i]);
            float half = 0.5f * (size[i * 2] + (size[i * 2 + 1] - size[i * 2]) * t);
            int p = i * 3;
            int c = i * 8;
            float r = color[c] + (color[c + 4] - color[c]) * t;
            float gr = color[c + 1] + (color[c + 5] - color[c + 1]) * t;
            float b = color[c + 2] + (color[c + 6] - color[c + 2]) * t;
            float a = color[c + 3] + (color[c + 7] - color[c + 3]) * t;
            float shown = fadeIn[i] > 0f ? Math.min(1f, t / fadeIn[i]) : 1f;
            quads.write(out, groupCursor[group[i]]++, position[p], position[p + 1], position[p + 2],
                    velocity[p], velocity[p + 1], velocity[p + 2], motion[p + 2], half, rotation[i * 2], r, gr, b,
                    a * shown);
        }
        return count;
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
