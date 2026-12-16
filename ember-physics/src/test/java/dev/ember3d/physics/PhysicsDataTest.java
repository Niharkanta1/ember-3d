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
                "startVelocity", "startSpin", "layer", "mask", "trigger", "hitSpeed");
    }
}
