package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Bodies the game moves push and carry others (F3-060, acceptance 3). */
class KinematicTest {

    @Test
    void aKinematicBodyPushesADynamicOne() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int pusher = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 0.5f, 0.5f, 0.5f), -2f, 0.5f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 0.3f, 0f);
            scene.seconds(3f);
            assertThat(scene.physics.isAwake(crate)).as("at rest before the push").isFalse();
            for (int i = 0; i < 180; i++) {
                scene.at(pusher).position.x += 2f * Scene.STEP;
                scene.steps(1);
            }
            assertThat(scene.at(pusher).position.x).as("the game's own").isCloseTo(4f, within(1e-3f));
            assertThat(scene.at(crate).position.x).as("in front of it").isGreaterThan(4.7f);
            assertThat(scene.velocity(pusher).x).isCloseTo(2f, within(0.01f));
            scene.steps(1);
            assertThat(scene.velocity(pusher).len()).as("stands when the game stops moving it").isZero();
        }
    }

    @Test
    void aKinematicBodyCarriesWhatSleepsOnIt() {
        try (Scene scene = new Scene()) {
            int lift = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 1f, 0.1f, 1f), 0f, 0f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 0.45f, 0f);
            scene.seconds(3f);
            assertThat(scene.physics.awakeCount()).as("both asleep").isZero();
            for (int i = 0; i < 120; i++) {   // moved as UPDATE code does: before the step stores the previous pose
                scene.at(lift).position.y -= 1f * Scene.STEP;
                scene.at(lift).position.x += 1f * Scene.STEP;
                scene.steps(1);
            }
            assertThat(scene.at(crate).position.y).isCloseTo(-2f + 0.4f, within(0.05f));
            assertThat(scene.at(crate).position.x).isCloseTo(2f, within(0.35f));   // slides at the sudden start
        }
    }

    @Test
    void teleportingPlacesAndDoesNotPush() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int mover = scene.add(Scene.box(RigidBody.Type.KINEMATIC, 0.5f, 0.5f, 0.5f), -2f, 0.5f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 0.3f, 0f);
            scene.seconds(2f);

            scene.at(mover).teleport(2f, 0.5f, 0f);   // past the crate
            scene.seconds(1f);

            assertThat(scene.at(crate).position.dst(new Vector3(0f, 0.3f, 0f))).isLessThan(0.02f);
            scene.at(mover).position.set(1.4f, 0.5f, 0f);   // moved, so it pushes from where it was put
            assertThat(scene.steps(1).velocity(mover).x).isCloseTo(-0.6f / Scene.STEP, within(0.1f));
        }
    }
}
