package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.utils.JsonValue;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A way over a terrain (F3-115): a line of points with a width. The ground is level across it, eased at its sides, and
 * has a layer painted. The ground without the paths is kept, and what they change is worked out from it each time, so
 * a path that is moved leaves nothing behind.
 *
 * @param layer its name
 * @param width metres that are level
 * @param ease metres at each side until the ground is as it was
 * @param points x and z of each, in metres from the terrain's middle
 */
record TerrainPath(String layer, float width, float ease, List<float[]> points) {

    static final String KEY = "paths";
    private static final String LAYER = "layer";

    static List<TerrainPath> of(JsonValue settings) {
        List<TerrainPath> out = new ArrayList<>();
        JsonValue all = settings.get(KEY);
        for (JsonValue v = all == null ? null : all.child; v != null; v = v.next) {
            List<float[]> points = new ArrayList<>();
            JsonValue its = v.get("points");
            for (JsonValue p = its == null ? null : its.child; p != null; p = p.next) {
                points.add(new float[] {p.getFloat(0), p.getFloat(1)});
            }
            float width = v.getFloat("width", 3f);
            out.add(new TerrainPath(v.getString(LAYER, ""), width, v.getFloat("ease", 2f), points));
        }
        return out;
    }

    static JsonValue with(JsonValue settings, List<TerrainPath> paths) {
        JsonValue out = PrefabDocument.copy(settings);
        out.remove(KEY);
        if (!paths.isEmpty()) {
            JsonValue all = new JsonValue(JsonValue.ValueType.array);
            paths.forEach(path -> all.addChild(path.json()));
            out.addChild(KEY, all);
        }
        return out;
    }

    private JsonValue json() {
        JsonValue out = new JsonValue(JsonValue.ValueType.object);
        out.addChild(LAYER, new JsonValue(layer));
        out.addChild("width", new JsonValue(width));
        out.addChild("ease", new JsonValue(ease));
        JsonValue its = new JsonValue(JsonValue.ValueType.array);
        for (float[] p : points) {
            its.addChild(place(p[0], p[1]));
        }
        out.addChild("points", its);
        return out;
    }

    /** Two numbers, to the centimetre. */
    static JsonValue place(float x, float z) {
        JsonValue out = new JsonValue(JsonValue.ValueType.array);
        out.addChild(new JsonValue(Math.round(x * 100f) / 100f));
        out.addChild(new JsonValue(Math.round(z * 100f) / 100f));
        return out;
    }

    TerrainPath withPoints(List<float[]> points) {
        return new TerrainPath(layer, width, ease, List.copyOf(points));
    }

    /**
     * The line through its points, bent smoothly.
     *
     * @param step metres between two places of it, about
     * @return x and z of each, in turn
     */
    float[] line(float step) {
        float[] out = new float[256];
        int count = 0;
        for (int i = 0; i + 1 < points.size(); i++) {
            float[] a = points.get(Math.max(0, i - 1));
            float[] b = points.get(i);
            float[] c = points.get(i + 1);
            float[] d = points.get(Math.min(points.size() - 1, i + 2));
            int parts = Math.max(1, (int) Math.ceil(Math.hypot(c[0] - b[0], c[1] - b[1]) / step));
            for (int k = i == 0 ? 0 : 1; k <= parts; k++) {
                float t = (float) k / parts;
                if (count + 2 > out.length) {
                    out = Arrays.copyOf(out, out.length * 2);
                }
                out[count++] = bent(a[0], b[0], c[0], d[0], t);
                out[count++] = bent(a[1], b[1], c[1], d[1], t);
            }
        }
        return Arrays.copyOf(out, count);
    }

    /** Catmull-Rom. */
    private static float bent(float a, float b, float c, float d, float t) {
        return 0.5f * (2f * b + (c - a) * t + (2f * a - 5f * b + 4f * c - d) * t * t
                + (3f * b - a - 3f * c + d) * t * t * t);
    }

    /** The ground with the paths of its settings laid over it; itself if it has none. */
    static TerrainState over(TerrainState ground) {
        TerrainState out = ground;
        for (TerrainPath path : of(ground.settings)) {
            if (path.points.size() > 1) {
                out = path.lay(out);
            }
        }
        return out == ground ? ground : out.over(ground);
    }

