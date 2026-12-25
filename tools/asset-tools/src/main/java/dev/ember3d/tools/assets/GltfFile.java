package dev.ember3d.tools.assets;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;

/**
 * What a {@code .gltf} or {@code .glb} file holds, read without a window and on any thread (F3-106): its triangles in
 * the pose of the file, for the import report and for thumbnails. Compressed meshes cannot be read.
 */
public final class GltfFile {

    private static final int GLB = 0x46546C67;
    private static final int TRIANGLES = 4;

    /**
     * Triangles with one material, in the model's own space.
     *
     * @param uvs two a vertex, or null
     * @param colours three a vertex, or null
     * @param colour the material's colour, red, green, blue, alpha
     * @param image the index of its picture in {@link #images}, or -1
     * @param material its place in the file's list, or -1
     * @param mesh the place of its mesh in the file's list, or -1 when it is from no file
     * @param primitive its place in that mesh
     * @param skinned whether bones move it
     */
    public record Part(float[] positions, float[] normals, float[] uvs, float[] colours, int[] indices,
            float[] colour, int image, String node, int material, int mesh, int primitive, boolean skinned) {

        /** Triangles that are from no file. */
        public Part(float[] positions, float[] normals, float[] uvs, float[] colours, int[] indices, float[] colour,
                int image, String node) {
            this(positions, normals, uvs, colours, indices, colour, image, node, -1, -1, 0, false);
        }
    }

    /** A picture: a file, or the bytes of one that lies in the model. */
    public record Image(Path file, byte[] bytes) {
        public boolean isMissing() {
            return bytes == null && !Files.isRegularFile(file);
        }
    }

    public final List<Part> parts = new ArrayList<>();
    public final List<Image> images = new ArrayList<>();
    public final List<String> materials = new ArrayList<>();
    public final List<String> clips = new ArrayList<>();
    /** The most bones that a mesh hangs on. */
    public int bones;

    /** The materials that have a vertex colour somewhere whose alpha is not 1. */
    private final java.util.Set<Integer> ownAlpha = new java.util.HashSet<>();

    private final Path file;
    private final JsonValue root;
    private ByteBuffer glbData;
    private final List<ByteBuffer> buffers = new ArrayList<>();

    private GltfFile(Path file) throws IOException {
        this.file = file;
        byte[] all = Files.readAllBytes(file);
        String json;
        ByteBuffer data = ByteBuffer.wrap(all).order(ByteOrder.LITTLE_ENDIAN);
        if (all.length >= 20 && data.getInt(0) == GLB) {
            int length = data.getInt(12);
            json = new String(all, 20, length, StandardCharsets.UTF_8);
            int next = 20 + length;
            if (next + 8 <= all.length) {
                glbData = data.slice(next + 8, data.getInt(next)).order(ByteOrder.LITTLE_ENDIAN);
            }
        } else {
            json = new String(all, StandardCharsets.UTF_8);
        }
        root = new JsonReader().parse(json);
    }

    /** @throws IOException when the file is no glTF 2.0 or cannot be read, with the reason */
    public static GltfFile read(Path file) throws IOException {
        try {
            GltfFile out = new GltfFile(file);
            out.readAll();
            return out;
        } catch (RuntimeException e) {
            throw new IOException(file.getFileName() + " cannot be read as glTF: " + e.getMessage(), e);
        }
    }

