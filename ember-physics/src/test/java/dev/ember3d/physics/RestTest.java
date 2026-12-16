package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** Bodies fall, land at the right height and sleep (F3-060, acceptance 1 and 2). */
class RestTest {

    @Test
    void everyShapeComesToRestOnABoxAndOnAMesh() {
        for (RigidBody ground : new RigidBody[] {Scene.box(RigidBody.Type.STATIC, 20f, 0.5f, 20f),
                Scene.ground(true)}) {
            try (Scene scene = new Scene()) {
                boolean mesh = ground.shape == RigidBody.Shape.MESH;
                scene.add(ground, 0f, mesh ? 0f : -0.5f, 0f);
                RigidBody upright = Scene.capsule();
                upright.lockRotation = true;
                int crate = scene.add(Scene.crate(), -4f, 2f, 0.5f);
                int ball = scene.add(Scene.ball(0.4f), -2f, 2f, 0.5f);
                int capsule = scene.add(upright, 0f, 2f, 0.5f);
                int hull = scene.add(Scene.hull(), 2f, 2f, 0.5f);

                scene.seconds(5f);

                assertThat(scene.at(crate).position.y).as("crate, mesh " + mesh).isCloseTo(0.3f, within(0.02f));
                assertThat(scene.at(ball).position.y).as("ball, mesh " + mesh).isCloseTo(0.4f, within(0.02f));
                assertThat(scene.at(capsule).position.y).as("capsule, mesh " + mesh).isCloseTo(0.5f, within(0.02f));
                assertThat(scene.at(hull).position.y).as("hull, mesh " + mesh).isCloseTo(0.25f, within(0.02f));
                assertThat(scene.at(capsule).getUp(new Vector3()).y).as("locked").isCloseTo(1f, within(1e-4f));
                assertThat(scene.physics.awakeCount()).as("awake, mesh " + mesh).isZero();
            }
        }
    }

    @Test
    void offsetPutsTheShapeBesideTheEntity() {
        try (Scene scene = new Scene()) {
            scene.floor();
            RigidBody body = Scene.crate();   // a crate whose model has its origin at the bottom
            body.offset.set(0f, 0.3f, 0f);
            int crate = scene.add(body, 0f, 1f, 0f);
            int doubled = scene.add(copyWithOffset(), 3f, 2f, 0f);
            scene.at(doubled).scale.set(2f, 2f, 2f);

            scene.seconds(3f);

            assertThat(scene.at(crate).position.y).isCloseTo(0f, within(0.02f));
            assertThat(scene.at(doubled).position.y).as("offset and size scaled").isCloseTo(0f, within(0.02f));
        }
    }

    private static RigidBody copyWithOffset() {
        RigidBody body = Scene.crate();
        body.offset.set(0f, 0.3f, 0f);
        return body;
    }

    @Test
    void aMixedHeapOnUnevenGroundFallsAsleepAndNothingFallsThrough() {
        try (Scene scene = new Scene()) {
            scene.add(Scene.ground(false), 0f, 0f, 0f);
            int[] heap = scene.heap(false);
            for (int s = 0; s < 1200; s++) {
                scene.steps(1);
                for (int entity : heap) {
                    Transform t = scene.at(entity);
                    boolean above = Math.max(Math.abs(t.position.x), Math.abs(t.position.z)) < 11.9f;
                    assertThat(above && t.position.y < -1f).as("fell through at step " + s).isFalse();
                }
            }
            assertThat(scene.physics.awakeCount()).as("awake after 20 s").isLessThanOrEqualTo(10);
        }
    }

    @Test
    void aHeapOfBoxesOnFlatGroundIsAsleepAfterTenSeconds() {
        try (Scene scene = new Scene()) {
            scene.add(Scene.ground(true), 0f, 0f, 0f);
            scene.heap(true);
            assertThat(scene.seconds(10f).physics.awakeCount()).isZero();
        }
    }

    @Test
    void bodiesBelowTheFallLimitStop() {
        PhysicsConfig config = new PhysicsConfig();
        config.fallLimit = -10f;
        try (Scene scene = new Scene(config)) {
            int crate = scene.add(Scene.crate(), 0f, 0f, 0f);
            scene.seconds(3f);
            assertThat(scene.physics.isAwake(crate)).isFalse();
            assertThat(scene.at(crate).position.y).isBetween(-11f, -10f);
        }
    }

    @Test
    void whatRestsOnARemovedBodyFalls() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int shelf = scene.add(Scene.box(RigidBody.Type.STATIC, 1f, 0.1f, 1f), 0f, 2f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 2.5f, 0f);
            scene.seconds(3f);
            assertThat(scene.physics.isAwake(crate)).isFalse();

            scene.world.destroy(shelf);

            assertThat(scene.seconds(3f).at(crate).position.y).isCloseTo(0.3f, within(0.02f));
        }
    }
}
