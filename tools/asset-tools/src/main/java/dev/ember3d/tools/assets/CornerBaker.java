package dev.ember3d.tools.assets;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * Bakes the dark corners of a model into it (F3-167): for each vertex, how much of the light from all around reaches it
 * past the model's own triangles. It goes into the alpha of the vertex colours of solid materials, which nothing else
 * reads there, and {@code extras.ember.corners} of the material says so; without {@code RenderFeature.DARK_CORNERS} the
 * model looks as before. Corners are only as fine as the model's vertices.
 *
 * <p>Left alone are parts that move with bones, materials one can see through, those with an occlusion picture of
 * their own, and those whose vertex colours have an alpha already.
 */
public final class CornerBaker {

    private static final int RAYS = 64;
    /** What is farther away than this, in metres, darkens nothing; in small models a third of their size. */
    private static final float REACH = 1f;
    private static final int GLB = 0x46546C67;
    private static final int JSON_CHUNK = 0x4E4F534A;
    private static final int DATA_CHUNK = 0x004E4942;

    private CornerBaker() {
    }

    /**
     * Bakes the models of a game's manifest, or one of them; meshes for collisions are left out.
     *
     * @param id the only one, or empty for all
     * @return a line for each
     */
    static List<String> bakeAll(Path assets, String id) throws IOException {
        List<String> out = new ArrayList<>();
        JsonValue all = new JsonReader().parse(Files.readString(assets.resolve(ManifestTool.MANIFEST))).get("assets");
        for (JsonValue e = all == null ? null : all.child; e != null; e = e.next) {
            String path = e.getString("path", "");
            if (!e.getString("type", "").equals("model") || !id.isEmpty() && !id.equals(e.getString("id", ""))
                    || id.isEmpty() && path.contains("_collision.")) {
                continue;
            }
            int count = bake(assets.resolve(path));
            out.add((count > 0 ? "baked    " : "left     ") + e.getString("id", "") + (count > 0 ? "  " + count
                    + " vertices" : ""));
        }
        if (out.isEmpty()) {
            throw new IOException("There is no model" + (id.isEmpty() ? "" : " " + id) + " in the manifest");
        }
        return out;
    }

