package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.core.Log;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.render.internal.AirSink;
import dev.ember3d.render.internal.BillboardSource;
import java.util.Arrays;
import java.util.Objects;

/**
 * Particles that fill a box around the camera (F3-074): dust, leaves, rain, snow. Each keeps its place in the world
 * when the camera moves; only the box moves, and what leaves it on one side comes in on the other. So their number
 * stays what was asked for, and they are faint at the box's sides and near the eye, where one would be seen to come or
 * go. Without OpenGL.
 *
 * <p>An effect is asked for by the game or by the environment; of the same one, the game's goes first.
 */
public final class SurroundPool implements BillboardSource, AirSink {

    /** Particles at most, of all effects. */
    public static final int CAPACITY = 4096;
    static final Vector3 BOX = new Vector3(16f, 10f, 16f);
    static final Vector3 DOWN = new Vector3(0f, -1f, 0f);

    private static final Log LOG = Log.get("particles");
    /** The outer part of the box, on each side, in which particles are fainter. */
    private static final float SIDE = 0.2f;
    /** Metres from the camera's plane: not drawn, and drawn fully. */
    private static final float EYE_NEAR = 0.3f;
    private static final float EYE_FAR = 1.2f;
    /** Seconds a particle takes to come up when more are asked for. */
    private static final float ARRIVAL = 1f;
    private static final float LONGEST_LEAVE = 4f;

    /** One effect and its particles, packed at the front. */
    private static final class Layer {
        final String name;
        final boolean environment;
        float amount;
        /** Asked for since the last frame; the environment's that are not are taken away. */
        boolean asked;
        /** Asked for since the last change of world, so it belongs to the new one. */
        boolean fresh = true;
        final Vector3 box = new Vector3(BOX);
        final Vector3 direction = new Vector3(DOWN);
        ParticleEffect effect;
        int group = -1;
        int count;
        int target;
        float[] position = new float[0];   // xyz
        float[] velocity = new float[0];   // xyz, without wind
        float[] life = new float[0];       // age, lifetime
        float[] turn = new float[0];       // angle, degrees per second
        float[] shown = new float[0];      // 0 to 1, while it comes and goes
        float[] phase = new float[0];

        Layer(String name, boolean environment) {
            this.name = name;
            this.environment = environment;
        }

        void hold(int n) {
            if (life.length >= n * 2) {
                return;
            }
            int size = Math.max(n, 64);
            position = Arrays.copyOf(position, size * 3);
            velocity = Arrays.copyOf(velocity, size * 3);
            life = Arrays.copyOf(life, size * 2);
            turn = Arrays.copyOf(turn, size * 2);
            shown = Arrays.copyOf(shown, size);
            phase = Arrays.copyOf(phase, size);
        }

        void move(int from, int to) {
            if (from == to) {
                return;
            }
            System.arraycopy(position, from * 3, position, to * 3, 3);
            System.arraycopy(velocity, from * 3, velocity, to * 3, 3);
            System.arraycopy(life, from * 2, life, to * 2, 2);
            System.arraycopy(turn, from * 2, turn, to * 2, 2);
            shown[to] = shown[from];
            phase[to] = phase[from];
        }
    }

    private final EffectLibrary effects;
    private final Wind wind;
    private final QuadWriter quads = new QuadWriter();
    private final RandomXS128 random = new RandomXS128();
    private final Array<Layer> layers = new Array<>(true, 4);
    /** Groups met so far: texture and blending. They grow, never shrink. */
    private final Array<String> groupTextures = new Array<>(true, 4);
    private boolean[] groupAdditive = new boolean[4];
    private int[] groupCount = new int[4];
    private int[] groupStart = new int[4];
    private int[] groupCursor = new int[4];

    private float density = 1f;
    private double time;
    private int count;
    private boolean tooManyReported;
    /** Whether the wind is the environment's now. */
    private boolean environmentWind;

    private final Vector3 eye = new Vector3();
    private final Vector3 forward = new Vector3(0f, 0f, -1f);
    /** Where the last frame's camera was; its boxes followed it. */
    private final Vector3 eyeBefore = new Vector3();
    private final Vector3 forwardBefore = new Vector3();
    /** False before the first frame of a world: its particles are there at once. */
    private boolean running;

    SurroundPool(EffectLibrary effects, Wind wind) {
        this.effects = effects;
        this.wind = wind;
    }

