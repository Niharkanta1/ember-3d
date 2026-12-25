package dev.ember3d.tools.assets;

/**
 * Pictures in blocks of 4 x 4 points, as graphics cards read them (F3-160). For BC7 only its mode 6 is written: one line
 * through the block's colours, with 16 steps. That is the simplest of its eight modes, and good for surfaces; a block with
 * two strong colours of its own loses some of them. BC5 keeps two values, each on 8 steps of its own.
 */
final class TextureBlocks {

    private static final int[] STEPS = {0, 4, 9, 13, 17, 21, 26, 30, 34, 38, 43, 47, 51, 55, 60, 64};

    private TextureBlocks() {
    }

    /** Adds bits to a block from the lowest up. */
    private static final class Bits {
        final byte[] out;
        final int start;
        int at;

        Bits(byte[] out, int start) {
            this.out = out;
            this.start = start;
        }

        void add(int value, int count) {
            for (int i = 0; i < count; i++, at++) {
                out[start + (at >> 3)] |= (byte) ((value >> i & 1) << (at & 7));
            }
        }
    }

    /** @param p 16 points of red, green, blue and alpha, 0 to 255 */
    static void bc7(float[] p, byte[] out, int start) {
        float[] middle = new float[4];
        for (int i = 0; i < 64; i++) {
            middle[i & 3] += p[i] / 16f;
        }
        float[] axis = axis(p, middle);
        float low = 0f;
        float high = 0f;
        for (int i = 0; i < 16; i++) {
            float t = 0f;
            for (int c = 0; c < 4; c++) {
                t += (p[i * 4 + c] - middle[c]) * axis[c];
            }
            low = Math.min(low, t);
            high = Math.max(high, t);
        }
        float[] a = new float[4];
        float[] b = new float[4];
        for (int c = 0; c < 4; c++) {
            a[c] = middle[c] + axis[c] * low;
            b[c] = middle[c] + axis[c] * high;
        }
        int[] best = null;
        int[] steps = new int[16];
        float least = Float.MAX_VALUE;
        for (int round = 0; round < 3; round++) {
            int[] ends = new int[10];
            end(a, ends, 0);
            end(b, ends, 5);
            int[] each = new int[16];
            float error = choose(p, ends, each);
            if (error >= least) {
                break;
            }
            least = error;
            best = ends;
            steps = each;
            if (error == 0f || !fit(p, each, a, b)) {
                break;
            }
        }
        if (steps[0] >= 8) {   // the first step has only three bits
            int[] turned = new int[10];
            System.arraycopy(best, 5, turned, 0, 5);
            System.arraycopy(best, 0, turned, 5, 5);
            best = turned;
            for (int i = 0; i < 16; i++) {
                steps[i] = 15 - steps[i];
            }
        }
        Bits bits = new Bits(out, start);
        bits.add(1 << 6, 7);
        for (int c = 0; c < 4; c++) {
            bits.add(best[c], 7);
            bits.add(best[5 + c], 7);
        }
        bits.add(best[4], 1);
        bits.add(best[9], 1);
        for (int i = 0; i < 16; i++) {
            bits.add(steps[i], i == 0 ? 3 : 4);
        }
    }