    private void readAll() throws IOException {
        if (root == null || !root.isObject() || !root.has("asset")) {
            throw new IllegalArgumentException("it has no \"asset\"");
        }
        for (JsonValue b = list("buffers"); b != null; b = b.next) {
            String uri = b.getString("uri", null);
            byte[] bytes = uri == null ? null : uri.startsWith("data:") ? embedded(uri)
                    : Files.readAllBytes(beside(uri));
            buffers.add(bytes == null ? glbData : ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN));
        }
        for (JsonValue i = list("images"); i != null; i = i.next) {
            String uri = i.getString("uri", null);
            images.add(uri == null ? new Image(null, view(i.getInt("bufferView")))
                    : uri.startsWith("data:") ? new Image(null, embedded(uri)) : new Image(beside(uri), null));
        }
        for (JsonValue m = list("materials"); m != null; m = m.next) {
            materials.add(m.getString("name", "material " + materials.size()));
        }
        for (JsonValue a = list("animations"); a != null; a = a.next) {
            clips.add(a.getString("name", "clip " + clips.size()));
        }
        JsonValue scenes = root.get("scenes");
        if (scenes == null || scenes.size == 0) {
            return;
        }
        JsonValue nodes = scenes.get(root.getInt("scene", 0)).get("nodes");
        for (JsonValue n = nodes == null ? null : nodes.child; n != null; n = n.next) {
            node(n.asInt(), new Matrix4(), 0);
        }
    }

    private void node(int index, Matrix4 parent, int depth) {
        if (depth > 256) {
            throw new IllegalArgumentException("its nodes go round in a circle");
        }
        JsonValue node = root.get("nodes").get(index);
        Matrix4 pose = new Matrix4(parent);
        if (node.has("matrix")) {
            pose.mul(new Matrix4(node.get("matrix").asFloatArray()));
        } else {
            float[] t = floats(node, "translation", 0f, 0f, 0f);
            float[] r = floats(node, "rotation", 0f, 0f, 0f, 1f);
            float[] s = floats(node, "scale", 1f, 1f, 1f);
            pose.mul(new Matrix4(new Vector3(t[0], t[1], t[2]), new Quaternion(r[0], r[1], r[2], r[3]),
                    new Vector3(s[0], s[1], s[2])));
        }
        if (node.has("mesh")) {
            boolean skinned = node.has("skin");
            if (skinned) {
                bones = Math.max(bones, root.get("skins").get(node.getInt("skin")).get("joints").size);
            }
            // The vertices of a skinned mesh are where its bones have them; its node's place does not count.
            mesh(node.getInt("mesh"), skinned ? new Matrix4() : pose, node.getString("name", ""), skinned);
        }
        JsonValue children = node.get("children");
        for (JsonValue c = children == null ? null : children.child; c != null; c = c.next) {
            node(c.asInt(), pose, depth + 1);
        }
    }

    private void mesh(int index, Matrix4 pose, String name, boolean skinned) {
        JsonValue mesh = root.get("meshes").get(index);
        Matrix4 turn = new Matrix4(pose).toNormalMatrix();
        int primitive = -1;
        for (JsonValue p = mesh.get("primitives").child; p != null; p = p.next) {
            primitive++;
            JsonValue attributes = p.get("attributes");
            if (p.getInt("mode", TRIANGLES) != TRIANGLES || !attributes.has("POSITION")) {
                continue;
            }
            float[] positions = accessor(attributes.getInt("POSITION"), 3);
            float[] normals = attributes.has("NORMAL") ? accessor(attributes.getInt("NORMAL"), 3) : null;
            Vector3 v = new Vector3();
            for (int i = 0; i < positions.length; i += 3) {
                v.set(positions[i], positions[i + 1], positions[i + 2]).mul(pose);
                positions[i] = v.x;
                positions[i + 1] = v.y;
                positions[i + 2] = v.z;
                if (normals != null) {
                    v.set(normals[i], normals[i + 1], normals[i + 2]).rot(turn).nor();
                    normals[i] = v.x;
                    normals[i + 1] = v.y;
                    normals[i + 2] = v.z;
                }
            }
            int[] indices;
            if (p.has("indices")) {
                float[] read = accessor(p.getInt("indices"), 1);
                indices = new int[read.length];
                for (int i = 0; i < read.length; i++) {
                    indices[i] = (int) read[i];
                }
            } else {
                indices = new int[positions.length / 3];
                for (int i = 0; i < indices.length; i++) {
                    indices[i] = i;
                }
            }
            float[] colour = {1f, 1f, 1f, 1f};
            int image = -1;
            int uvSet = 0;
            if (p.has("material")) {
                JsonValue pbr = root.get("materials").get(p.getInt("material")).get("pbrMetallicRoughness");
                if (pbr != null) {
                    colour = floats(pbr, "baseColorFactor", colour);
                    JsonValue texture = pbr.get("baseColorTexture");
                    if (texture != null) {
                        uvSet = texture.getInt("texCoord", 0);
                        image = root.get("textures").get(texture.getInt("index")).getInt("source", -1);
                    }
                }
            }
            String uv = "TEXCOORD_" + uvSet;
            float[] colours = null;
            if (attributes.has("COLOR_0")) {
                int size = size(root.get("accessors").get(attributes.getInt("COLOR_0")).getString("type"));
                float[] read = accessor(attributes.getInt("COLOR_0"), size);
                colours = new float[read.length / size * 3];
                for (int i = 0; i < colours.length; i++) {
                    colours[i] = read[i / 3 * size + i % 3];
                }
                for (int i = 3; size == 4 && i < read.length; i += 4) {
                    if (read[i] < 0.999f) {
                        ownAlpha.add(p.getInt("material", -1));
                        break;
                    }
                }
            }
            parts.add(new Part(positions, normals, attributes.has(uv) ? accessor(attributes.getInt(uv), 2) : null,
                    colours, indices, colour, image, name, p.getInt("material", -1), index, primitive, skinned));
        }
    }

    /** An accessor's numbers, whole numbers between 0 and 1 (or -1 and 1) when it says so. */
    private float[] accessor(int index, int size) {
        JsonValue a = root.get("accessors").get(index);
        int count = a.getInt("count");
        float[] out = new float[count * size];
        if (!a.has("bufferView")) {
            if (a.has("sparse")) {
                throw new IllegalArgumentException("sparse accessors are not read");
            }
            JsonValue used = root.get("extensionsRequired");
            if (used != null && used.size > 0) {
                throw new IllegalArgumentException("its meshes are packed with " + used.toString());
            }
            return out;
        }
        int type = a.getInt("componentType");
        int bytes = type == 5120 || type == 5121 ? 1 : type == 5122 || type == 5123 ? 2 : 4;
        boolean normalized = a.getBoolean("normalized", false);
        JsonValue view = root.get("bufferViews").get(a.getInt("bufferView"));
        ByteBuffer from = buffers.get(view.getInt("buffer", 0));
        int start = view.getInt("byteOffset", 0) + a.getInt("byteOffset", 0);
        int stride = view.getInt("byteStride", bytes * size);
        for (int i = 0; i < count; i++) {
            for (int k = 0; k < size; k++) {
                int at = start + i * stride + k * bytes;
                out[i * size + k] = switch (type) {
                    case 5120 -> normalized ? Math.max(from.get(at) / 127f, -1f) : from.get(at);
                    case 5121 -> (from.get(at) & 0xff) / (normalized ? 255f : 1f);
                    case 5122 -> normalized ? Math.max(from.getShort(at) / 32767f, -1f) : from.getShort(at);
                    case 5123 -> (from.getShort(at) & 0xffff) / (normalized ? 65535f : 1f);
                    case 5125 -> from.getInt(at) & 0xffffffffL;
                    default -> from.getFloat(at);
                };
            }
        }
        return out;
    }

    private static int size(String type) {
        return switch (type) {
            case "SCALAR" -> 1;
            case "VEC2" -> 2;
            case "VEC3" -> 3;
            default -> 4;
        };
    }

    private byte[] view(int index) {
        JsonValue view = root.get("bufferViews").get(index);
        byte[] out = new byte[view.getInt("byteLength")];
        buffers.get(view.getInt("buffer", 0)).get(view.getInt("byteOffset", 0), out);
        return out;
    }

    private static byte[] embedded(String uri) {
        return Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1));
    }

    private Path beside(String uri) {
        return file.resolveSibling(decoded(uri)).normalize();
    }

    static String decoded(String uri) {
        return URLDecoder.decode(uri.replace("+", "%2B"), StandardCharsets.UTF_8);
    }

    private JsonValue list(String name) {
        JsonValue list = root.get(name);
        return list == null ? null : list.child;
    }

    private static float[] floats(JsonValue in, String name, float... standard) {
        return in.has(name) ? in.get(name).asFloatArray() : standard;
    }

    /** Whether no vertex colour of this material says anything with its alpha. */
    boolean freeAlpha(int material) {
        return !ownAlpha.contains(material);
    }

    java.util.stream.Stream<Part> partsOf(int material) {
        return parts.stream().filter(p -> p.material() == material);
    }

    public int triangles() {
        return parts.stream().mapToInt(p -> p.indices().length / 3).sum();
    }

    /** The lowest and the highest corner, x, y, z each; null for a model without triangles. */
    public float[] bounds() {
        float[] out = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE,
            -Float.MAX_VALUE};
        for (Part part : parts) {
            for (int i = 0; i < part.positions().length; i++) {
                int axis = i % 3;
                out[axis] = Math.min(out[axis], part.positions()[i]);
                out[axis + 3] = Math.max(out[axis + 3], part.positions()[i]);
            }
        }
        return out[0] > out[3] ? null : out;
    }

    /** The files a {@code .gltf} loads: buffers and pictures; empty for a {@code .glb}. */
    static List<String> uris(Path gltf) throws IOException {
        List<String> out = new ArrayList<>();
        if (gltf.toString().toLowerCase(Locale.ROOT).endsWith(".glb")) {
            return out;
        }
        JsonValue root;
        try {
            root = new JsonReader().parse(Files.readString(gltf));
        } catch (RuntimeException e) {
            throw new IOException(gltf.getFileName() + " is no glTF: " + e.getMessage(), e);
        }
        for (String name : List.of("buffers", "images")) {
            JsonValue list = root == null ? null : root.get(name);
            for (JsonValue v = list == null ? null : list.child; v != null; v = v.next) {
                String uri = v.getString("uri", null);
                if (uri != null && !uri.startsWith("data:")) {
                    out.add(decoded(uri));
                }
            }
        }
        return out;
    }
}