    void surround(String effect, int amount, Vector3 box, Vector3 direction) {
        Objects.requireNonNull(effect, "effect");
        if (amount < 0) {
            throw new IllegalArgumentException("The amount of a surrounding effect must be 0 or more, got " + amount);
        }
        if (!(box.x > 0f && box.y > 0f && box.z > 0f)) {
            throw new IllegalArgumentException("The box of a surrounding effect must be larger than 0, got " + box);
        }
        if (amount > 0 && effects.named(effect) == null) {
            return;   // logged
        }
        ask(effect, false, amount, box.x, box.y, box.z, direction.x, direction.y, direction.z);
    }

    private void ask(String effect, boolean environment, float amount, float boxX, float boxY, float boxZ, float dirX,
            float dirY, float dirZ) {
        Layer layer = null;
        for (int i = 0; i < layers.size; i++) {
            if (layers.get(i).environment == environment && layers.get(i).name.equals(effect)) {
                layer = layers.get(i);
            }
        }
        if (layer == null) {
            if (amount <= 0f) {
                return;
            }
            layer = new Layer(effect, environment);
            layers.add(layer);
        }
        layer.amount = amount;
        layer.asked = true;
        layer.fresh = true;
        if (amount <= 0f) {
            return;
        }
        layer.box.set(boxX, boxY, boxZ);
        boolean turned = layer.direction.x != dirX || layer.direction.y != dirY || layer.direction.z != dirZ;
        layer.direction.set(dirX, dirY, dirZ);
        if (turned) {
            layer.effect = null;   // fly the new way
        }
    }

    void setDensity(float share) {
        if (!(share >= 0f && share <= 1f)) {
            throw new IllegalArgumentException("Particle density must be from 0 to 1, got " + share);
        }
        density = share;
    }

    float density() {
        return density;
    }

    // ---- from the environment (AirSink) ----

    @Override
    public void beginAir() {
        for (int i = 0; i < layers.size; i++) {
            if (layers.get(i).environment) {
                layers.get(i).asked = false;
            }
        }
    }

    @Override
    public void air(String effect, float amount, float[] box, float[] direction) {
        if (effects.named(effect) != null) {
            ask(effect, true, amount, box[0], box[1], box[2], direction[0], direction[1], direction[2]);
        }
    }

    @Override
    public void endAir() {
        for (int i = 0; i < layers.size; i++) {
            Layer layer = layers.get(i);
            if (layer.environment && !layer.asked) {
                layer.amount = 0f;
            }
        }
    }

    @Override
    public void wind(boolean has, float x, float z, float gusts) {
        if (has) {
            wind.steady.set(x, 0f, z);
            wind.gusts = gusts;
        } else if (environmentWind) {
            wind.steady.setZero();
        }
        environmentWind = has;
    }

    // ---- BillboardSource ----

    @Override
    public void look(Camera camera) {
        eye.set(camera.position);
        forward.set(camera.direction);
    }

    @Override
    public void update(float delta) {
        time += Math.max(0f, delta);
        count = 0;
        for (int i = layers.size - 1; i >= 0; i--) {
            Layer layer = layers.get(i);
            if (layer.amount <= 0f && (layer.count == 0 || !running)) {
                layers.removeIndex(i);
            }
        }
        for (int i = 0; i < layers.size; i++) {
            update(layers.get(i), Math.max(0f, delta));
            layers.get(i).fresh = false;
        }
        running = true;
        eyeBefore.set(eye);
        forwardBefore.set(forward);
    }

