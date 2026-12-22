package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Particles hit bodies (F3-120). */
class ParticlePhysicsTest {

    @Test
    void aWayStopsAtABodyAndNotBeforeIt() {
        try (Scene scene = new Scene()) {
            RigidBody body = new RigidBody();
            body.type = RigidBody.Type.STATIC;
            body.halfExtents.set(2f, 0.5f, 2f);
            scene.add(body, 0f, 0f, 0f);
            scene.steps(1);
            ParticlePhysics hits = new ParticlePhysics(scene.physics, ~0);
            Vector3 point = new Vector3();
            Vector3 normal = new Vector3();
            assertThat(hits.hit(new Vector3(0f, 2f, 0f), new Vector3(1f, 0f, 0f), point, normal)).isTrue();
            assertThat(point.y).isCloseTo(0.5f, within(0.01f));
            assertThat(normal.y).isCloseTo(1f, within(0.01f));
            assertThat(hits.hit(new Vector3(0f, 2f, 0f), new Vector3(0f, 1f, 0f), point, normal)).isFalse();
        }
    }
}
