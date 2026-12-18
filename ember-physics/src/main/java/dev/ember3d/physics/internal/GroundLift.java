package dev.ember3d.physics.internal;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives height fields an inside (F3-076). The library's height field is a surface: a body pushed under it, for
 * example by a heap of props falling on it, keeps falling. After each step, an awake moving body whose centre lies
 * under a height field by at most {@link #DEPTH} is put back on top of it, and its downward speed is taken away.
 * Height fields that are turned are left out: ground is laid flat.
 */
final class GroundLift {

    /** How far under the surface a body is still brought back up, in metres. */
    static final float DEPTH = 1f;
    /** Lifted this far above the surface, so it does not start the next step touching it. */
    private static final float CLEAR = 0.005f;

    /** One height field, in world numbers. */
    private static final class Field {
        final int index;
        final float x0;
        final float y0;
        final float z0;
        final float cellX;
        final float cellZ;
        final float scaleY;
        final int n;
        final float[] heights;

        Field(int index, float x0, float y0, float z0, float cellX, float cellZ, float scaleY, int n, float[] h) {
            this.index = index;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.cellX = cellX;
            this.cellZ = cellZ;
            this.scaleY = scaleY;
            this.n = n;
            this.heights = h;
        }

        /** The surface's height at (x, z), or NaN outside. */
        float heightAt(float x, float z) {
            float gx = (x - x0) / cellX;
            float gz = (z - z0) / cellZ;
            if (!(gx >= 0f && gz >= 0f && gx <= n - 1 && gz <= n - 1)) {
                return Float.NaN;
            }
            int i = Math.min((int) gx, n - 2);
            int j = Math.min((int) gz, n - 2);
            float fx = gx - i;
            float fz = gz - j;
            float h00 = heights[j * n + i];
            float h10 = heights[j * n + i + 1];
            float h01 = heights[(j + 1) * n + i];
            float h11 = heights[(j + 1) * n + i + 1];
            float h = (1f - fx) * (1f - fz) * h00 + fx * (1f - fz) * h10 + (1f - fx) * fz * h01 + fx * fz * h11;
            return y0 + h * scaleY;
        }
    }

    private final List<Field> fields = new ArrayList<>();

    boolean isEmpty() {
        return fields.isEmpty();
    }

    /** Notes a height field made at (x, y, z), not turned; keeps a copy of its heights. */
    void add(int index, ShapeData data, float x, float y, float z, boolean turned) {
        if (turned) {
            return;
        }
        fields.add(new Field(index, x + data.offsetX, y + data.offsetY, z + data.offsetZ, data.a, data.c, data.b,
                data.samples, data.heights.clone()));
    }

    void remove(int index) {
        for (int i = fields.size() - 1; i >= 0; i--) {
            if (fields.get(i).index == index) {
                fields.remove(i);
            }
        }
    }

    /** The highest surface under (x, z) that lies above {@code y - DEPTH}... and above y; NaN if none. */
    float surfaceAbove(float x, float y, float z) {
        float best = Float.NaN;
        for (int i = 0; i < fields.size(); i++) {
            float h = fields.get(i).heightAt(x, z);
            if (h > y && h - y <= DEPTH && !(h <= best)) {
                best = h;
            }
        }
        return best;
    }

    static float clear() {
        return CLEAR;
    }
}
