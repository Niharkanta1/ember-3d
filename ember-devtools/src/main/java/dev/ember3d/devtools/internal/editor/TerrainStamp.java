package dev.ember3d.devtools.internal.editor;

/**
 * A shape that is put into the ground with one click (F3-114): one made by a formula, or a picture's. The same settings
 * give the same ground.
 *
 * @param size metres across
 * @param height metres of its highest place; below 0 turns it upside down
 * @param turn degrees
 * @param rough 0 to 1
 * @param picture for {@link Kind#PICTURE}, else null
 */
record TerrainStamp(Kind kind, float size, float height, float turn, int seed, float rough, Join join,
        HeightPicture picture) {

    enum Kind { MOUNTAIN, HILL, RIDGE, CRATER, VALLEY, PLATEAU, PICTURE }

    /** How it goes together with the ground: added, or whichever is higher, or lower. */
    enum Join { ADD, HIGHER, LOWER }

    /** Its height from about -1 to 1. @param u across, -1 to 1 @param v along */
    float shape(float u, float v) {
        float r = (float) Math.sqrt(u * u + v * v);
        if (kind == Kind.PICTURE) {
            return Math.abs(u) > 1f || Math.abs(v) > 1f ? 0f : picture.at((u + 1f) / 2f, (v + 1f) / 2f);
        }
        if (r >= 1f) {
            return 0f;
        }
        float ease = (1f - r * r) * (1f - r * r);
        float bumps = rough * Bumps.at(u * 4f, v * 4f, seed, 4);
        return switch (kind) {
            case MOUNTAIN -> {
                float cone = (float) Math.pow(1f - r, 1.25);
                float crest = Bumps.crests(u * 2.2f + 5f, v * 2.2f, seed, 5);
                yield cone * (1f - rough * 0.75f + rough * crest) + bumps * 0.15f * ease;
            }
            case HILL -> ease * (1f + bumps * 0.5f);
            case RIDGE -> {
                float bend = rough * 0.35f * Bumps.at(v * 1.5f, 0.5f, seed + 3, 2);
                float side = Math.max(0f, 1f - Math.abs(u + bend) * 2.6f);
                float along = 1f - v * v;
                yield side * along * along * (1f + bumps * 0.6f);
            }
            case CRATER -> {
                float rim = r < 0.62f ? r / 0.62f : (1f - r) / 0.38f;
                float up = rim * rim * (3f - 2f * rim);
                yield (r < 0.62f ? up * 1.5f - 0.5f : up) + bumps * 0.25f * ease;
            }
            case VALLEY -> {
                float bend = rough * 0.4f * Bumps.at(v * 1.5f, 0.5f, seed + 3, 2);
                float side = Math.max(0f, 1f - (u + bend) * (u + bend) * 4f);
                float along = 1f - v * v;
                yield -side * side * Math.min(1f, along * 1.6f) * (1f + bumps * 0.3f);
            }
            case PLATEAU -> {
                float edge = r + rough * 0.18f * Bumps.at(u * 3f, v * 3f, seed + 5, 3);
                yield HeightBrush.edge(edge, 0.7f) + bumps * 0.06f * ease;
            }
            default -> 0f;
        };
    }

    /** The ground with it, at a sample; {@code base} is the ground in its middle. */
    float on(float ground, float base, float dx, float dz) {
        double a = Math.toRadians(turn);
        float c = (float) Math.cos(a);
        float s = (float) Math.sin(a);
        float half = size / 2f;
        float u = (dx * c - dz * s) / half;
        float v = (dx * s + dz * c) / half;
        if (Math.abs(u) > 1f || Math.abs(v) > 1f) {
            return ground;
        }
        float h = shape(u, v) * height;
        return switch (join) {
            case ADD -> ground + h;
            case HIGHER -> h == 0f ? ground : Math.max(ground, base + h);
            case LOWER -> h == 0f ? ground : Math.min(ground, base + h);
        };
    }

    /** Puts it into the ground, in metres from the terrain's corner. */
    TerrainState apply(TerrainState state, float x, float z) {
        TerrainState.Painter out = state.paint();
        float base = state.ground(x, z);
        float reach = size / 2f * 1.4143f;
        float s = state.spacing;
        for (int iz = Math.max(0, (int) Math.ceil((z - reach) / s)); iz <= Math.min(state.cellsZ,
                (int) Math.floor((z + reach) / s)); iz++) {
            for (int ix = Math.max(0, (int) Math.ceil((x - reach) / s)); ix <= Math.min(state.cellsX,
                    (int) Math.floor((x + reach) / s)); ix++) {
                out.height(ix, iz, on(state.height(ix, iz), base, ix * s - x, iz * s - z));
            }
        }
        return out.done();
    }
}