    private void update(Layer layer, float delta) {
        ParticleEffect effect = effects.get(layer.name);
        if (effect == null) {   // its group was unloaded
            layer.count = 0;
            layer.effect = null;
            return;
        }
        if (effect != layer.effect) {   // new, changed on disk, or turned: each stays where it is
            ParticlePool.check(effect);
            layer.effect = effect;
            layer.group = groupOf(effect.texture, effect.additive);
            for (int i = 0; i < layer.count; i++) {
                start(layer, i);
                layer.life[i * 2] = random.nextFloat() * layer.life[i * 2 + 1];
            }
        }
        layer.target = target(layer);
        if (!running || jumped(layer.box)) {   // another place: the box is filled anew
            layer.count = 0;
            fill(layer, 1f);
        } else {
            fill(layer, 0f);
        }
        float leaving = delta / MathUtils.clamp(effect.maxLifetime, 0.1f, LONGEST_LEAVE);
        boolean hidden = effect.endColor.a <= 0f || effect.endSize <= 0f;
        hidden &= effect.startColor.a <= 0f || effect.fadeIn > 0f || effect.startSize <= 0f;
        float windX = wind.now.x * effect.windShare * delta;
        float windY = wind.now.y * effect.windShare * delta;
        float windZ = wind.now.z * effect.windShare * delta;
        float keep = Math.max(0f, 1f - effect.drag * delta);
        float gravity = effect.gravity * delta;
        float wander = effect.wander * delta;
        float cx = center(layer.box, 0);
        float cy = center(layer.box, 1);
        float cz = center(layer.box, 2);
        float[] v = layer.velocity;   // nothing below makes the arrays longer
        float[] at = layer.position;
        float[] life = layer.life;
        float[] turn = layer.turn;
        int i = 0;
        while (i < layer.count) {
            if (i >= layer.target) {
                layer.shown[i] -= leaving;
                if (layer.shown[i] <= 0f) {
                    layer.move(--layer.count, i);
                    continue;
                }
            } else if (layer.shown[i] < 1f) {
                layer.shown[i] = Math.min(1f, layer.shown[i] + delta / ARRIVAL);
            }
            life[i * 2] += delta;
            if (life[i * 2] >= life[i * 2 + 1]) {
                if (hidden) {   // nobody sees it: anywhere in the box
                    place(layer, i);
                    start(layer, i);
                } else {        // it is in view, so it goes on from where it is
                    life[i * 2] %= life[i * 2 + 1];
                    if (effect.gravity != 0f || effect.drag > 0f) {
                        fly(layer, i);
                    }
                }
            }
            int p = i * 3;
            float vx = v[p] * keep;
            float vy = (v[p + 1] - gravity) * keep;
            float vz = v[p + 2] * keep;
            v[p] = vx;
            v[p + 1] = vy;
            v[p + 2] = vz;
            at[p] += vx * delta + windX;
            at[p + 1] += vy * delta + windY;
            at[p + 2] += vz * delta + windZ;
            if (wander > 0f) {
                ParticlePool.wander(at, p, wander, time, layer.phase[i]);
            }
            turn[i * 2] += turn[i * 2 + 1] * delta;
            at[p] = into(at[p], cx, layer.box.x);
            at[p + 1] = into(at[p + 1], cy, layer.box.y);
            at[p + 2] = into(at[p + 2], cz, layer.box.z);
            i++;
        }
        count += layer.count;
    }

    /** How many of it there are to be, once all effects together fit. */
    private int target(Layer layer) {
        if (layer.environment) {
            for (int i = 0; i < layers.size; i++) {
                Layer other = layers.get(i);
                if (!other.environment && other.amount > 0f && other.name.equals(layer.name)) {
                    return 0;
                }
            }
        }
        float all = 0f;
        for (int i = 0; i < layers.size; i++) {
            all += layers.get(i).amount;
        }
        all *= density;
        float fit = 1f;
        if (all > CAPACITY) {
            fit = CAPACITY / all;
            if (!tooManyReported) {
                tooManyReported = true;
                LOG.warn(Math.round(all) + " particles are to surround the camera, and there is room for " + CAPACITY
                        + "; each effect gets less");
            }
        }
        return (int) (layer.amount * density * fit + 0.5f);
    }

    private void fill(Layer layer, float shown) {
        // those that are on their way out may still take room
        int to = Math.min(layer.target, layer.count + CAPACITY - total());
        if (layer.count >= to) {
            return;
        }
        layer.hold(to);
        while (layer.count < to) {
            int i = layer.count++;
            place(layer, i);
            start(layer, i);
            layer.life[i * 2] = random.nextFloat() * layer.life[i * 2 + 1];
            layer.shown[i] = shown;
        }
    }

    private int total() {
        int n = 0;
        for (int i = 0; i < layers.size; i++) {
            n += layers.get(i).count;
        }
        return n;
    }

    /** Anywhere in the box. */
    private void place(Layer layer, int i) {
        layer.position[i * 3] = center(layer.box, 0) + (random.nextFloat() - 0.5f) * layer.box.x;
        layer.position[i * 3 + 1] = center(layer.box, 1) + (random.nextFloat() - 0.5f) * layer.box.y;
        layer.position[i * 3 + 2] = center(layer.box, 2) + (random.nextFloat() - 0.5f) * layer.box.z;
    }

