package dev.ember3d.particles.internal;

import com.badlogic.gdx.graphics.Color;
import java.util.List;

/** A value, or several side by side, over a particle's life (F3-120): read from a table of 32 steps. */
final class Curve {

    static final int STEPS = 32;

    final float[] table;
    private final int width;

    private Curve(int width) {
        this.width = width;
        table = new float[(STEPS + 1) * width];
    }

    /** A value that stays. */
    static Curve of(float value) {
        Curve out = new Curve(1);
        java.util.Arrays.fill(out.table, value);
        return out;
    }

    /** Straight lines between points; each point is its time from 0 to 1 and its values. */
    static Curve of(List<float[]> points) {
        int width = points.get(0).length - 1;
        Curve out = new Curve(width);
        for (int i = 0; i <= STEPS; i++) {
            float t = (float) i / STEPS;
            int k = 0;
            while (k < points.size() - 1 && points.get(k + 1)[0] < t) {
                k++;
            }
            float[] a = points.get(k);
            float[] b = points.get(Math.min(k + 1, points.size() - 1));
            float part = b[0] > a[0] ? Math.max(0f, Math.min(1f, (t - a[0]) / (b[0] - a[0]))) : 0f;
            for (int w = 0; w < width; w++) {
                out.table[i * width + w] = a[w + 1] + (b[w + 1] - a[w + 1]) * part;
            }
        }
        return out;
    }

    static Curve of(Color start, Color end) {
        return of(List.of(new float[] {0f, start.r, start.g, start.b, start.a},
                new float[] {1f, end.r, end.g, end.b, end.a}));
    }

    /** Multiplies one of the values with another curve. */
    void times(int which, Curve other) {
        for (int i = 0; i <= STEPS; i++) {
            table[i * width + which] *= other.table[i];
        }
    }

    float at(float t) {
        return at(t, 0);
    }

    float at(float t, int which) {
        float x = t * STEPS;
        int i = Math.max(0, Math.min(STEPS - 1, (int) x));
        float a = table[i * width + which];
        return a + (table[(i + 1) * width + which] - a) * (x - i);
    }

    float highest() {
        float out = 0f;
        for (float v : table) {
            out = Math.max(out, v);
        }
        return out;
    }
}
