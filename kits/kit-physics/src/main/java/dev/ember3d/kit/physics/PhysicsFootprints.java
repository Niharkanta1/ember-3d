package dev.ember3d.kit.physics;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.PublicApi;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.kit.procgen.PrefabFootprints;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * The footprints of prefabs from their {@code RigidBody} (F3-079): a box's circle around its corners, a sphere's,
 * capsule's or cylinder's radius, each times the prefab's {@code Transform} scale and moved by the body's offset; the
 * lift is how far the shape's bottom lies under the entity's origin. A prefab's rotation is not counted. Shapes made
 * from a model ({@code HULL}, {@code HULLS}, {@code MESH}) have no sizes in the prefab: give theirs with
 * {@link #set}. Read once a prefab.
 */
@PublicApi
public final class PhysicsFootprints implements PrefabFootprints {

    private final PrefabLibrary prefabs;
    private final Map<String, Footprint> known = new HashMap<>();

    public PhysicsFootprints(PrefabLibrary prefabs) {
        this.prefabs = Objects.requireNonNull(prefabs, "prefabs");
    }

    /** Gives {@code prefab}'s footprint, for shapes made from a model or to replace the one read. */
    public PhysicsFootprints set(String prefab, Footprint footprint) {
        known.put(Objects.requireNonNull(prefab, "prefab"), Objects.requireNonNull(footprint, "footprint"));
        return this;
    }

    @Override
    public Footprint footprint(String prefab) {
        Footprint f = known.get(prefab);
        if (f == null) {
            f = read(prefab);
            known.put(prefab, f);
        }
        return f;
    }

    private Footprint read(String prefab) {
        if (!prefabs.contains(prefab)) {
            throw new IllegalArgumentException("prefab \"" + prefab + "\" is not in the manifest");
        }
        JsonValue components = prefabs.data(prefab).get("components");
        JsonValue body = components == null ? null : components.get("RigidBody");
        if (body == null) {
            throw new IllegalArgumentException("prefab \"" + prefab + "\" has no RigidBody to take a footprint from");
        }
        float[] scale = vector(components.get("Transform") == null ? null
                : components.get("Transform").get("scale"), 1f);
        float[] offset = vector(body.get("offset"), 0f);
        float across = Math.max(Math.abs(scale[0]), Math.abs(scale[2]));
        float up = Math.abs(scale[1]);
        float aside = (float) Math.hypot(offset[0] * scale[0], offset[2] * scale[2]);
        String shape = body.getString("shape", "BOX").toUpperCase(Locale.ROOT);
        float radius = body.getFloat("radius", 0.5f);
        float half;
        float r;
        switch (shape) {
            case "BOX" -> {
                float[] h = vector(body.get("halfExtents"), 0.5f);
                r = (float) Math.hypot(h[0] * scale[0], h[2] * scale[2]);
                half = h[1];
            }
            case "SPHERE" -> {
                r = radius * across;
                half = radius;
            }
            case "CAPSULE", "CYLINDER" -> {
                r = radius * across;
                half = body.getFloat("height", 2f) / 2f;
            }
            default -> throw new IllegalArgumentException("prefab \"" + prefab + "\" has a " + shape
                    + " body, which has no sizes in the prefab: give its footprint with PhysicsFootprints.set");
        }
        return new Footprint(r + aside, 2f * half * up, (half - offset[1]) * up);
    }

    private static float[] vector(JsonValue v, float fallback) {
        if (v == null || !v.isArray() || v.size != 3) {
            return new float[] {fallback, fallback, fallback};
        }
        return v.asFloatArray();
    }
}