    /** The direction in which the colours differ most. */
    private static float[] axis(float[] p, float[] middle) {
        float[] cov = new float[16];
        for (int i = 0; i < 16; i++) {
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 4; c++) {
                    cov[r * 4 + c] += (p[i * 4 + r] - middle[r]) * (p[i * 4 + c] - middle[c]);
                }
            }
        }
        int widest = 0;
        for (int c = 1; c < 4; c++) {
            widest = cov[c * 5] > cov[widest * 5] ? c : widest;
        }
        float[] v = {cov[widest * 4], cov[widest * 4 + 1], cov[widest * 4 + 2], cov[widest * 4 + 3]};
        for (int round = 0; round < 8; round++) {
            float[] w = new float[4];
            float most = 0f;
            for (int r = 0; r < 4; r++) {
                for (int c = 0; c < 4; c++) {
                    w[r] += cov[r * 4 + c] * v[c];
                }
                most = Math.max(most, Math.abs(w[r]));
            }
            if (most < 1e-6f) {
                break;
            }
            for (int c = 0; c < 4; c++) {
                v[c] = w[c] / most;
            }
        }
        float length = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2] + v[3] * v[3]);
        for (int c = 0; c < 4; c++) {
            v[c] = length < 1e-6f ? 0f : v[c] / length;
        }
        return v;
    }

    /** Writes four values of 7 bits and the lowest bit that they share, whichever is nearer. */
    private static void end(float[] color, int[] ends, int at) {
        float least = Float.MAX_VALUE;
        for (int low = 1; low >= 0; low--) {   // 1 first: it can say 255, for what is not transparent
            float error = 0f;
            int[] q = new int[4];
            for (int c = 0; c < 4; c++) {
                float v = Math.max(0f, Math.min(255f, color[c]));
                q[c] = Math.max(0, Math.min(127, Math.round((v - low) / 2f)));
                float d = q[c] * 2 + low - v;
                error += d * d;
            }
            if (color[3] >= 254.5f && low == 0) {
                break;
            }
            if (error < least) {
                least = error;
                System.arraycopy(q, 0, ends, at, 4);
                ends[at + 4] = low;
            }
        }
    }

    private static float choose(float[] p, int[] ends, int[] steps) {
        float[] table = new float[64];
        for (int s = 0; s < 16; s++) {
            for (int c = 0; c < 4; c++) {
                int a = ends[c] * 2 + ends[4];
                int b = ends[5 + c] * 2 + ends[9];
                table[s * 4 + c] = (64 - STEPS[s]) * a + STEPS[s] * b + 32 >> 6;
            }
        }
        float all = 0f;
        for (int i = 0; i < 16; i++) {
            float least = Float.MAX_VALUE;
            for (int s = 0; s < 16; s++) {
                float error = 0f;
                for (int c = 0; c < 4; c++) {
                    float d = table[s * 4 + c] - p[i * 4 + c];
                    error += d * d;
                }
                if (error < least) {
                    least = error;
                    steps[i] = s;
                }
            }
            all += least;
        }
        return all;
    }

    /** The ends that fit best to the steps chosen; false when all points have the same step. */
    private static boolean fit(float[] p, int[] steps, float[] a, float[] b) {
        float aa = 0f;
        float ab = 0f;
        float bb = 0f;
        float[] pa = new float[4];
        float[] pb = new float[4];
        for (int i = 0; i < 16; i++) {
            float t = STEPS[steps[i]] / 64f;
            aa += (1f - t) * (1f - t);
            ab += (1f - t) * t;
            bb += t * t;
            for (int c = 0; c < 4; c++) {
                pa[c] += (1f - t) * p[i * 4 + c];
                pb[c] += t * p[i * 4 + c];
            }
        }
        float det = aa * bb - ab * ab;
        if (Math.abs(det) < 1e-4f) {
            return false;
        }
        for (int c = 0; c < 4; c++) {
            a[c] = (pa[c] * bb - pb[c] * ab) / det;
            b[c] = (pb[c] * aa - pa[c] * ab) / det;
        }
        return true;
    }

    /** Red and green of 16 points. */
    static void bc5(float[] p, byte[] out, int start) {
        bc4(p, 0, out, start);
        bc4(p, 1, out, start + 8);
    }

    private static void bc4(float[] p, int channel, byte[] out, int start) {
        float low = 255f;
        float high = 0f;
        for (int i = 0; i < 16; i++) {
            low = Math.min(low, p[i * 4 + channel]);
            high = Math.max(high, p[i * 4 + channel]);
        }
        int a = Math.round(high);
        int b = Math.round(low);
        Bits bits = new Bits(out, start);
        bits.add(a, 8);
        bits.add(b, 8);
        for (int i = 0; i < 16; i++) {
            int step = a == b ? 0 : Math.round((a - p[i * 4 + channel]) * 7f / (a - b));
            step = Math.max(0, Math.min(7, step));
            bits.add(a == b || step == 0 ? 0 : step == 7 ? 1 : step + 1, 3);
        }
    }

    /** The points of a block of BC7's mode 6, for checks. */
    static float[] readBc7(byte[] in, int start) {
        int[] at = {7};
        int[] ends = new int[10];
        for (int c = 0; c < 4; c++) {
            ends[c] = read(in, start, at, 7);
            ends[5 + c] = read(in, start, at, 7);
        }
        ends[4] = read(in, start, at, 1);
        ends[9] = read(in, start, at, 1);
        float[] out = new float[64];
        for (int i = 0; i < 16; i++) {
            int s = STEPS[read(in, start, at, i == 0 ? 3 : 4)];
            for (int c = 0; c < 4; c++) {
                out[i * 4 + c] = (64 - s) * (ends[c] * 2 + ends[4]) + s * (ends[5 + c] * 2 + ends[9]) + 32 >> 6;
            }
        }
        return out;
    }

    /** The points of a block of BC5 in red and green, for checks. */
    static float[] readBc5(byte[] in, int start) {
        float[] out = new float[64];
        for (int channel = 0; channel < 2; channel++) {
            int[] at = {channel * 64};
            float a = read(in, start, at, 8);
            float b = read(in, start, at, 8);
            for (int i = 0; i < 16; i++) {
                int code = read(in, start, at, 3);
                out[i * 4 + channel] = code == 0 ? a : code == 1 ? b : ((8 - code) * a + (code - 1) * b) / 7f;
            }
        }
        return out;
    }

    private static int read(byte[] in, int start, int[] at, int count) {
        int out = 0;
        for (int i = 0; i < count; i++, at[0]++) {
            out |= (in[start + (at[0] >> 3)] >> (at[0] & 7) & 1) << i;
        }
        return out;
    }
}
