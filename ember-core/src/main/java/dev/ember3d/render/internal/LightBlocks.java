package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import java.util.Arrays;

/**
 * Which lamps reach which part of a view (F3-156, ADR3-015): what the camera sees is cut into 16 x 9 x 24 blocks, thin
 * ones near the camera and thick ones far away, and each has a list. Without OpenGL; {@link LampLists} hands it to the
 * shaders, and {@code ember/lamps.glsl} finds a point's block as {@link #block} does. Allocates nothing per frame.
 */
final class LightBlocks {

    static final int X = 16;
    static final int Y = 9;
    static final int Z = 24;
    static final int COUNT = X * Y * Z;
    /** Lamps in a view: what fits in a byte. */
    static final int MOST = 256;
    /** Entries in all lists together. */
    static final int ENTRIES = 131_072;
    /** Numbers for a lamp: place and range, colour and its shadow's place, the cone's direction and its offset, and its
     * light in fog. */
    static final int FLOATS = 16;
    /** Where a block's list starts is in this many bits; how long it is comes above them. */
    static final int START_BITS = 18;
    private static final int WORDS = MOST / 64;
    /** Blocks reach a little over their borders, as the shader's numbers are not exact. */
    private static final float LITTLE = 0.001f;

    /** The lamps of the view, {@link #FLOATS} each. */
    final float[] lamps = new float[MOST * FLOATS];
    /** The lamps in the view that are in the lists. */
    int count;
    /** How many more there were in the view: the weakest. */
    int dropped;
    /** Each block's list: its start, and its length above {@link #START_BITS}. */
    final int[] blocks = new int[COUNT];
    /** The lists, one after the other: four lamps in each number, the first in its lowest byte. */
    final int[] entries = new int[ENTRIES / 4];
    int entryCount;
    /** The length of the longest list. */
    int fullest;
    /** Turns a point of the world into: across and up on the picture, the way to it, and the divisor. */
    final Matrix4 view = new Matrix4();
    /** Slices for each time the way grows by e. */
    float slices;

    // What was offered for the view: a ball around each lamp's light, and how much it matters.
    private float[] offered = new float[64 * FLOATS];
    private float[] balls = new float[64 * 4];
    private float[] scores = new float[64];
    private int[] order = new int[64];
    private float[] sorted = new float[64];
    private int offers;

    private final long[] bits = new long[COUNT * WORDS];
    private final float[] ends = new float[Z + 1];
    private boolean perspective;
    private float wide;
    private float high;
    private Camera camera;
    private final Vector3 p = new Vector3();

    /** Starts a view; lamps follow by {@link #offer}, then {@link #finish}. */
    void begin(Camera camera) {
        this.camera = camera;
        offers = 0;
        float[] m = camera.projection.val;
        perspective = m[Matrix4.M32] != 0f;
        wide = 1f / m[Matrix4.M00];
        high = 1f / m[Matrix4.M11];
        float far = Math.max(camera.far, 2f);
        slices = Z / (float) Math.log(far);
        ends[0] = 0f;
        for (int i = 1; i <= Z; i++) {
            ends[i] = (float) Math.pow(far, (double) i / Z);
        }
        view.set(camera.combined);
        float[] to = view.val;
        float[] v = camera.view.val;
        to[Matrix4.M20] = -v[Matrix4.M20];
        to[Matrix4.M21] = -v[Matrix4.M21];
        to[Matrix4.M22] = -v[Matrix4.M22];
        to[Matrix4.M23] = -v[Matrix4.M23];
    }

