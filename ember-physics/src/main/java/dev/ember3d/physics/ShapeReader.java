package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import dev.ember3d.physics.internal.ShapeData;
import java.util.HashMap;
import java.util.Map;

/** Checks the shape fields of a {@link RigidBody} and applies the entity's scale (F3-060). */
final class ShapeReader {

    /** Makes hulls and meshes of the same model, scale and offset one shape in the physics library. */
    private record ModelKey(RigidBody.Shape shape, String model, int generation, float sx, float sy, float sz,
            float ox, float oy, float oz) {
    }

    private final Assets assets;
    /** Models already read; dropped when assets are reloaded. */
    private final Map<String, ModelGeometry> models = new HashMap<>();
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
        if (c.trigger && c.shape == RigidBody.Shape.MESH) {
            return fail("RigidBody.shape MESH is not for a trigger, as a surface has no inside; use HULL");
        }
        float sx = Math.abs(scale.x);
        float sy = Math.abs(scale.y);
        float sz = Math.abs(scale.z);
        if (!good(sx) || !good(sy) || !good(sz)) {
            return fail("the entity's scale " + scale + " has an axis that is 0 or not finite");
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
            default -> {
                return points(c, scale, out);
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
            ModelGeometry geometry = model(c.model);
            if (geometry == null) {
                return null;
            }
            vertices = geometry.vertices;
            indices = geometry.indices;
            out.key = new ModelKey(c.shape, c.model, generation, scale.x, scale.y, scale.z, c.offset.x, c.offset.y,
                    c.offset.z);
        } else if (vertices == null) {
            return fail("RigidBody.shape " + c.shape + " needs a model or vertices");
        }
        String name = c.model == null ? "RigidBody.vertices" : "the model '" + c.model + "'";
        if (vertices.length % 3 != 0) {
            return fail(name + " has " + vertices.length + " numbers, which is not three per point");
        }
        int count = vertices.length / 3;
        if (count < (mesh ? 3 : 4)) {
            return fail(name + " has " + count + " points; a " + c.shape + " needs at least " + (mesh ? 3 : 4));
        }
        out.points = new float[vertices.length];
        for (int i = 0; i < vertices.length; i++) {
            float axis = i % 3 == 0 ? scale.x : i % 3 == 1 ? scale.y : scale.z;
            out.points[i] = vertices[i] * axis;
            if (!Float.isFinite(out.points[i])) {
                return fail(name + " has a number that is not finite at " + i);
            }
        }
        if (mesh) {
            out.indices = triangles(indices, count, scale.x * scale.y * scale.z < 0f, name);
            return out.indices == null ? null : out;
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

    private ModelGeometry model(String id) {
        if (assets == null) {
            fail("RigidBody.model is '" + id + "' and this Physics has no assets: new Physics(world, assets, events)");
            return null;
        }
        if (assets.generation() != generation) {
            generation = assets.generation();
            models.clear();
        }
        ModelGeometry geometry = models.get(id);
        if (geometry == null) {
            try {
                geometry = ModelGeometry.read(assets, id);
            } catch (IllegalArgumentException e) {
                fail("RigidBody.model: " + e.getMessage());
                return null;
            }
            models.put(id, geometry);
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
