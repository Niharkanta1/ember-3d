package dev.ember3d.devtools.internal.editor;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import dev.ember3d.shapes.LevelShape;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What comes after greyboxing (F3-170): shapes give way to models or prefabs, or are written as glTF for Blender. Works
 * on the map's state; knows nothing of ImGui, the world or files.
 */
final class ShapeFinish {

    private static final int ARRAY_BUFFER = 34962;
    private static final int FLOAT = 5126;
    /** The look of the greybox materials in Blender, as {@link LevelShape#GREYBOX} has them. */
    private static final String[] COLOURS = {"8f949a", "b9bdc2", "6f8fb3", "d9b44a", "c4574e", "5fae6a"};

    private ShapeFinish() {
    }

    /** Which of these objects are greybox shapes. One that has just been undone is still selected for a frame: it is none. */
    static List<Integer> shapes(MapTree tree, List<Integer> numbers) {
        return numbers.stream().filter(number -> {
            MapDocument.Item item = tree.item(number);
            return item != null && item.kind().equals(MapDocument.SHAPE);
        }).toList();
    }

    // ---- Replacing ----

    /**
     * The state with shapes turned into an asset, each at its place, with its name, its turn and what is below it.
     *
     * @param kind {@code prefab} or {@code model}
     * @param box what the asset takes up, seen from its origin
     * @param fit whether it gets the shape's size; else it keeps its own and stands in the middle of the shape's base
     */
    static MapDocument.State replaced(MapDocument.State state, List<Integer> numbers, String kind, String asset,
            BoundingBox box, boolean fit) {
        MapDocument.State out = state;
        for (int number : numbers) {
            MapTree tree = new MapTree(out);
            MapDocument.Item item = tree.item(number);
            if (item == null || !item.kind().equals(MapDocument.SHAPE)) {
                continue;
            }
            LevelShape shape = LevelShape.read(MapDocument.value(item.json(), MapDocument.SHAPE), item.name(),
                    new ArrayList<>());
            if (shape == null) {
                continue;
            }
            BoundingBox own = shape.bounds(new BoundingBox());
            Transform was = item.pose(new Transform());
            Vector3 scale = new Vector3(1f, 1f, 1f);
            if (fit) {
                scale.set(ratio(own.getWidth() * was.scale.x, box.getWidth()),
                        ratio(own.getHeight() * was.scale.y, box.getHeight()),
                        ratio(own.getDepth() * was.scale.z, box.getDepth()));
            }
            Vector3 by = base(own).scl(was.scale).sub(base(box).scl(scale));
            was.rotation.transform(by);
            MapDocument.Item now = item.with(MapDocument.SHAPE, null).with("seen", null).with("collider", null)
                    .with(kind, new JsonValue(asset)).withPose(was.position.add(by), was.rotation, scale);
            MapDocument.State next = out.with(now);
            for (MapDocument.Item child : tree.children(number)) {   // they stay where they are
                Transform pose = tree.pose(child, new Transform());
                next = next.with(new MapTree(next).at(child, pose.position, pose.rotation, pose.scale));
            }
            out = next;
        }
        return out;
    }

    private static float ratio(float wanted, float has) {
        return has < 1e-4f ? 1f : wanted / has;
    }

    /** The middle of a box's lower side. */
    private static Vector3 base(BoundingBox box) {
        return new Vector3(box.getCenterX(), box.min.y, box.getCenterZ());
    }

    // ---- glTF ----

    /** Triangles of one material: nine numbers for places, nine for directions, six for texture coordinates each. */
    private static final class Part {
        final List<float[]> corners = new ArrayList<>();
        final Vector3 min = new Vector3(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE);
        final Vector3 max = new Vector3(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE);
    }

    /**
     * Shapes as one model in a glTF 2.0 file, its data within it.
     *
     * @param origin the numbers of the shapes; the first one's place and turn is the model's origin
     */
    static String gltf(MapDocument.State state, List<Integer> origin, String name) {
        MapTree tree = new MapTree(state);
        Transform first = tree.pose(tree.item(origin.get(0)), new Transform());
        Matrix4 back = new Matrix4(first.position, first.rotation, new Vector3(1f, 1f, 1f)).inv();
        Map<String, Part> parts = new LinkedHashMap<>();
        for (int number : origin) {
            MapDocument.Item item = tree.item(number);
            ShapeMesh mesh = ShapeEditor.meshOf(item);
            if (mesh != null) {
                add(parts, mesh, new Matrix4(back).mul(tree.matrix(item)));
            }
        }
        return text(parts, name);
    }

    private static void add(Map<String, Part> parts, ShapeMesh mesh, Matrix4 place) {
        for (int f = 0; f < mesh.faces.length; f++) {
            Part part = parts.computeIfAbsent(mesh.materials[mesh.of[f]], k -> new Part());
            int[] t = mesh.triangles(f);
            Vector3 normal = new Vector3();
            Vector3[] at = new Vector3[t.length];
            for (int i = 0; i < t.length; i++) {
                at[i] = new Vector3(mesh.points[t[i]]).mul(place);
            }
            for (int i = 0; i + 2 < t.length; i += 3) {
                normal.add(new Vector3(at[i + 1]).sub(at[i]).crs(new Vector3(at[i + 2]).sub(at[i])));
            }
            normal.nor();
            Vector3 across = new Vector3(Math.abs(normal.y) > 0.9f ? Vector3.X : Vector3.Y).crs(normal).nor();
            if (Math.abs(normal.y) > 0.9f) {
                across.set(Vector3.X).mulAdd(normal, -normal.x).nor();
            }
            Vector3 up = new Vector3(normal).crs(across);
            for (Vector3 p : at) {
                part.corners.add(new float[] {p.x, p.y, p.z, normal.x, normal.y, normal.z, across.dot(p),
                    -up.dot(p)});
                part.min.set(Math.min(part.min.x, p.x), Math.min(part.min.y, p.y), Math.min(part.min.z, p.z));
                part.max.set(Math.max(part.max.x, p.x), Math.max(part.max.y, p.y), Math.max(part.max.z, p.z));
            }
        }
    }

