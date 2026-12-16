package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** Transform and body follow each other (F3-060, acceptance 6). */
class TransformSyncTest {

    @Test
    void writingTheTransformMovesAndWakesTheBodyAndKeepsItsVelocity() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int crate = scene.add(Scene.crate(), 0f, 1f, 0f);
            scene.seconds(3f);
            assertThat(scene.physics.isAwake(crate)).isFalse();

            scene.at(crate).teleport(5f, 4f, 2f);
            scene.steps(1);

            assertThat(scene.physics.isAwake(crate)).isTrue();
            assertThat(scene.at(crate).position.x).isCloseTo(5f, within(1e-3f));
            assertThat(scene.at(crate).position.y).isCloseTo(4f, within(0.02f));
            scene.physics.setVelocity(crate, 3f, 0f, 0f);
            scene.at(crate).teleport(0f, 8f, 0f);
            assertThat(scene.steps(1).velocity(crate).x).isCloseTo(3f, within(0.05f));
        }
    }

    @Test
    void turningTheTransformTurnsTheBody() {
        try (Scene scene = new Scene()) {
            scene.physics.setGravity(0f, 0f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 0f, 0f);
            scene.steps(2);
            scene.at(crate).setRotation(90f, 0f, 0f);
            scene.steps(5);
            assertThat(scene.at(crate).getForward(new Vector3()).x).isCloseTo(1f, within(1e-3f));
        }
    }

    @Test
    void aChildEntityFallsInTheWorldAndLandsAtTheRightPlace() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int parent = scene.world.create();
            Transform p = scene.world.add(parent, new Transform());
            p.teleport(4f, 2f, -3f).setRotation(90f, 0f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 0f, 0f);
            scene.world.transforms().setParent(crate, parent, false);
            scene.at(crate).teleport(1f, 1f, 0f);
            Vector3 start = scene.world.transforms().getWorldPosition(crate, new Vector3());

            scene.seconds(3f);

            Vector3 end = scene.world.transforms().getWorldPosition(crate, new Vector3());
            assertThat(end.y).isCloseTo(0.3f, within(0.02f));
            assertThat(end.x).isCloseTo(start.x, within(0.02f));
            assertThat(end.z).isCloseTo(start.z, within(0.02f));
            assertThat(scene.physics.isAwake(crate)).as("rounding does not keep it awake").isFalse();
        }
    }

    @Test
    void staticBodiesMoveOnlyWithRefresh() {
        try (Scene scene = new Scene()) {
            int floor = scene.floor();
            int crate = scene.add(Scene.crate(), 0f, 0.3f, 0f);
            scene.seconds(2f);
            scene.at(floor).teleport(0f, -2.5f, 0f);
            assertThat(scene.seconds(1f).at(crate).position.y).isCloseTo(0.3f, within(0.02f));
            scene.physics.refresh(floor);
            assertThat(scene.seconds(3f).at(crate).position.y).isCloseTo(-1.7f, within(0.02f));
        }
    }

    @Test
    void refreshRebuildsAndKeepsTheVelocity() {
        try (Scene scene = new Scene()) {
            int crate = scene.add(Scene.crate(), 0f, 0f, 0f);
            scene.physics.setVelocity(crate, 1f, 2f, 3f);
            scene.physics.setSpin(crate, 0f, 90f, 0f);
            float mass = scene.physics.getMass(crate);
            scene.world.get(crate, RigidBody.class).halfExtents.scl(2f);

            scene.physics.refresh(crate);

            assertThat(scene.physics.getMass(crate)).isCloseTo(8f * mass, within(0.1f));
            assertThat(scene.velocity(crate).epsilonEquals(1f, 2f, 3f, 1e-4f)).isTrue();
            assertThat(scene.physics.getSpin(crate, new Vector3()).y).isCloseTo(90f, within(0.01f));
            assertThat(scene.physics.bodyCount()).isEqualTo(1);
        }
    }
}
