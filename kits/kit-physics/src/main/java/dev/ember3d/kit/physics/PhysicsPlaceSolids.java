package dev.ember3d.kit.physics;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.kit.procgen.PlaceSolids;
import dev.ember3d.scene3d.MapFile;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The solids of a hand-made place's objects for {@code PlaceChecks} (F3-090), from {@code ember-physics}' components:
 * <ul>
 * <li>a box: a prefab's static or kinematic {@code RigidBody} of shape {@code BOX} (its half extents and offset times the prefab's and the
 * object's scale), with the object's {@code set} values over it, or a model object with {@code "body": "box"}, whose
 * size is the model's bounds (a unit cube unless given with {@link #model});</li>
 * <li>a moving platform: {@code PathMover.path} or {@code PathMover.by} in the prefab or the object's {@code set};</li>
 * <li>a point of a path: {@code PathPoint.path} and {@code PathPoint.order}.</li>
 * </ul>
 * Other shapes are not boxes and do not count. Read once a prefab.
 */
@PublicApi
public final class PhysicsPlaceSolids implements PlaceSolids {

    private static final float[] ONE = {1f, 1f, 1f};
    private static final float[] ZERO = {0f, 0f, 0f};

    private final PrefabLibrary prefabs;
    private final Map<String, float[]> models = new HashMap<>();

    public PhysicsPlaceSolids(PrefabLibrary prefabs) {
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
    }

    /**
     * Gives the bounds of {@code model} for objects with {@code "body": "box"}: their centre and half extents before the
     * object's scale. Returns this.
     */
    public PhysicsPlaceSolids model(String model, Vector3 centre, Vector3 halfExtents) {
        models.put(Objects.requireNonNull(model, "model"),
                new float[] {centre.x, centre.y, centre.z, halfExtents.x, halfExtents.y, halfExtents.z});
        return this;
    }

    @Override
    public boolean box(MapFile.MapObject object, Vector3 offset, Vector3 halfExtents) {
        Vector3 scale = object.scale();
        if (object.prefab() != null) {
            JsonValue components = components(object.prefab());
            JsonValue body = components == null ? null : components.get("RigidBody");
            if (body == null && !object.set().containsKey("RigidBody.shape")) {
                return false;
            }
            String shape = text(object, "RigidBody.shape", body, "shape", "BOX");
            String type = text(object, "RigidBody.type", body, "type", "STATIC");
            if (!"BOX".equals(shape.toUpperCase(Locale.ROOT)) || "DYNAMIC".equals(type.toUpperCase(Locale.ROOT))) {
                return false;
            }
            JsonValue transform = components == null ? null : components.get("Transform");
            float[] own = vector(transform == null ? null : transform.get("scale"), ONE);
            float[] half = vector(object, "RigidBody.halfExtents", body, "halfExtents", new float[] {.5f, .5f, .5f});
            float[] shift = vector(object, "RigidBody.offset", body, "offset", ZERO);
            halfExtents.set(Math.abs(half[0] * own[0] * scale.x), Math.abs(half[1] * own[1] * scale.y),
                    Math.abs(half[2] * own[2] * scale.z));
            offset.set(shift[0] * own[0] * scale.x, shift[1] * own[1] * scale.y, shift[2] * own[2] * scale.z);
            return true;
        }
        if (object.model() != null && "box".equals(object.words().get("body"))
                && !"DYNAMIC".equals(text(object, "RigidBody.type", null, "type", "STATIC").toUpperCase(Locale.ROOT))) {
            float[] b = models.getOrDefault(object.model(), new float[] {0f, 0f, 0f, .5f, .5f, .5f});
            offset.set(b[0] * scale.x, b[1] * scale.y, b[2] * scale.z);
            halfExtents.set(Math.abs(b[3] * scale.x), Math.abs(b[4] * scale.y), Math.abs(b[5] * scale.z));
            return true;
        }
        return false;
    }

    @Override
    public boolean moves(MapFile.MapObject object, String[] path, Vector3 by) {
        JsonValue mover = component(object, "PathMover");
        String p = text(object, "PathMover.path", mover, "path", null);
        float[] b = vector(object, "PathMover.by", mover, "by", null);
        path[0] = p;
        if (b != null) {
            by.set(b[0], b[1], b[2]);
        }
        return p != null || b != null && (b[0] != 0f || b[1] != 0f || b[2] != 0f);
    }

    @Override
    public int pointOf(MapFile.MapObject object, String path) {
        JsonValue point = component(object, "PathPoint");
        String p = text(object, "PathPoint.path", point, "path", null);
        if (p == null || !p.equals(path)) {
            return -1;
        }
        Object order = object.set().get("PathPoint.order");
        if (order instanceof JsonValue v && v.isNumber()) {
            return v.asInt();
        }
        return point != null ? point.getInt("order", 0) : 0;
    }

    private JsonValue components(String prefab) {
        if (!prefabs.contains(prefab)) {
            throw new IllegalArgumentException("prefab \"" + prefab + "\" is not in the manifest");
        }
        return prefabs.data(prefab).get("components");
    }

    private JsonValue component(MapFile.MapObject object, String name) {
        JsonValue components = object.prefab() == null ? null : components(object.prefab());
        return components == null ? null : components.get(name);
    }

    private static String text(MapFile.MapObject object, String key, JsonValue component, String field,
            String fallback) {
        Object own = object.set().get(key);
        if (own instanceof JsonValue v && v.isString()) {
            return v.asString();
        }
        return component != null && component.has(field) ? component.getString(field) : fallback;
    }

    private static float[] vector(MapFile.MapObject object, String key, JsonValue component, String field,
            float[] fallback) {
        Object own = object.set().get(key);
        if (own instanceof JsonValue v && v.isArray() && v.size == 3) {
            return v.asFloatArray();
        }
        return vector(component == null ? null : component.get(field), fallback);
    }

    private static float[] vector(JsonValue v, float[] fallback) {
        return v != null && v.isArray() && v.size == 3 ? v.asFloatArray() : fallback;
    }
}
