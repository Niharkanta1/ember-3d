package dev.ember3d.spike.s306;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import org.lwjgl.system.MemoryUtil;

/** Which lamps reach which block of the view; made on the CPU each frame. */
final class Blocks {

    static final int X = 16;
    static final int Y = 9;
    static final int Z = 24;
    static final float FIRST = 1f;

    final IntBuffer blocks = MemoryUtil.memAllocInt(X * Y * Z * 2);
    final ShortBuffer lists = MemoryUtil.memAllocShort(1024 * 128);
    final float scale;
    final float offset;
    int listed;
    int fullest;
    private final float[] slices = new float[Z + 1];
    private final float tanX;
    private final float tanY;
    private final long[] bits = new long[X * Y * Z * 4];
    private final Vector3 p = new Vector3();

    Blocks(float near, float far, float tanX, float tanY) {
        this.tanX = tanX;
        this.tanY = tanY;
        scale = (float) (Z / Math.log(far / FIRST));
        offset = (float) (-Math.log(FIRST) * scale);
        slices[0] = near;
        for (int i = 1; i <= Z; i++) {
            slices[i] = FIRST * (float) Math.pow(far / FIRST, (double) i / Z);
        }
    }

    void fill(float[] lamps, int count, Matrix4 view) {
        java.util.Arrays.fill(bits, 0L);
        for (int i = 0; i < count; i++) {
            int k = i * 12;
            float r = lamps[k + 3];
            p.set(lamps[k], lamps[k + 1], lamps[k + 2]);
            if (lamps[k + 7] > 0.71f) {                               // a ball round the cone is smaller
                r = r / (2f * lamps[k + 7]);
                p.add(lamps[k + 8] * r, lamps[k + 9] * r, lamps[k + 10] * r);
            }
            p.mul(view);
            float z = -p.z;
            for (int s = 0; s < Z; s++) {
                float a = slices[s] * 0.999f;
                float b = slices[s + 1] * 1.001f;
                if (z + r < a || z - r > b) {
                    continue;
                }
                float dz = outside(z, a, b);
                float left = r * r - dz * dz;
                for (int y = 0; y < Y; y++) {
                    float dy = outside(p.y, side(y, Y, tanY, a, b, true), side(y + 1, Y, tanY, a, b, false));
                    if (dy * dy > left) {
                        continue;
                    }
                    for (int x = 0; x < X; x++) {
                        float dx = outside(p.x, side(x, X, tanX, a, b, true), side(x + 1, X, tanX, a, b, false));
                        if (dx * dx + dy * dy <= left) {
                            bits[((s * Y + y) * X + x) * 4 + (i >> 6)] |= 1L << (i & 63);
                        }
                    }
                }
            }
        }
        listed = 0;
        fullest = 0;
        for (int b = 0; b < X * Y * Z; b++) {
            int from = listed;
            for (int w = 0; w < 4; w++) {
                for (long left = bits[b * 4 + w]; left != 0L; left &= left - 1) {
                    if (listed < lists.capacity()) {
                        lists.put(listed++, (short) (w * 64 + Long.numberOfTrailingZeros(left)));
                    }
                }
            }
            blocks.put(b * 2, from).put(b * 2 + 1, listed - from);
            fullest = Math.max(fullest, listed - from);
        }
    }

    private static float outside(float v, float low, float high) {
        return v < low ? low - v : v > high ? v - high : 0f;
    }

    /** Where the border of a block lies at the end of its slice where it reaches farthest. */
    private static float side(int i, int n, float tan, float a, float b, boolean low) {
        float f = (2f * i / n - 1f) * tan;
        return low ? Math.min(f * a, f * b) : Math.max(f * a, f * b);
    }
}
