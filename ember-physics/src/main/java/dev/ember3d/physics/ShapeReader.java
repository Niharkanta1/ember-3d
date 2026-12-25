package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.physics.internal.ShapeData;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Checks the shape fields of a {@link RigidBody} and applies the entity's scale (F3-060). */
final class ShapeReader {

    /** Makes hulls and meshes of the same model, scale and offset one shape in the physics library. */
    private record ModelKey(RigidBody.Shape shape, String model, String node, int generation, float sx, float sy,
            float sz, float ox, float oy, float oz) {
    }

    /** A model, or one node of it. */
    private record Part(String model, String node) {
    }

    private static final int MOST_HULLS = 64;
    /** The round edge of a cylinder, in metres. */
    static final float CYLINDER_EDGE = 0.02f;

    private final Assets assets;
    /** Models already read; dropped when assets are reloaded. */
    private final Map<Part, ModelGeometry> models = new HashMap<>();
    private final Map<String, List<ModelGeometry>> nodes = new HashMap<>();
    private int generation;
    /** Why the last {@link #read} returned null. */
    String error;

    ShapeReader(Assets assets) {
        this.assets = assets;
    }

    /** The shape in metres, or null with {@link #error}. */
    ShapeData read(RigidBody c, Vector3 scale) {
        error = null;
        if (c.shape == null) {
            return fail("RigidBody.shape is null");
        }
        if (c.trigger && (c.shape == RigidBody.Shape.MESH || c.shape == RigidBody.Shape.HEIGHT_FIELD
                || c.shape == RigidBody.Shape.BOXES)) {
            return fail("RigidBody.shape " + c.shape + " is not for a trigger, as a surface has no inside; use HULL");
        }
        float sx = Math.abs(scale.x);
        float sy = Math.abs(scale.y);
        float sz = Math.abs(scale.z);
        if (!good(sx) || !good(sy) || !good(sz)) {
            return fail("the entity's scale " + scale + " has an axis that is 0 or not finite");
        }
        if (c.node != null && (c.model == null || c.shape == RigidBody.Shape.HULLS)) {
            return fail("RigidBody.node is '" + c.node + "' and " + (c.model == null ? "RigidBody.model is not set"
                    : "shape HULLS takes every node of the model; use HULL for one"));
        }
        ShapeData out = new ShapeData(ShapeData.Kind.valueOf(c.shape.name()));
        out.offsetX = c.offset.x * scale.x;
        out.offsetY = c.offset.y * scale.y;
        out.offsetZ = c.offset.z * scale.z;
        if (!Float.isFinite(out.offsetX) || !Float.isFinite(out.offsetY) || !Float.isFinite(out.offsetZ)) {
            return fail("RigidBody.offset is not finite");
        }
        switch (c.shape) {
            case BOX -> {
                out.a = c.halfExtents.x * sx;
                out.b = c.halfExtents.y * sy;
                out.c = c.halfExtents.z * sz;
                if (!good(out.a) || !good(out.b) || !good(out.c)) {
                    return fail("RigidBody.halfExtents is " + c.halfExtents + " and each number must be above 0");
                }
            }
            case SPHERE -> {
                out.a = c.radius * Math.max(sx, Math.max(sy, sz));
                if (!good(out.a)) {
                    return fail("RigidBody.radius is " + c.radius + " and must be above 0");
                }
            }
            case CAPSULE -> {
                out.a = c.radius * Math.max(sx, sz);
                out.b = c.height * sy;
                if (!good(out.a)) {
                    return fail("RigidBody.radius is " + c.radius + " and must be above 0");
                }
                if (!good(out.b)) {
                    return fail("RigidBody.height is " + c.height + " and must be above 0");
                }
            }
            case CYLINDER -> {
                out.a = c.radius * Math.max(sx, sz);
                out.b = c.height * sy;
                if (!good(out.a)) {
                    return fail("RigidBody.radius is " + c.radius + " and must be above 0");
                }
                if (!(out.b > 2f * CYLINDER_EDGE) || !Float.isFinite(out.b)) {
                    return fail("RigidBody.height is " + c.height + " and a CYLINDER needs more than "
                            + 2f * CYLINDER_EDGE + " m");
                }
            }
            case HEIGHT_FIELD -> {
                return heightField(c, scale, out);
            }
            case BOXES -> {
                return boxes(c, scale, out);
            }
            case HULLS -> {
                return hulls(c, scale, out);
            }
            default -> {
                return points(c, scale, out);
            }
        }
        return out;
    }

