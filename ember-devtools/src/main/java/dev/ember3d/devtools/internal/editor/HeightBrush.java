package dev.ember3d.devtools.internal.editor;

/**
 * What the sculpting brushes do to heights (F3-114). Places and sizes are metres from the terrain's corner. No window,
 * and the same heights for the same calls.
 *
 * @param radius half its size
 * @param hard 0 to 1: how much of it works in full, before it eases to its edge
 */
record HeightBrush(float radius, float hard, boolean square) {

    interface Sample {
        /** @param w 0 to 1, how much the brush works there */
        void at(int x, int z, float w);
    }

    /** How much it works at a distance from its middle. */
    float weight(float dx, float dz) {
        float d = square ? Math.max(Math.abs(dx), Math.abs(dz)) : (float) Math.sqrt(dx * dx + dz * dz);
        return edge(d / radius, hard);
    }

    static float edge(float part, float hard) {
        if (part >= 1f) {
            return 0f;
        }
        if (part <= hard) {
            return 1f;
        }
        float t = (1f - part) / (1f - hard);
        return t * t * (3f - 2f * t);
    }

    /** Every sample it reaches. */
    void each(TerrainState size, float x, float z, Sample sample) {
        float s = size.spacing;
        int x0 = Math.max(0, (int) Math.ceil((x - radius) / s));
        int z0 = Math.max(0, (int) Math.ceil((z - radius) / s));
        int x1 = Math.min(size.cellsX, (int) Math.floor((x + radius) / s));
        int z1 = Math.min(size.cellsZ, (int) Math.floor((z + radius) / s));
        for (int iz = z0; iz <= z1; iz++) {
            for (int ix = x0; ix <= x1; ix++) {
                float w = weight(ix * s - x, iz * s - z);
                if (w > 0f) {
                    sample.at(ix, iz, w);
                }
            }
        }
    }

    /** Adds metres in its middle; below 0 lowers. */
    void raise(HeightField field, float x, float z, float metres) {
        each(field.start, x, z, (ix, iz, w) -> field.set(ix, iz, field.get(ix, iz) + metres * w));
    }

    /** Adds bumps of up to so many metres, as wide as a part of the brush. They lie still under it. */
    void roughen(HeightField field, float x, float z, float metres, int seed) {
        float wide = Math.max(field.start.spacing * 3f, radius / 3f);
        float s = field.start.spacing;
        each(field.start, x, z, (ix, iz, w) -> field.set(ix, iz, field.get(ix, iz)
                + metres * w * Bumps.at(ix * s / wide, iz * s / wide, seed, 3)));
    }

    /** Brings heights nearer to the mean of those round them. @param part 0 to 1 */
    void smooth(HeightField field, float x, float z, float part) {
        float s = field.start.spacing;
        int x0 = (int) Math.floor((x - radius) / s) - 1;
        int z0 = (int) Math.floor((z - radius) / s) - 1;
        int side = (int) Math.ceil(2f * radius / s) + 4;
        float[] was = new float[side * side];
        for (int i = 0; i < was.length; i++) {
            was[i] = field.get(x0 + i % side, z0 + i / side);
        }
        each(field.start, x, z, (ix, iz, w) -> {
            int i = (iz - z0) * side + ix - x0;
            float mean = (was[i - 1] + was[i + 1] + was[i - side] + was[i + side]) / 6f
                    + (was[i - side - 1] + was[i - side + 1] + was[i + side - 1] + was[i + side + 1]) / 12f;
            field.set(ix, iz, was[i] + (mean - was[i]) * w * part);
        });
    }

    /** Brings heights nearer to one. @param part 0 to 1 */
    void level(HeightField field, float x, float z, float height, float part) {
        each(field.start, x, z, (ix, iz, w) -> {
            float h = field.get(ix, iz);
            field.set(ix, iz, h + (height - h) * w * part);
        });
    }

    /** An even way from one place to another, as wide as the brush, each end as high as given. */
    void ramp(HeightField field, float ax, float az, float ay, float bx, float bz, float by) {
        TerrainState size = field.start;
        float s = size.spacing;
        float dx = bx - ax;
        float dz = bz - az;
        float length2 = Math.max(1e-6f, dx * dx + dz * dz);
        int x0 = Math.max(0, (int) Math.ceil((Math.min(ax, bx) - radius) / s));
        int z0 = Math.max(0, (int) Math.ceil((Math.min(az, bz) - radius) / s));
        int x1 = Math.min(size.cellsX, (int) Math.floor((Math.max(ax, bx) + radius) / s));
        int z1 = Math.min(size.cellsZ, (int) Math.floor((Math.max(az, bz) + radius) / s));
        for (int iz = z0; iz <= z1; iz++) {
            for (int ix = x0; ix <= x1; ix++) {
                float px = ix * s - ax;
                float pz = iz * s - az;
                float t = Math.max(0f, Math.min(1f, (px * dx + pz * dz) / length2));
                float ox = px - dx * t;
                float oz = pz - dz * t;
                float w = edge((float) Math.sqrt(ox * ox + oz * oz) / radius, hard);
                if (w > 0f) {
                    float h = field.get(ix, iz);
                    field.set(ix, iz, h + (ay + (by - ay) * t - h) * w);
                }
            }
        }
    }

    /** Takes samples out, or puts them back. */
    TerrainState hole(TerrainState state, float x, float z, boolean open) {
        TerrainState.Painter out = state.paint();
        each(state, x, z, (ix, iz, w) -> out.hole(ix, iz, open));
        return out.done();
    }
}