    private static String text(Map<String, Part> parts, String name) {
        int corners = parts.values().stream().mapToInt(p -> p.corners.size()).sum();
        ByteBuffer data = ByteBuffer.allocate(corners * 32).order(ByteOrder.LITTLE_ENDIAN);
        StringBuilder accessors = new StringBuilder();
        StringBuilder views = new StringBuilder();
        StringBuilder primitives = new StringBuilder();
        StringBuilder materials = new StringBuilder();
        int index = 0;
        for (Map.Entry<String, Part> each : parts.entrySet()) {
            Part part = each.getValue();
            int count = part.corners.size();
            int[][] pieces = {{0, 3}, {3, 3}, {6, 2}};
            for (int k = 0; k < 3; k++) {
                int at = data.position();
                for (float[] corner : part.corners) {
                    for (int i = 0; i < pieces[k][1]; i++) {
                        data.putFloat(corner[pieces[k][0] + i]);
                    }
                }
                String end = views.isEmpty() ? "" : ",\n    ";
                views.append(end).append(String.format(Locale.ROOT,
                        "{\"buffer\": 0, \"byteOffset\": %d, \"byteLength\": %d, \"target\": %d}", at,
                        data.position() - at, ARRAY_BUFFER));
                accessors.append(end).append(String.format(Locale.ROOT,
                        "{\"bufferView\": %d, \"componentType\": %d, \"count\": %d, \"type\": \"%s\"%s}",
                        index * 3 + k, FLOAT, count, k == 2 ? "VEC2" : "VEC3", k > 0 ? "" : ", \"min\": "
                        + list(part.min) + ", \"max\": " + list(part.max)));
            }
            String end = index == 0 ? "" : ",\n    ";
            primitives.append(end).append(String.format(Locale.ROOT, "{\"attributes\": {\"POSITION\": %d, "
                    + "\"NORMAL\": %d, \"TEXCOORD_0\": %d}, \"material\": %d}", index * 3, index * 3 + 1,
                    index * 3 + 2, index));
            int grey = LevelShape.GREYBOX.indexOf(each.getKey());
            Color c = Color.valueOf(grey < 0 ? "cccccc" : COLOURS[grey]);
            materials.append(end).append(String.format(Locale.ROOT, "{\"name\": %s, \"pbrMetallicRoughness\": "
                    + "{\"baseColorFactor\": [%.4f, %.4f, %.4f, 1], \"metallicFactor\": 0, \"roughnessFactor\": 1}}",
                    PrefabFiles.quoted(each.getKey()), linear(c.r), linear(c.g), linear(c.b)));
            index++;
        }
        return "{\n  \"asset\": {\"version\": \"2.0\", \"generator\": \"Ember3D greybox\"},\n  \"scene\": 0,\n"
                + "  \"scenes\": [{\"nodes\": [0]}],\n  \"nodes\": [{\"name\": " + PrefabFiles.quoted(name)
                + ", \"mesh\": 0}],\n  \"meshes\": [{\"name\": " + PrefabFiles.quoted(name)
                + ", \"primitives\": [\n    " + primitives + "\n  ]}],\n  \"materials\": [\n    " + materials
                + "\n  ],\n  \"accessors\": [\n    " + accessors + "\n  ],\n  \"bufferViews\": [\n    " + views
                + "\n  ],\n  \"buffers\": [{\"byteLength\": " + data.capacity()
                + ", \"uri\": \"data:application/octet-stream;base64,"
                + Base64.getEncoder().encodeToString(data.array()) + "\"}]\n}\n";
    }

    private static String list(Vector3 v) {
        return "[" + v.x + ", " + v.y + ", " + v.z + "]";
    }

    private static float linear(float c) {
        return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4);
    }

    /**
     * The map with the written model in it, at the first shape's place.
     *
     * @param keep whether the shapes stay as the solid part, unseen; else the model takes their place
     */
    static MapDocument.State written(MapDocument.State state, List<Integer> numbers, MapDocument.Item model,
            boolean keep) {
        MapTree tree = new MapTree(state);
        MapDocument.Item first = tree.item(numbers.get(0));
        Transform pose = tree.pose(first, new Transform());
        MapDocument.Item placed = model.withPose(pose.position, pose.rotation, new Vector3(1f, 1f, 1f));
        MapDocument.State out = state;
        if (keep) {
            for (int number : numbers) {
                out = out.with(out.item(number).with("seen", new JsonValue(false)));
            }
        } else {
            MapTree freed = new MapTree(state);
            List<Integer> below = new ArrayList<>();
            numbers.forEach(n -> freed.children(n).stream().map(MapDocument.Item::number)
                    .filter(c -> !numbers.contains(c)).forEach(below::add));
            out = freed.freed(below).without(numbers);   // what is below them stays where it is
        }
        return out.with(placed);
    }
}