    /** A new life at the same place. */
    private void start(Layer layer, int i) {
        ParticleEffect e = layer.effect;
        fly(layer, i);
        layer.life[i * 2] = 0f;
        layer.life[i * 2 + 1] = between(e.minLifetime, e.maxLifetime);
        layer.turn[i * 2] = e.randomRotation ? random.nextFloat() * 360f : 0f;
        layer.turn[i * 2 + 1] = between(e.minSpin, e.maxSpin);
        layer.phase[i] = random.nextFloat() * 1000f;
    }

    /** Gives it its speed, within the effect's spread around the direction. */
    private void fly(Layer layer, int i) {
        ParticleEffect e = layer.effect;
        float x = layer.direction.x;
        float y = layer.direction.y;
        float z = layer.direction.z;
        float length = Vector3.len(x, y, z);
        if (length < 1e-6f) {
            y = -1f;
            length = 1f;
        }
        x /= length;
        y /= length;
        z /= length;
        float min = e.spread >= 180f ? -1f : MathUtils.cosDeg(Math.max(0f, e.spread));
        float cos = 1f - random.nextFloat() * (1f - min);
        float sin = (float) Math.sqrt(Math.max(0f, 1f - cos * cos));
        float around = random.nextFloat() * MathUtils.PI2;
        // two axes across the direction
        boolean steep = Math.abs(y) > 0.99f;
        float ax = steep ? 0f : z;
        float ay = steep ? z : 0f;
        float az = steep ? -y : -x;
        float al = Vector3.len(ax, ay, az);
        ax /= al;
        ay /= al;
        az /= al;
        float bx = y * az - z * ay;
        float by = z * ax - x * az;
        float bz = x * ay - y * ax;
        float c = MathUtils.cos(around) * sin;
        float s = MathUtils.sin(around) * sin;
        float speed = between(e.minSpeed, e.maxSpeed);
        layer.velocity[i * 3] = (x * cos + ax * c + bx * s) * speed;
        layer.velocity[i * 3 + 1] = (y * cos + ay * c + by * s) * speed;
        layer.velocity[i * 3 + 2] = (z * cos + az * c + bz * s) * speed;
    }

    private float between(float min, float max) {
        return min == max ? min : min + random.nextFloat() * (max - min);
    }

    /** The middle of a box: half its depth in front of the camera. */
    private float center(Vector3 box, int axis) {
        return middle(eye, forward, box, axis);
    }

    private static float middle(Vector3 eye, Vector3 forward, Vector3 box, int axis) {
        float ahead = box.z * 0.5f;
        return axis == 0 ? eye.x + forward.x * ahead : axis == 1 ? eye.y + forward.y * ahead
                : eye.z + forward.z * ahead;
    }

    /** Whether the box moved by more than half of itself since the last frame. */
    private boolean jumped(Vector3 box) {
        return Math.abs(center(box, 0) - middle(eyeBefore, forwardBefore, box, 0)) > box.x * 0.5f
                || Math.abs(center(box, 1) - middle(eyeBefore, forwardBefore, box, 1)) > box.y * 0.5f
                || Math.abs(center(box, 2) - middle(eyeBefore, forwardBefore, box, 2)) > box.z * 0.5f;
    }

    /** {@code at}, or the same place seen from the other side when it is out of the box. */
    private static float into(float at, float center, float size) {
        float d = at - center;
        float half = size * 0.5f;
        if (d >= -half && d <= half) {
            return at;
        }
        return at - size * (float) Math.floor(d / size + 0.5f);
    }

    @Override
    public void clear() {
        for (int i = layers.size - 1; i >= 0; i--) {
            Layer layer = layers.get(i);
            layer.count = 0;
            if (!layer.environment && !layer.fresh) {
                layers.removeIndex(i);
            }
        }
        count = 0;
        running = false;
    }

    private int groupOf(String texture, boolean additive) {
        for (int g = 0; g < groupTextures.size; g++) {
            if (groupAdditive[g] == additive && Objects.equals(groupTextures.get(g), texture)) {
                return g;
            }
        }
        int g = groupTextures.size;
        groupTextures.add(texture);
        if (g >= groupAdditive.length) {
            groupAdditive = Arrays.copyOf(groupAdditive, g * 2);
            groupCount = Arrays.copyOf(groupCount, g * 2);
            groupStart = Arrays.copyOf(groupStart, g * 2);
            groupCursor = Arrays.copyOf(groupCursor, g * 2);
        }
        groupAdditive[g] = additive;
        return g;
    }