    /**
     * A lamp of the world: left out where the view does not see its light.
     *
     * @param shadow the place of its shadow, or -1
     * @param way a spot light's direction, or null
     * @param scale of the cone's edge, {@code offset} beside it: the light is {@code cos * scale + offset}, squared
     * @param fog how much of its light fog shows (F3-166)
     */
    void offer(Vector3 at, float range, float r, float g, float b, float shadow, Vector3 way, float scale,
            float offset, float fog) {
        float light = Math.max(r, Math.max(g, b));
        if (!(light > 0f)) {
            return;
        }
        float radius = range;
        p.set(at);
        if (way != null) {
            float cos = -offset / scale;
            if (cos > 0.71f) {   // the ball round a narrow cone is smaller than the lamp's
                radius = range / (2f * cos);
                p.mulAdd(way, radius);
            }
        }
        if (!camera.frustum.sphereInFrustum(p, radius)) {
            return;
        }
        if (offers == scores.length) {
            offered = Arrays.copyOf(offered, offered.length * 2);
            balls = Arrays.copyOf(balls, balls.length * 2);
            scores = Arrays.copyOf(scores, offers * 2);
            order = new int[offers * 2];
            sorted = new float[offers * 2];
        }
        int k = offers * FLOATS;
        offered[k] = at.x;
        offered[k + 1] = at.y;
        offered[k + 2] = at.z;
        offered[k + 3] = range;
        offered[k + 4] = r;
        offered[k + 5] = g;
        offered[k + 6] = b;
        offered[k + 7] = shadow;
        offered[k + 8] = way == null ? 0f : way.x * scale;
        offered[k + 9] = way == null ? 0f : way.y * scale;
        offered[k + 10] = way == null ? 0f : way.z * scale;
        offered[k + 11] = way == null ? 1f : offset;
        offered[k + 12] = fog;
        scores[offers] = ShadowPlaces.score(light, 1f, range, at.dst(camera.position));
        p.mul(camera.view);
        balls[offers * 4] = p.x;
        balls[offers * 4 + 1] = p.y;
        balls[offers * 4 + 2] = -p.z;
        balls[offers * 4 + 3] = radius;
        offers++;
    }

    /** Makes the lists of what was offered, with {@code most} lamps in them at most. */
    void finish(int most) {
        most = Math.max(0, Math.min(most, MOST));
        int n = 0;
        if (offers <= most) {
            for (int i = 0; i < offers; i++) {
                order[n++] = i;
            }
        } else if (most > 0) {
            System.arraycopy(scores, 0, sorted, 0, offers);
            Arrays.sort(sorted, 0, offers);
            float least = sorted[offers - most];
            for (int i = 0; i < offers; i++) {
                if (scores[i] > least) {
                    order[n++] = i;
                }
            }
            for (int i = 0; i < offers && n < most; i++) {
                if (scores[i] == least) {
                    order[n++] = i;
                }
            }
        }
        Arrays.fill(bits, 0L);
        int marked = 0;
        int in = 0;
        while (in < n) {
            int added = mark(order[in], in, ENTRIES - marked);
            if (added < 0) {
                break;
            }
            marked += added;
            in++;
        }
        if (in < n) {   // too many entries: once more, the strongest first
            strongestFirst(n);
            Arrays.fill(bits, 0L);
            marked = 0;
            in = 0;
            while (in < n) {
                int added = mark(order[in], in, ENTRIES - marked);
                if (added < 0) {
                    break;
                }
                marked += added;
                in++;
            }
        }
        count = in;
        dropped = offers - in;
        for (int i = 0; i < count; i++) {
            System.arraycopy(offered, order[i] * FLOATS, lamps, i * FLOATS, FLOATS);
        }
        lists();
    }

    /** Which of the first 32 lamps reach a block, a bit for each. */
    int mask(int block) {
        return (int) bits[block * WORDS];
    }

    private void strongestFirst(int n) {
        for (int i = 1; i < n; i++) {
            int lamp = order[i];
            int k = i;
            while (k > 0 && scores[order[k - 1]] < scores[lamp]) {
                order[k] = order[k - 1];
                k--;
            }
            order[k] = lamp;
        }
    }