    private ShapeData heightField(RigidBody c, Vector3 scale, ShapeData out) {
        if (c.type != RigidBody.Type.STATIC) {
            return fail("height field: only STATIC bodies, not " + c.type);
        }
        int n = c.heightSamples;
        if (n < 2) {
            return fail("height field: RigidBody.heightSamples is " + n + " and must be at least 2");
        }
        if (c.heights == null || c.heights.length != n * n) {
            return fail("height field: " + (c.heights == null ? "RigidBody.heights is null"
                    : c.heights.length + " heights is not " + n + " x " + n));
        }
        if (!good(c.cellSize)) {
            return fail("height field: RigidBody.cellSize is " + c.cellSize + " and must be above 0");
        }
        if (scale.x < 0f || scale.y < 0f || scale.z < 0f) {
            return fail("height field: the entity's scale " + scale + " is mirrored");
        }
        for (int i = 0; i < c.heights.length; i++) {
            if (Float.isInfinite(c.heights[i])) {   // NaN is a hole
                return fail("height field: RigidBody.heights[" + i + "] is " + c.heights[i]);
            }
        }
        out.a = c.cellSize * scale.x;
        out.b = scale.y;
        out.c = c.cellSize * scale.z;
        out.heights = c.heights;
        out.samples = n;
        return out;
    }

    private ShapeData boxes(RigidBody c, Vector3 scale, ShapeData out) {
        float[] given = c.boxes == null ? new float[0] : c.boxes;
        boolean triangles = c.vertices != null && c.indices != null && c.indices.length > 0;
        if (given.length % 6 != 0 || given.length == 0 && !triangles) {
            return fail("RigidBody.boxes holds " + given.length + " numbers and needs six for each box");
        }
        out.boxes = given.clone();
        for (int i = 0; i < given.length; i += 6) {
            for (int axis = 0; axis < 3; axis++) {
                float s = axis == 0 ? scale.x : axis == 1 ? scale.y : scale.z;
                out.boxes[i + axis] *= s;
                out.boxes[i + 3 + axis] *= Math.abs(s);
                if (!Float.isFinite(out.boxes[i + axis]) || !good(out.boxes[i + 3 + axis])) {
                    return fail("RigidBody.boxes: box " + i / 6 + " needs a finite centre and sizes above 0");
                }
            }
        }
        out.indices = triangles ? c.indices : new int[0];
        if (triangles) {
            for (int index : out.indices) {
                if (index < 0 || index * 3 + 2 >= c.vertices.length) {
                    return fail("RigidBody.indices names point " + index + " of " + c.vertices.length / 3);
                }
            }
            if (scale.x * scale.y * scale.z < 0f) {
                return fail("RigidBody.shape BOXES with triangles: the entity's scale " + scale + " is mirrored");
            }
            out.points = scaled(c.vertices, scale, "RigidBody.vertices");
            if (out.points == null) {
                return null;
            }
        }
        return c.type == RigidBody.Type.STATIC ? out : moving(out);
    }

    /** What moves cannot be made of triangles: a hull for each box, and one round all triangles. */
    private ShapeData moving(ShapeData from) {
        int boxes = from.boxes.length / 6;
        int parts = boxes + (from.indices.length > 0 ? 1 : 0);
        if (parts > MOST_HULLS) {
            return fail("RigidBody.boxes: a body that moves takes at most " + MOST_HULLS + " parts, not " + parts);
        }
        ShapeData out = new ShapeData(ShapeData.Kind.HULLS);
        out.offsetX = from.offsetX;
        out.offsetY = from.offsetY;
        out.offsetZ = from.offsetZ;
        out.parts = new float[parts][];
        out.partNames = new String[parts];
        for (int i = 0; i < boxes; i++) {
            out.partNames[i] = "box " + i;
            out.parts[i] = new float[24];
            for (int j = 0; j < 24; j++) {
                int axis = j % 3;
                float half = from.boxes[i * 6 + 3 + axis];
                out.parts[i][j] = from.boxes[i * 6 + axis] + ((j / 3 >> axis & 1) == 0 ? -half : half);
            }
        }
        if (parts > boxes) {
            out.partNames[boxes] = "triangles";
            out.parts[boxes] = from.points;
        }
        return out;
    }

    private static ModelKey key(RigidBody c, int generation, Vector3 scale) {
        return new ModelKey(c.shape, c.model, c.node, generation, scale.x, scale.y, scale.z, c.offset.x, c.offset.y,
                c.offset.z);
    }

