package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.g3d.Attribute;
import com.badlogic.gdx.graphics.g3d.Environment;
import com.badlogic.gdx.graphics.g3d.attributes.PointLightsAttribute;
import com.badlogic.gdx.graphics.g3d.attributes.SpotLightsAttribute;

/**
 * The lights of one drawn model (F3-013): an environment that shares every attribute of the frame's environment
 * (ambient, fog, directional lights, shadow bias) but has its own point and spot lights, chosen by the light budget.
 * The world pass's sorter gives it to the model's renderables after their shaders were chosen with the frame's
 * environment; both carry the same attribute types, so the choice holds. On the semirealistic tier all share the
 * frame's: lamps come from {@link LampLists} there (F3-156).
 */
final class ModelLights {

    final Environment environment = new Environment();
    final PointLightsAttribute points = new PointLightsAttribute();
    final SpotLightsAttribute spots = new SpotLightsAttribute();
    /** The reflection probes it is in (F3-154). */
    final ProbeChoice probes = new ProbeChoice();
    /** Bounding sphere in model space. */
    float localX;
    float localY;
    float localZ;
    float localRadius;
    /** Bounding sphere in world space, this frame. */
    float x;
    float y;
    float z;
    float radius;

    private Environment base;
    private long baseMask = -1L;

    /** Shares the frame environment's attributes when they changed; copies its shadow map every time. */
    void sync(Environment from) {
        if (from != base || from.getMask() != baseMask) {
            environment.clear();
            for (Attribute a : from) {
                if (a.type != PointLightsAttribute.Type && a.type != SpotLightsAttribute.Type) {
                    environment.set(a);
                }
            }
            environment.set(points);
            environment.set(spots);
            base = from;
            baseMask = from.getMask();
        }
        environment.shadowMap = from.shadowMap;
    }
}
