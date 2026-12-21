package dev.ember3d.demo.navmesh;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.kit.procgen.PrefabFootprints;
import java.util.HashMap;
import java.util.Map;

/** The room props take on generated ground, from their planar {@code Collider}s (F3-101); kit-physics reads bodies. */
final class PlanarFootprints implements PrefabFootprints {

    private final PrefabLibrary prefabs;
    private final Map<String, Footprint> known = new HashMap<>();

    PlanarFootprints(PrefabLibrary prefabs) {
        this.prefabs = prefabs;
    }

    @Override
    public Footprint footprint(String prefab) {
        return known.computeIfAbsent(prefab, this::read);
    }

    private Footprint read(String prefab) {
        JsonValue components = prefabs.contains(prefab) ? prefabs.data(prefab).get("components") : null;
        JsonValue collider = components == null ? null : components.get("Collider");
        if (collider == null) {
            throw new IllegalArgumentException("prefab \"" + prefab + "\" has no Collider to take a footprint from");
        }
        JsonValue transform = components.get("Transform");
        float scale = transform.has("scale") ? transform.get("scale").getFloat(0) : 1f;
        float radius = "BOX".equals(collider.getString("shape", "CIRCLE"))
                ? (float) Math.hypot(collider.getFloat("halfX", 0.5f), collider.getFloat("halfZ", 0.5f))
                : collider.getFloat("radius", 0.5f);
        return new Footprint(radius * scale, collider.getFloat("maxY", 2f) * scale, 0f);
    }
}
