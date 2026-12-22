package dev.ember3d.devtools.internal.editor;

import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Rain that carries ground downhill (F3-114): each drop takes ground where it runs fast and leaves it where it slows,
 * so that slopes get gullies and valleys fill. What is taken somewhere is left somewhere: the ground keeps its volume.
 * It runs on a thread of its own; the same settings give the same ground.
 */
final class Erosion {

    /** Samples of ground for one drop in a round. */
    private static final int PER_DROP = 6;
    private static final int STEPS = 48;
    private static final int REACH = 2;
    private static final int ACROSS = 2 * REACH + 1;
    /** How much of what a drop takes comes from each sample round it. */
    private static final float[] ROUND = round();

    private final float[] h;
    private final int width;
    private final int depth;
    private final float spacing;
    private final int x0;
    private final int z0;
    private final int x1;
    private final int z1;
    private final int drops;
    private final float strength;
    private final long seed;
    private final TerrainState state;
    private volatile float progress;

    /**
     * @param x the middle of the place it rains on, in metres from the terrain's corner
     * @param radius of it; infinite for all of the terrain
     * @param rounds how long it rains
     * @param strength 0 to 1
     */
    Erosion(TerrainState state, float x, float z, float radius, int rounds, float strength, long seed) {
        this.state = state;
        this.spacing = state.spacing;
        this.strength = strength;
        this.seed = seed;
        width = state.cellsX + 1;
        depth = state.cellsZ + 1;
        x0 = Math.max(0, (int) Math.floor((x - radius) / spacing));
        z0 = Math.max(0, (int) Math.floor((z - radius) / spacing));
        x1 = (int) Math.min(state.cellsX, Math.ceil((x + radius) / spacing));
        z1 = (int) Math.min(state.cellsZ, Math.ceil((z + radius) / spacing));
        h = new float[width * depth];
        for (int i = 0; i < h.length; i++) {
            h[i] = state.height(i % width, i / width);
        }
        drops = Math.max(1, (int) ((long) Math.max(1, x1 - x0) * Math.max(1, z1 - z0) / PER_DROP * rounds));
    }

    /** 0 to 1. */
    float progress() {
        return progress;
    }

    /** The heights as they are, for tests. */
    float[] heights() {
        return h;
    }

    /** Lets it rain. @param stopped asked now and then @return the ground after it, or null when it was stopped */
    TerrainState run(BooleanSupplier stopped) {
        Random random = new Random(seed);
        for (int i = 0; i < drops; i++) {
            if ((i & 255) == 0) {
                progress = (float) i / drops;
                if (stopped.getAsBoolean()) {
                    return null;
                }
            }
            drop(x0 + random.nextFloat() * (x1 - x0), z0 + random.nextFloat() * (z1 - z0));
        }
        TerrainState.Painter out = state.paint();
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                out.height(x, z, h[z * width + x]);
            }
        }
        progress = 1f;
        return out.done();
    }

    /** All in samples; heights are counted in samples' distances too, so that spacing makes no other shapes. */
    private void drop(float x, float z) {
        float dx = 0f;
        float dz = 0f;
        float speed = 1f;
        float water = 1f;
        float carried = 0f;   // metres on one sample
        int ix = Math.min(x1 - 1, (int) x);
        int iz = Math.min(z1 - 1, (int) z);
        if (ix < x0 || iz < z0) {
            return;
        }
        for (int step = 0; step < STEPS; step++) {
            float fx = x - ix;
            float fz = z - iz;
            int i = iz * width + ix;
            float a = h[i];
            float b = h[i + 1];
            float c = h[i + width];
            float d = h[i + width + 1];
            float gx = ((b - a) * (1f - fz) + (d - c) * fz) / spacing;
            float gz = ((c - a) * (1f - fx) + (d - b) * fx) / spacing;
            float here = (a * (1f - fx) + b * fx) * (1f - fz) + (c * (1f - fx) + d * fx) * fz;
            dx = dx * 0.1f - gx * 0.9f;
            dz = dz * 0.1f - gz * 0.9f;
            float length = (float) Math.sqrt(dx * dx + dz * dz);
            if (length < 1e-5f) {
                break;
            }
            dx /= length;
            dz /= length;
            float nx = x + dx;
            float nz = z + dz;
            int jx = (int) Math.floor(nx);
            int jz = (int) Math.floor(nz);
            if (jx < x0 || jz < z0 || jx >= x1 || jz >= z1) {
                break;   // it leaves what it carries at the edge
            }
            int j = jz * width + jx;
            float tx = nx - jx;
            float tz = nz - jz;
            float there = (h[j] * (1f - tx) + h[j + 1] * tx) * (1f - tz)
                    + (h[j + width] * (1f - tx) + h[j + width + 1] * tx) * tz;
            float fall = here - there;
            float room = Math.max(fall / spacing, 0.01f) * speed * water * 4f * strength * spacing;
            if (fall < 0f) {   // uphill: fills the hollow behind it as far as it can
                float left = Math.min(-fall, carried);
                leave(i, fx, fz, left);
                carried -= left;
            } else if (carried > room) {
                float left = (carried - room) * 0.3f;
                leave(i, fx, fz, left);
                carried -= left;
            } else {
                carried += take(ix, iz, Math.min((room - carried) * 0.3f, fall));
            }
            speed = (float) Math.sqrt(Math.max(0f, speed * speed + fall / spacing * 4f));
            water *= 0.97f;
            x = nx;
            z = nz;
            ix = jx;
            iz = jz;
        }
        leave(iz * width + ix, x - ix, z - iz, carried);
    }

    private void leave(int i, float fx, float fz, float metres) {
        h[i] += metres * (1f - fx) * (1f - fz);
        h[i + 1] += metres * fx * (1f - fz);
        h[i + width] += metres * (1f - fx) * fz;
        h[i + width + 1] += metres * fx * fz;
    }

    /** Takes ground from the samples round a cell, so that gullies are no scratches; what was taken. */
    private float take(int ix, int iz, float metres) {
        if (metres <= 0f) {
            return 0f;
        }
        float left = 0f;   // the part of the brush that is outside
        boolean inside = ix - REACH >= x0 && iz - REACH >= z0 && ix + REACH <= x1 && iz + REACH <= z1;
        for (int k = 0; k < ROUND.length; k++) {
            int x = ix + k % ACROSS - REACH;
            int z = iz + k / ACROSS - REACH;
            if (inside || x >= x0 && z >= z0 && x <= x1 && z <= z1) {
                h[z * width + x] -= metres * ROUND[k];
            } else {
                left += ROUND[k];
            }
        }
        return metres * (1f - left);
    }

    private static float[] round() {
        float[] out = new float[ACROSS * ACROSS];
        float sum = 0f;
        for (int k = 0; k < out.length; k++) {
            int ox = k % ACROSS - REACH;
            int oz = k / ACROSS - REACH;
            out[k] = Math.max(0f, REACH + 0.5f - (float) Math.sqrt(ox * ox + oz * oz));
            sum += out[k];
        }
        for (int k = 0; k < out.length; k++) {
            out[k] /= sum;
        }
        return out;
    }
}
