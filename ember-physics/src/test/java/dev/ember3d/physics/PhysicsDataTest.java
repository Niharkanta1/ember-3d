package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.FieldInfo;
import org.junit.jupiter.api.Test;

/** The component in the data layer: every field a prefab may set (F3-060). */
class PhysicsDataTest {

    @Test
    void prefabsCanSetEveryFieldExceptIndices() {
        ComponentRegistry registry = new ComponentRegistry();
        new PhysicsComponents().register(registry);

        assertThat(registry.fields("RigidBody")).extracting(FieldInfo::name).containsExactlyInAnyOrder(
                "type", "shape", "halfExtents", "radius", "height", "model", "node", "vertices", "offset", "density",
                "mass", "friction", "bounce", "linearDamping", "angularDamping", "gravityScale", "lockRotation", "fast",
                "startVelocity", "startSpin", "layer", "mask", "trigger", "oneWay", "hitSpeed", "heights",
                "heightSamples", "cellSize", "boxes");
        assertThat(registry.fields("Joint")).extracting(FieldInfo::name).containsExactlyInAnyOrder("type", "body", "to",
                "other", "anchor", "toAnchor", "axis", "min", "max", "swing", "friction", "spring", "damping", "collide");
        assertThat(registry.fields("PathMover")).extracting(FieldInfo::name).containsExactlyInAnyOrder("mode", "by",
                "path", "turn", "speed", "acceleration", "wait", "spin", "running", "onCall", "time");
        assertThat(registry.fields("PathPoint")).extracting(FieldInfo::name).containsExactlyInAnyOrder("path", "order",
                "wait");
        assertThat(registry.fields("CapsuleBody")).extracting(FieldInfo::name).containsExactlyInAnyOrder("radius",
                "height", "maxSlope", "stepHeight", "mass", "pushMass", "layer", "mask");
        assertThat(registry.fields("Ragdoll")).extracting(FieldInfo::name).containsExactlyInAnyOrder("data", "mass",
                "push", "pushAt", "life", "freezeWhenAsleep", "layer", "mask");
    }
}