    /** Puts a lamp into the blocks it reaches; returns how many, or -1 (and none) when they are more than {@code room}. */
    private int mark(int offer, int lamp, int room) {
        float x0 = balls[offer * 4];
        float y0 = balls[offer * 4 + 1];
        float z0 = balls[offer * 4 + 2];
        float r = balls[offer * 4 + 3] * (1f + LITTLE);
        int word = lamp >> 6;
        long bit = 1L << (lamp & 63);
        int added = 0;
        for (int s = 0; s < Z; s++) {
            float a = ends[s] * (1f - LITTLE);
            float b = ends[s + 1] * (1f + LITTLE);
            float dz = outside(z0, a, b);
            if (dz >= r) {
                continue;
            }
            float left = r * r - dz * dz;
            for (int y = 0; y < Y; y++) {
                float dy = outside(y0, side(y, Y, high, a, b, true), side(y + 1, Y, high, a, b, false));
                float across = left - dy * dy;
                if (across < 0f) {
                    continue;
                }
                int row = (s * Y + y) * X;
                for (int x = 0; x < X; x++) {
                    float dx = outside(x0, side(x, X, wide, a, b, true), side(x + 1, X, wide, a, b, false));
                    if (dx * dx <= across) {
                        bits[(row + x) * WORDS + word] |= bit;
                        added++;
                    }
                }
            }
        }
        if (added > room) {
            for (int i = word; i < bits.length; i += WORDS) {
                bits[i] &= ~bit;
            }
            return -1;
        }
        return added;
    }

    private void lists() {
        int n = 0;
        int number = 0;
        fullest = 0;
        for (int b = 0; b < COUNT; b++) {
            int from = n;
            for (int w = 0; w < WORDS; w++) {
                for (long left = bits[b * WORDS + w]; left != 0L; left &= left - 1) {
                    number |= w * 64 + Long.numberOfTrailingZeros(left) << (n & 3) * 8;
                    if ((n & 3) == 3) {
                        entries[n >> 2] = number;
                        number = 0;
                    }
                    n++;
                }
            }
            blocks[b] = from | n - from << START_BITS;
            fullest = Math.max(fullest, n - from);
        }
        if ((n & 3) != 0) {
            entries[n >> 2] = number;
        }
        entryCount = n;
    }

    private static float outside(float v, float low, float high) {
        return v < low ? low - v : v > high ? v - high : 0f;
    }

    /** Where the border of a block lies at the end of its slice where it reaches farthest. */
    private float side(int i, int n, float half, float a, float b, boolean low) {
        float f = (2f * i / n - 1f) * half;
        f += (low ? -LITTLE : LITTLE) * half;
        if (!perspective) {
            return f;
        }
        return low ? Math.min(f * a, f * b) : Math.max(f * a, f * b);
    }

    /** The block of a point of the world, as the shader finds it. */
    int block(float x, float y, float z) {
        float[] m = view.val;
        float w = m[Matrix4.M30] * x + m[Matrix4.M31] * y + m[Matrix4.M32] * z + m[Matrix4.M33];
        float across = (m[Matrix4.M00] * x + m[Matrix4.M01] * y + m[Matrix4.M02] * z + m[Matrix4.M03]) / w;
        float up = (m[Matrix4.M10] * x + m[Matrix4.M11] * y + m[Matrix4.M12] * z + m[Matrix4.M13]) / w;
        float way = m[Matrix4.M20] * x + m[Matrix4.M21] * y + m[Matrix4.M22] * z + m[Matrix4.M23];
        int column = Math.max(0, Math.min(X - 1, (int) ((across * 0.5f + 0.5f) * X)));
        int row = Math.max(0, Math.min(Y - 1, (int) ((up * 0.5f + 0.5f) * Y)));
        int slice = Math.max(0, Math.min(Z - 1, (int) (Math.log(Math.max(way, 0.001f)) * slices)));
        return (slice * Y + row) * X + column;
    }

    /** The lamp at a place of a block's list, or -1 past its end. */
    int lamp(int block, int at) {
        if (at >= blocks[block] >>> START_BITS) {
            return -1;
        }
        int entry = (blocks[block] & (1 << START_BITS) - 1) + at;
        return entries[entry >> 2] >>> (entry & 3) * 8 & 255;
    }
}