    private TerrainState lay(TerrainState ground) {
        float s = ground.spacing;
        float[] line = line(s * 0.5f);
        int count = line.length / 2;
        float[] ys = new float[count];
        float reach = width / 2f + ease;
        int x0 = ground.cellsX;
        int z0 = ground.cellsZ;
        int x1 = 0;
        int z1 = 0;
        for (int i = 0; i < count; i++) {
            line[i * 2] += ground.sizeX() / 2f;
            line[i * 2 + 1] += ground.sizeZ() / 2f;
            ys[i] = ground.ground(line[i * 2], line[i * 2 + 1]);
            x0 = Math.min(x0, (int) Math.floor((line[i * 2] - reach) / s));
            z0 = Math.min(z0, (int) Math.floor((line[i * 2 + 1] - reach) / s));
            x1 = Math.max(x1, (int) Math.ceil((line[i * 2] + reach) / s));
            z1 = Math.max(z1, (int) Math.ceil((line[i * 2 + 1] + reach) / s));
        }
        x0 = Math.max(0, x0);
        z0 = Math.max(0, z0);
        x1 = Math.min(ground.cellsX, x1);
        z1 = Math.min(ground.cellsZ, z1);
        if (x0 > x1 || z0 > z1) {
            return ground;
        }
        int round = Math.max(1, Math.round(Math.max(4f, width) / (s * 0.5f) / 2f));   // no bump of the ground stays
        ys = even(even(ys, round), round);
        int across = x1 - x0 + 1;
        float[] near = new float[across * (z1 - z0 + 1)];
        float[] y = new float[near.length];
        Arrays.fill(near, Float.MAX_VALUE);
        for (int i = 0; i < count; i++) {
            float px = line[i * 2];
            float pz = line[i * 2 + 1];
            int ax = Math.max(x0, (int) Math.ceil((px - reach) / s));
            int az = Math.max(z0, (int) Math.ceil((pz - reach) / s));
            int bx = Math.min(x1, (int) Math.floor((px + reach) / s));
            int bz = Math.min(z1, (int) Math.floor((pz + reach) / s));
            for (int iz = az; iz <= bz; iz++) {
                for (int ix = ax; ix <= bx; ix++) {
                    float dx = ix * s - px;
                    float dz = iz * s - pz;
                    float d = dx * dx + dz * dz;
                    int at = (iz - z0) * across + ix - x0;
                    if (d < near[at]) {
                        near[at] = d;
                        y[at] = ys[i];
                    }
                }
            }
        }
        return paint(ground, x0, z0, across, near, y, reach);
    }

    private TerrainState paint(TerrainState ground, int x0, int z0, int across, float[] near, float[] y, float reach) {
        float s = ground.spacing;
        int number = layers(ground.settings).indexOf(layer);
        TerrainState.Painter out = ground.paint();
        float[] w = new float[4];
        for (int i = 0; i < near.length; i++) {
            float d = (float) Math.sqrt(near[i]);
            if (d >= reach) {
                continue;
            }
            int x = x0 + i % across;
            int z = z0 + i / across;
            float h = ground.height(x, z);
            out.height(x, z, h + (y[i] - h) * HeightBrush.edge(d / reach, Math.min(0.999f, width / 2f / reach)));
            float rough = d + Bumps.at(x * s / 1.7f, z * s / 1.7f, 5, 2) * Math.min(0.6f, width * 0.15f);
            float k = 1f - Math.max(0f, Math.min(1f, (rough - width / 2f + s * 0.4f) / (s * 0.9f)));
            if (number >= 0 && k > 0f) {
                for (int l = 0; l < 4; l++) {
                    w[l] = ground.weight(x, z, l) * (1f - k) + (l == number ? 255f * k : 0f);
                }
                out.weights(x, z, w);
            }
        }
        return out.done();
    }

    private static float[] even(float[] ys, int round) {
        double[] sums = new double[ys.length + 1];
        for (int i = 0; i < ys.length; i++) {
            sums[i + 1] = sums[i] + ys[i];
        }
        float[] out = new float[ys.length];
        for (int i = 0; i < ys.length; i++) {
            int by = Math.min(round, Math.min(i, ys.length - 1 - i));   // the ends stay as high as the ground
            out[i] = (float) ((sums[i + by + 1] - sums[i - by]) / (2 * by + 1));
        }
        return out;
    }

    /** The names of a terrain's layers. */
    static List<String> layers(JsonValue settings) {
        List<String> out = new ArrayList<>();
        JsonValue all = settings.get("layers");
        for (JsonValue v = all == null ? null : all.child; v != null; v = v.next) {
            out.add(v.getString("name", "layer " + (out.size() + 1)));
        }
        return out;
    }
}