    /** Particles now, with those that are coming and going. */
    @Override
    public int count() {
        return count;
    }

    @Override
    public int capacity() {
        return CAPACITY;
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
        Arrays.fill(groupCount, 0, groups, 0);
        for (int i = 0; i < layers.size; i++) {
            Layer layer = layers.get(i);
            if (layer.count > 0) {
                groupCount[layer.group] += layer.count;
            }
        }
        int start = 0;
        for (int g = 0; g < groups; g++) {
            groupStart[g] = start;
            groupCursor[g] = start;
            start += groupCount[g];
        }
        quads.look(camera);
        for (int i = 0; i < layers.size; i++) {
            if (layers.get(i).count > 0) {
                write(out, layers.get(i), camera);
            }
        }
        return start;
    }

    private void write(float[] out, Layer layer, Camera camera) {
        ParticleEffect e = layer.effect;
        float cx = center(layer.box, 0);
        float cy = center(layer.box, 1);
        float cz = center(layer.box, 2);
        float sideX = 2f / layer.box.x;
        float sideY = 2f / layer.box.y;
        float sideZ = 2f / layer.box.z;
        float windX = wind.now.x * e.windShare;
        float windY = wind.now.y * e.windShare;
        float windZ = wind.now.z * e.windShare;
        float toX = camera.direction.x;
        float toY = camera.direction.y;
        float toZ = camera.direction.z;
        float from = camera.position.dot(camera.direction);
        float[] at = layer.position;
        float[] velocity = layer.velocity;
        float[] life = layer.life;
        float fadeIn = e.fadeIn;
        float floor = e.floor;
        float size = 0.5f * e.startSize;
        float sizeChange = 0.5f * e.endSize - size;
        float widest = 1.5f * Math.max(e.startSize, e.endSize);   // half of it, at any angle
        float drawnOut = 0.5f * e.stretch;
        Color start = e.startColor;
        float red = e.endColor.r - start.r;
        float green = e.endColor.g - start.g;
        float blue = e.endColor.b - start.b;
        float solid = e.endColor.a - start.a;
        int quad = groupCursor[layer.group];
        for (int i = 0; i < layer.count; i++, quad++) {
            int p = i * 3;
            float x = at[p];
            float y = at[p + 1];
            float z = at[p + 2];
            float depth = x * toX + y * toY + z * toZ - from;
            float alpha = layer.shown[i];
            float vx = velocity[p] + windX;
            float vy = velocity[p + 1] + windY;
            float vz = velocity[p + 2] + windZ;
            float reach = widest + drawnOut * (Math.abs(vx) + Math.abs(vy) + Math.abs(vz));
            if (depth <= EYE_NEAR || y < floor || alpha <= 0f || !quads.seen(x, y, z, depth, reach)) {
                QuadWriter.none(out, quad);
                continue;
            }
            float t = Math.min(1f, life[i * 2] / life[i * 2 + 1]);
            alpha *= side((x - cx) * sideX) * side((y - cy) * sideY) * side((z - cz) * sideZ);
            if (depth < EYE_FAR) {
                alpha *= (depth - EYE_NEAR) / (EYE_FAR - EYE_NEAR);
            }
            if (t < fadeIn) {
                alpha *= t / fadeIn;
            }
            if (alpha <= 0f) {
                QuadWriter.none(out, quad);
                continue;
            }
            quads.write(out, quad, x, y, z, vx, vy, vz, e.stretch, size + sizeChange * t, layer.turn[i * 2], start.r + red * t, start.g + green * t,
                    start.b + blue * t, (start.a + solid * t) * alpha);
        }
        groupCursor[layer.group] = quad;
    }

    /** How strongly one is drawn at {@code d} from the box's middle, which is 0, to its side, which is 1. */
    private static float side(float d) {
        return MathUtils.clamp((1f - Math.abs(d)) / SIDE, 0f, 1f);
    }

    // ---- for tests ----

    /** Calls {@code out} with each particle of an effect. */
    void each(String effect, Visitor out) {
        for (Layer layer : layers) {
            for (int i = 0; layer.name.equals(effect) && i < layer.count; i++) {
                out.visit(i, layer.position[i * 3], layer.position[i * 3 + 1], layer.position[i * 3 + 2],
                        layer.shown[i]);
            }
        }
    }

    interface Visitor {
        void visit(int i, float x, float y, float z, float shown);
    }

    void setSeed(long seed) {
        random.setSeed(seed);
    }
}
