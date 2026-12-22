package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.util.Arrays;
import java.util.List;

/** What there is at a place for plants (F3-116): ground, water, paths and buildings. Metres from the corner. */
final class PlantGround {

    private static final float REACH = 40f;

    private final TerrainState ground;
    private final List<String> layers;
    private final int steep;
    private final float steepFrom;
    private final float[] toWater;   // null without water
    private final float[] toPath;    // from its edge, up to REACH; null without paths
    private final List<float[]> buildings;

    /**
     * @param ground with its paths
     * @param buildings the smallest x and z and the largest of each
     */
    PlantGround(TerrainState ground, LayerRules.Wet wet, List<float[]> buildings) {
        this.ground = ground;
        this.buildings = buildings;
        layers = TerrainPath.layers(ground.settings);
        JsonValue s = ground.settings.get("steep");
        steep = s == null ? -1 : layers.indexOf(s.getString("layer", ""));
        steepFrom = s == null ? 90f : (s.getFloat("from", 35f) + s.getFloat("to", 45f)) / 2f;
        JsonValue waters = ground.settings.get("waters");
        toWater = waters == null || waters.child == null ? null : LayerRules.distances(ground, wet);
        List<TerrainPath> paths = TerrainPath.of(ground.settings);
        toPath = paths.isEmpty() ? null : new float[(ground.cellsX + 1) * (ground.cellsZ + 1)];
        if (toPath != null) {
            Arrays.fill(toPath, REACH);
            paths.forEach(this::measure);
        }
    }

    private void measure(TerrainPath path) {
        float s = ground.spacing;
        float reach = REACH + path.width() / 2f;
        float[] line = path.line(Math.max(1f, path.width() / 3f));
        for (int i = 0; i < line.length; i += 2) {
            float px = line[i] + ground.sizeX() / 2f;
            float pz = line[i + 1] + ground.sizeZ() / 2f;
            int x0 = Math.max(0, (int) Math.ceil((px - reach) / s));
            int z0 = Math.max(0, (int) Math.ceil((pz - reach) / s));
            int x1 = Math.min(ground.cellsX, (int) Math.floor((px + reach) / s));
            int z1 = Math.min(ground.cellsZ, (int) Math.floor((pz + reach) / s));
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    float dx = x * s - px;
                    float dz = z * s - pz;
                    float d = (float) Math.sqrt(dx * dx + dz * dz) - path.width() / 2f;
                    int at = z * (ground.cellsX + 1) + x;
                    toPath[at] = Math.min(toPath[at], d);
                }
            }
        }
    }

    /** Between the samples. */
    private float at(float[] of, float x, float z) {
        float fx = Math.max(0f, Math.min(ground.cellsX - 0.001f, x / ground.spacing));
        float fz = Math.max(0f, Math.min(ground.cellsZ - 0.001f, z / ground.spacing));
        int i = (int) fz * (ground.cellsX + 1) + (int) fx;
        float tx = fx - (int) fx;
        float tz = fz - (int) fz;
        int down = i + ground.cellsX + 1;
        return (of[i] * (1f - tx) + of[i + 1] * tx) * (1f - tz) + (of[down] * (1f - tx) + of[down + 1] * tx) * tz;
    }

    /** The name of the layer that is seen most. */
    private String layer(float x, float z, float slope) {
        if (steep >= 0 && slope > steepFrom) {
            return layers.get(steep);
        }
        int sx = Math.round(x / ground.spacing);
        int sz = Math.round(z / ground.spacing);
        int best = 0;
        for (int i = 1; i < layers.size(); i++) {
            best = ground.weight(sx, sz, i) > ground.weight(sx, sz, best) ? i : best;
        }
        return layers.get(best);
    }

    /**
     * Whether a rule lets something stand at a place.
     *
     * @param radius of what stands there
     * @param seed another for each kind, for its patches
     */
    boolean fits(PlantRule rule, float x, float z, float radius, int seed) {
        if (x < 0f || z < 0f || x > ground.sizeX() || z > ground.sizeZ()
                || ground.hole(Math.round(x / ground.spacing), Math.round(z / ground.spacing))) {
            return false;
        }
        float h = ground.ground(x, z);
        float slope = ground.slope(x, z);
        if (h < rule.low() || h > rule.high() || slope < rule.flat() || slope > rule.steep()
                || !rule.layers().isEmpty() && !rule.layers().contains(layer(x, z, slope))) {
            return false;
        }
        if (toWater == null ? rule.waterTo() < PlantRule.FAR && !rule.anywhere() : !waterFits(rule, x, z, radius)) {
            return false;
        }
        if (toPath != null && !rule.anywhere() && at(toPath, x, z) < Math.max(0.01f, rule.paths()) + radius) {
            return false;
        }
        if (rule.patches() > 0f
                && Bumps.at(x / 14f, z / 14f, seed, 2) < -0.5f + rule.patches()) {
            return false;
        }
        return rule.anywhere() || !inBuilding(x, z, radius);
    }

    private boolean waterFits(PlantRule rule, float x, float z, float radius) {
        float d = at(toWater, x, z);
        return (rule.anywhere() || d > radius) && d >= rule.waterFrom() && d <= rule.waterTo();
    }

    private boolean inBuilding(float x, float z, float radius) {
        for (float[] b : buildings) {
            if (x > b[0] - radius && z > b[1] - radius && x < b[2] + radius && z < b[3] + radius) {
                return true;
            }
        }
        return false;
    }
}