    /** One hull for each node of the model. */
    private ShapeData hulls(RigidBody c, Vector3 scale, ShapeData out) {
        if (c.model == null) {
            return fail("RigidBody.shape HULLS needs a model");
        }
        if (!ready(c.model)) {
            return null;
        }
        List<ModelGeometry> parts = nodes.get(c.model);
        if (parts == null) {
            try {
                parts = ModelGeometry.readNodes(assets, c.model);
            } catch (IllegalArgumentException e) {
                return fail("RigidBody.model: " + e.getMessage());
            }
            nodes.put(c.model, parts);
        }
        if (parts.isEmpty() || parts.size() > MOST_HULLS) {
            return fail("the model '" + c.model + "' has " + parts.size() + " nodes with a mesh, and HULLS takes 1 to "
                    + MOST_HULLS);
        }
        out.key = key(c, generation, scale);
        out.parts = new float[parts.size()][];
        out.partNames = new String[parts.size()];
        for (int i = 0; i < out.parts.length; i++) {
            ModelGeometry part = parts.get(i);
            out.partNames[i] = part.node;
            out.parts[i] = scaled(part.vertices, scale, "the model '" + c.model + "'");
            if (out.parts[i] == null) {
                return null;
            }
        }
        return out;
    }

    private ShapeData points(RigidBody c, Vector3 scale, ShapeData out) {
        boolean mesh = c.shape == RigidBody.Shape.MESH;
        if (mesh && c.type != RigidBody.Type.STATIC) {
            return fail("RigidBody.shape MESH is only for type STATIC, not " + c.type + "; use HULL");
        }
        float[] vertices = c.vertices;
        int[] indices = c.indices;
        if (c.model != null) {
            ModelGeometry geometry = model(c.model, c.node);
            if (geometry == null) {
                return null;
            }
            vertices = geometry.vertices;
            indices = geometry.indices;
            out.key = key(c, generation, scale);
        } else if (vertices == null) {
            return fail("RigidBody.shape " + c.shape + " needs a model or vertices");
        }
        String name = c.model == null ? "RigidBody.vertices" : "the model '" + c.model + "'"
                + (c.node == null ? "" : ", node \"" + c.node + "\"");
        if (vertices.length % 3 != 0) {
            return fail(name + " has " + vertices.length + " numbers, which is not three per point");
        }
        int count = vertices.length / 3;
        if (count < (mesh ? 3 : 4)) {
            return fail(name + " has " + count + " points; a " + c.shape + " needs at least " + (mesh ? 3 : 4));
        }
        out.points = scaled(vertices, scale, name);
        if (out.points == null) {
            return null;
        }
        if (mesh) {
            out.indices = triangles(indices, count, scale.x * scale.y * scale.z < 0f, name);
            return out.indices == null ? null : out;
        }
        return out;
    }

    private float[] scaled(float[] vertices, Vector3 scale, String name) {
        float[] out = new float[vertices.length];
        for (int i = 0; i < vertices.length; i++) {
            float axis = i % 3 == 0 ? scale.x : i % 3 == 1 ? scale.y : scale.z;
            out[i] = vertices[i] * axis;
            if (!Float.isFinite(out[i])) {
                fail(name + " has a number that is not finite at " + i);
                return null;
            }
        }
        return out;
    }

    /** The triangles checked; turned round for a mirrored entity, so they still face outwards. */
    private int[] triangles(int[] indices, int points, boolean mirrored, String name) {
        int count = indices == null ? points : indices.length;
        if (count < 3 || count % 3 != 0) {
            fail(name + " has " + count + (indices == null ? " points and no indices" : " indices")
                    + ", which is not three per triangle");
            return null;
        }
        int[] out = new int[count];
        for (int i = 0; i < count; i++) {
            int index = indices == null ? i : indices[i];
            if (index < 0 || index >= points) {
                fail("RigidBody.indices has " + index + " at " + i + ", and there are " + points + " points");
                return null;
            }
            out[mirrored ? i - i % 3 + 2 - i % 3 : i] = index;
        }
        return out;
    }

    /** Whether models can be read; forgets those from before a reload. */
    private boolean ready(String id) {
        if (assets == null) {
            fail("RigidBody.model is '" + id + "' and this Physics has no assets: new Physics(world, assets, events)");
            return false;
        }
        if (assets.generation() != generation) {
            generation = assets.generation();
            models.clear();
            nodes.clear();
        }
        return true;
    }

    private ModelGeometry model(String id, String node) {
        if (!ready(id)) {
            return null;
        }
        Part part = new Part(id, node);
        ModelGeometry geometry = models.get(part);
        if (geometry == null) {
            try {
                geometry = node == null ? ModelGeometry.read(assets, id) : ModelGeometry.read(assets, id, node);
            } catch (IllegalArgumentException e) {
                fail("RigidBody.model: " + e.getMessage());
                return null;
            }
            models.put(part, geometry);
        }
        return geometry;
    }

    private ShapeData fail(String message) {
        error = message;
        return null;
    }

    private static boolean good(float size) {
        return size > 0f && Float.isFinite(size);
    }
}
