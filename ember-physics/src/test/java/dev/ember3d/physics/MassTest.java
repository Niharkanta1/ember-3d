package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Mass, impulses, forces and the other numbers of a body (F3-060, acceptance 7). */
class MassTest {

    @Test
    void massFollowsDensityShapeAndScale() {
        try (Scene scene = new Scene()) {
            int crate = scene.add(Scene.crate(), 0f, 0f, 0f);
            assertThat(scene.physics.getMass(crate)).isCloseTo(0.6f * 0.6f * 0.6f * 500f, within(0.1f));
            int large = scene.add(Scene.crate(), 3f, 0f, 0f);
            scene.at(large).scale.set(2f, 1f, 3f);
            assertThat(scene.physics.getMass(large)).isCloseTo(6f * 108f, within(0.5f));
            int ball = scene.add(Scene.ball(0.5f), 6f, 0f, 0f);
            assertThat(scene.physics.getMass(ball)).isCloseTo((float) (Math.PI / 6 * 500), within(0.5f));
            RigidBody heavy = Scene.crate();
            heavy.mass = 12f;
            assertThat(scene.physics.getMass(scene.add(heavy, 9f, 0f, 0f))).isEqualTo(12f);
            assertThat(scene.physics.getMass(scene.floor())).isZero();
        }
    }

    @Test
    void anImpulseChangesTheVelocityByImpulseOverMass() {
        try (Scene scene = new Scene()) {
            RigidBody body = Scene.crate();
            body.mass = 4f;
            int crate = scene.add(body, 0f, 0f, 0f);
            scene.physics.addImpulse(crate, 8f, 0f, -4f);   // works on the line after add
            assertThat(scene.velocity(crate).epsilonEquals(2f, 0f, -1f, 1e-4f)).isTrue();
            scene.physics.addImpulseAt(crate, 0f, 4f, 0f, 0.3f, 0f, 0f);
            assertThat(scene.velocity(crate).y).isCloseTo(1f, within(1e-4f));
            assertThat(scene.physics.getSpin(crate, new Vector3()).z).as("hit at its right side").isGreaterThan(10f);
        }
    }

    @Test
    void aForceActsForOneStep() {
        try (Scene scene = new Scene()) {
            scene.physics.setGravity(0f, 0f, 0f);
            RigidBody body = Scene.crate();
            body.mass = 2f;
            body.linearDamping = 0f;
            int crate = scene.add(body, 0f, 0f, 0f);
            scene.physics.addForce(crate, 120f, 0f, 0f);
            assertThat(scene.steps(1).velocity(crate).x).isCloseTo(1f, within(1e-3f));
            assertThat(scene.steps(5).velocity(crate).x).isCloseTo(1f, within(1e-3f));
        }
    }

    @Test
    void gravityScaleStartValuesAndBounceWork() {
        try (Scene scene = new Scene()) {
            scene.floor();
            RigidBody floating = Scene.crate();
            floating.gravityScale = 0f;
            floating.startVelocity.set(1f, 0f, 0f);
            floating.startSpin.set(0f, 180f, 0f);
            int floats = scene.add(floating, 0f, 5f, 0f);
            assertThat(scene.physics.getSpin(floats, new Vector3()).y).isCloseTo(180f, within(0.01f));
            RigidBody rubber = Scene.ball(0.3f);
            rubber.bounce = 0.8f;
            int bounces = scene.add(rubber, 3f, 3f, 0f);
            float top = 0f;
            boolean landed = false;
            for (int i = 0; i < 120; i++) {
                scene.steps(1);
                landed |= scene.at(bounces).position.y < 0.4f;
                top = landed ? Math.max(top, scene.at(bounces).position.y) : 0f;
            }
            assertThat(scene.at(floats).position.y).isEqualTo(5f);
            assertThat(scene.at(floats).position.x).isBetween(1.8f, 2f);
            assertThat(top).as("comes back to 0.64 of the height").isBetween(1.5f, 2.5f);
        }
    }

    @Test
    void pushingStaticAndKinematicBodiesDoesNothing() {
        try (Scene scene = new Scene()) {
            int floor = scene.floor();
            int lift = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 1f, 1f, 1f), 0f, 3f, 0f);
            for (int body : new int[] {floor, lift}) {
                scene.physics.addImpulse(body, 100f, 100f, 100f);
                scene.physics.addForce(body, 100f, 100f, 100f);
                scene.physics.setVelocity(body, 1f, 1f, 1f);
                scene.physics.setSpin(body, 1f, 1f, 1f);
                scene.physics.wake(body);
                assertThat(scene.velocity(body).len()).isZero();
            }
            scene.seconds(1f);
            assertThat(scene.at(lift).position.y).isEqualTo(3f);
        }
    }
}