    /**
     * Writes the corners into a {@code .gltf} or {@code .glb}; one that has them already gets them anew.
     *
     * @return how many vertices were baked; 0 leaves the file as it is
     */
    public static int bake(Path file) throws IOException {
        GltfFile model = GltfFile.read(file);
        byte[] all = Files.readAllBytes(file);
        ByteBuffer data = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        boolean glb = all.length >= 20 && data.getInt(0) == GLB;
        JsonValue root = new JsonReader().parse(glb ? new String(all, 20, data.getInt(12), StandardCharsets.UTF_8)
                : new String(all, StandardCharsets.UTF_8));
        byte[] old = new byte[0];
        if (glb) {
            int at = 20 + data.getInt(12);
            if (at + 8 <= all.length) {
                old = Arrays.copyOfRange(all, at + 8, at + 8 + data.getInt(at));
            }
        }
        Set<Integer> materials = solid(model, root);
        List<GltfFile.Part> parts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (GltfFile.Part p : model.parts) {   // a mesh that several nodes show is baked where the first has it
            if (materials.contains(p.material()) && p.normals() != null && seen.add(p.mesh() + " " + p.primitive())) {
                parts.add(p);
            }
        }
        if (parts.isEmpty()) {
            return 0;
        }
        float[] bounds = model.bounds();
        float size = Math.max(bounds[3] - bounds[0], Math.max(bounds[4] - bounds[1], bounds[5] - bounds[2]));
        Triangles triangles = new Triangles(model.parts);
        java.io.ByteArrayOutputStream added = new java.io.ByteArrayOutputStream();
        while ((old.length + added.size()) % 4 != 0) {
            added.write(0);
        }
        int start = glb ? old.length + added.size() : 0;
        int buffer = glb ? 0 : list(root, "buffers").size;
        int count = 0;
        for (GltfFile.Part p : parts) {
            float[] open = open(p, triangles, Math.min(REACH, size / 3f));
            JsonValue primitive = root.get("meshes").get(p.mesh()).get("primitives").get(p.primitive());
            JsonValue view = object();
            view.addChild("buffer", new JsonValue(buffer));
            view.addChild("byteOffset", new JsonValue(start + (glb ? added.size() - (start - old.length) : added.size())));
            view.addChild("byteLength", new JsonValue(open.length * 16));
            JsonValue accessor = object();
            accessor.addChild("bufferView", new JsonValue(list(root, "bufferViews").size));
            accessor.addChild("componentType", new JsonValue(5126));
            accessor.addChild("count", new JsonValue(open.length));
            accessor.addChild("type", new JsonValue("VEC4"));
            ByteBuffer out = ByteBuffer.allocate(open.length * 16).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < open.length; i++) {
                for (int k = 0; k < 3; k++) {
                    out.putFloat(p.colours() == null ? 1f : p.colours()[i * 3 + k]);
                }
                out.putFloat(open[i]);
            }
            added.writeBytes(out.array());
            JsonValue attributes = primitive.get("attributes");
            attributes.remove("COLOR_0");
            attributes.addChild("COLOR_0", new JsonValue(list(root, "accessors").size));
            list(root, "bufferViews").addChild(view);
            list(root, "accessors").addChild(accessor);
            count += open.length;
        }
        for (int m : materials) {
            mark(root.get("materials").get(m), m);
        }
        byte[] more = added.toByteArray();
        if (glb) {
            if (list(root, "buffers").size == 0) {
                list(root, "buffers").addChild(object());
            }
            set(root.get("buffers").get(0), "byteLength", new JsonValue(old.length + more.length));
            Files.write(file, glb(Json.write(root), old, more));
        } else {
            JsonValue b = object();
            b.addChild("byteLength", new JsonValue(more.length));
            b.addChild("uri", new JsonValue("data:application/octet-stream;base64,"
                    + Base64.getEncoder().encodeToString(more)));
            list(root, "buffers").addChild(b);
            Files.writeString(file, Json.write(root) + "\n");
        }
        return count;
    }

    /** The materials whose alpha is free on every part that has them, and that some part has which does not bend. */
    private static Set<Integer> solid(GltfFile model, JsonValue root) {
        Set<Integer> out = new HashSet<>();
        JsonValue all = root.get("materials");
        for (int i = 0; all != null && i < all.size; i++) {
            JsonValue m = all.get(i);
            JsonValue extras = m.get("extras");
            JsonValue ember = extras == null ? null : extras.get("ember");
            boolean before = ember != null && ember.isObject() && ember.getBoolean("corners", false);
            boolean free = m.getString("alphaMode", "OPAQUE").equals("OPAQUE") && !m.has("occlusionTexture")
                    && (before || model.freeAlpha(i));
            if (free && model.partsOf(i).noneMatch(GltfFile.Part::skinned)) {
                out.add(i);
            }
        }
        return out;
    }

    private static void mark(JsonValue material, int index) {
        if (!material.has("name")) {
            material.addChild("name", new JsonValue("material " + index));   // the engine finds its extras by the name
        }
        JsonValue extras = material.get("extras");
        if (extras == null || !extras.isObject()) {
            set(material, "extras", object());
            extras = material.get("extras");
        }
        if (extras.get("ember") == null || !extras.get("ember").isObject()) {
            set(extras, "ember", object());
        }
        set(extras.get("ember"), "corners", new JsonValue(true));
    }

    private static JsonValue object() {
        return new JsonValue(JsonValue.ValueType.object);
    }

    private static void set(JsonValue in, String name, JsonValue value) {
        in.remove(name);
        in.addChild(name, value);
    }

    private static JsonValue list(JsonValue root, String name) {
        if (!root.has(name)) {
            root.addChild(name, new JsonValue(JsonValue.ValueType.array));
        }
        return root.get(name);
    }

    private static byte[] glb(String json, byte[] old, byte[] more) {
        byte[] text = json.getBytes(StandardCharsets.UTF_8);
        int textSize = (text.length + 3) / 4 * 4;
        int dataSize = (old.length + more.length + 3) / 4 * 4;
        ByteBuffer out = ByteBuffer.allocate(28 + textSize + dataSize).order(ByteOrder.LITTLE_ENDIAN);
        out.putInt(GLB).putInt(2).putInt(out.capacity()).putInt(textSize).putInt(JSON_CHUNK).put(text);
        while (out.position() < 20 + textSize) {
            out.put((byte) ' ');
        }
        out.putInt(dataSize).putInt(DATA_CHUNK).put(old).put(more);
        return out.array();
    }

    /** How much of the light from all around reaches each vertex, 0 to 1. */
    private static float[] open(GltfFile.Part p, Triangles triangles, float reach) {
        int count = p.positions().length / 3;
        // Each looks from a little inside of its triangles, as many lie right in the wall that hides them.
        float[] inside = new float[count * 3];
        int[] used = new int[count];
        int[] indices = p.indices();
        float[] at = p.positions();
        for (int t = 0; t + 2 < indices.length; t += 3) {
            for (int k = 0; k < 3; k++) {
                int v = indices[t + k];
                used[v]++;
                for (int axis = 0; axis < 3; axis++) {
                    inside[v * 3 + axis] += (at[indices[t] * 3 + axis] + at[indices[t + 1] * 3 + axis]
                            + at[indices[t + 2] * 3 + axis]) / 3f;
                }
            }
        }
        float[] out = new float[count];
        IntStream.range(0, count).parallel().forEach(v -> {
            if (used[v] == 0) {
                out[v] = 1f;
                return;
            }
            Vector3 n = new Vector3(p.normals()[v * 3], p.normals()[v * 3 + 1], p.normals()[v * 3 + 2]).nor();
            Vector3 from = new Vector3(inside[v * 3], inside[v * 3 + 1], inside[v * 3 + 2]).scl(1f / used[v])
                    .sub(at[v * 3], at[v * 3 + 1], at[v * 3 + 2]);
            from.mulAdd(n, -from.dot(n));   // beside the surface, not into a round one
            from.limit(reach * 0.1f).scl(0.2f).add(at[v * 3], at[v * 3 + 1], at[v * 3 + 2]).mulAdd(n, reach * 0.002f);
            Vector3 side = new Vector3(Math.abs(n.y) < 0.9f ? Vector3.Y : Vector3.X).crs(n).nor();
            Vector3 up = new Vector3(n).crs(side);
            Vector3 way = new Vector3();
            float hidden = 0f;
            for (int i = 0; i < RAYS; i++) {   // evenly by how much light comes from there
                float r = (float) Math.sqrt((i + 0.5f) / RAYS);
                double turn = i * 2.399963229728653;
                way.set(n).scl((float) Math.sqrt(1f - r * r)).mulAdd(side, r * (float) Math.cos(turn))
                        .mulAdd(up, r * (float) Math.sin(turn));
                hidden += 1f - triangles.nearest(from, way, reach) / reach;
            }
            out[v] = 1f - hidden / RAYS;
        });
        return out;
    }

    /** All triangles in a tree of boxes, to be asked by several threads. */
    private static final class Triangles {
        private static final int LEAF = 6;
        private final float[] corners;   // nine for each triangle, in the order of the tree
        private final float[] boxes;     // six for each node: lowest, highest
        private final int[] first;       // the first triangle of a leaf, or -1 - the second child; the first comes next
        private final int[] many;
        private int nodes;

        Triangles(List<GltfFile.Part> parts) {
            int count = parts.stream().mapToInt(p -> p.indices().length / 3).sum();
            float[] raw = new float[count * 9];
            int to = 0;
            for (GltfFile.Part p : parts) {
                for (int i = 0; i < p.indices().length / 3 * 3; i++) {
                    System.arraycopy(p.positions(), p.indices()[i] * 3, raw, to, 3);
                    to += 3;
                }
            }
            Integer[] order = new Integer[count];
            Arrays.setAll(order, i -> i);
            int most = Math.max(1, count * 2);
            boxes = new float[most * 6];
            first = new int[most];
            many = new int[most];
            build(raw, order, 0, count);
            corners = new float[raw.length];
            for (int i = 0; i < count; i++) {
                System.arraycopy(raw, order[i] * 9, corners, i * 9, 9);
            }
        }

        private void build(float[] raw, Integer[] order, int from, int to) {
            int node = nodes++;
            int b = node * 6;
            Arrays.fill(boxes, b, b + 3, Float.MAX_VALUE);
            Arrays.fill(boxes, b + 3, b + 6, -Float.MAX_VALUE);
            for (int i = from; i < to; i++) {
                for (int k = 0; k < 9; k++) {
                    float v = raw[order[i] * 9 + k];
                    boxes[b + k % 3] = Math.min(boxes[b + k % 3], v);
                    boxes[b + 3 + k % 3] = Math.max(boxes[b + 3 + k % 3], v);
                }
            }
            if (to - from <= LEAF) {
                first[node] = from;
                many[node] = to - from;
                return;
            }
            int axis = 0;
            for (int k = 1; k < 3; k++) {
                axis = boxes[b + 3 + k] - boxes[b + k] > boxes[b + 3 + axis] - boxes[b + axis] ? k : axis;
            }
            int by = axis;
            Arrays.sort(order, from, to, java.util.Comparator.comparingDouble(
                    t -> (double) raw[t * 9 + by] + raw[t * 9 + 3 + by] + raw[t * 9 + 6 + by]));
            int middle = (from + to) / 2;
            build(raw, order, from, middle);
            first[node] = -1 - nodes;
            build(raw, order, middle, to);
        }

        /** How far it is to the first triangle that way, at most {@code reach}. */
        float nearest(Vector3 from, Vector3 way, float reach) {
            return nearest(0, from.x, from.y, from.z, way.x, way.y, way.z, reach);
        }

        private float nearest(int node, float x, float y, float z, float dx, float dy, float dz, float best) {
            int b = node * 6;
            float in = 0f;
            float out = best;
            for (int k = 0; k < 3; k++) {
                float o = k == 0 ? x : k == 1 ? y : z;
                float d = k == 0 ? dx : k == 1 ? dy : dz;
                if (Math.abs(d) < 1e-9f) {
                    if (o < boxes[b + k] || o > boxes[b + 3 + k]) {
                        return best;
                    }
                    continue;
                }
                float one = (boxes[b + k] - o) / d;
                float two = (boxes[b + 3 + k] - o) / d;
                in = Math.max(in, Math.min(one, two));
                out = Math.min(out, Math.max(one, two));
            }
            if (in > out) {
                return best;
            }
            if (first[node] < 0) {
                best = nearest(node + 1, x, y, z, dx, dy, dz, best);
                return nearest(-1 - first[node], x, y, z, dx, dy, dz, best);
            }
            for (int t = first[node]; t < first[node] + many[node]; t++) {
                best = Math.min(best, hit(t * 9, x, y, z, dx, dy, dz));
            }
            return best;
        }

        /** The distance to one triangle, seen from either side; the largest number for a miss. */
        private float hit(int t, float x, float y, float z, float dx, float dy, float dz) {
            float ax = corners[t + 3] - corners[t];
            float ay = corners[t + 4] - corners[t + 1];
            float az = corners[t + 5] - corners[t + 2];
            float bx = corners[t + 6] - corners[t];
            float by = corners[t + 7] - corners[t + 1];
            float bz = corners[t + 8] - corners[t + 2];
            float px = dy * bz - dz * by;
            float py = dz * bx - dx * bz;
            float pz = dx * by - dy * bx;
            float part = ax * px + ay * py + az * pz;
            if (Math.abs(part) < 1e-12f) {
                return Float.MAX_VALUE;
            }
            float sx = x - corners[t];
            float sy = y - corners[t + 1];
            float sz = z - corners[t + 2];
            float u = (sx * px + sy * py + sz * pz) / part;
            float qx = sy * az - sz * ay;
            float qy = sz * ax - sx * az;
            float qz = sx * ay - sy * ax;
            float v = (dx * qx + dy * qy + dz * qz) / part;
            float far = (bx * qx + by * qy + bz * qz) / part;
            return u < 0f || v < 0f || u + v > 1f || far <= 0f ? Float.MAX_VALUE : far;
        }
    }
}
