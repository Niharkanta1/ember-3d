package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A body of several hulls: a table (F3-062, acceptance 4). */
class HullsTest {

    private final Models models = new Models();

    @AfterEach
    void free() {
        models.close();
    }

    private static RigidBody table(RigidBody.Type type) {
        RigidBody body = new RigidBody();
        body.type = type;
        body.shape = RigidBody.Shape.HULLS;
        body.model = "model.table";
        return body;
    }

    @Test
    void aTableStandsWithTheMassOfItsParts() {
        try (Scene scene = models.scene()) {
            scene.floor();
            int table = scene.add(table(RigidBody.Type.DYNAMIC), 0f, 0.05f, 0f);
            scene.seconds(3f);

            float volume = 1.4f * 0.08f * 1f + 4f * 0.08f * 0.72f * 0.08f;
            assertThat(scene.physics.getMass(table)).isCloseTo(volume * 500f, within(0.1f));
            assertThat(scene.at(table).position.y).isCloseTo(0f, within(0.015f));
            assertThat(scene.at(table).position.x).isCloseTo(0f, within(0.02f));
            assertThat(scene.physics.isAwake(table)).isFalse();
        }
    }

    @Test
    void aPushAtTheEdgeTipsItOver() {
        try (Scene scene = models.scene()) {
            scene.floor();
            int table = scene.add(table(RigidBody.Type.DYNAMIC), 0f, 0f, 0f);
            scene.seconds(1f);
            float mass = scene.physics.getMass(table);

            scene.physics.addImpulseAt(table, 0f, mass * 4f, 0f, 0f, 0.7f, 0.5f);
            scene.seconds(4f);

            Vector3 up = scene.at(table).rotation.transform(new Vector3(0f, 1f, 0f));
            assertThat(up.y).as("no longer upright").isLessThan(0.5f);
        }
    }

    @Test
    void aBallRollsUnderItAndACrateLiesOnIt() {
        try (Scene scene = models.scene()) {
            scene.floor();
            scene.add(table(RigidBody.Type.STATIC), 0f, 0f, 0f);
            RigidBody ball = Scene.ball(0.2f);
            ball.startVelocity.set(4f, 0f, 0f);
            ball.angularDamping = 0f;
            int rolling = scene.add(ball, -3f, 0.2f, 0f);
            int crate = scene.add(Scene.crate(), 0f, 1.5f, 0f);
            scene.seconds(2f);

            assertThat(scene.at(rolling).position.x).isGreaterThan(2f);
            assertThat(scene.at(crate).position.y).isCloseTo(0.8f + 0.3f, within(0.02f));
        }
    }

    @Test
    void hullsNeedAModel() {
        try (Scene scene = models.scene(); LogCapture log = LogCapture.start()) {
            RigidBody body = table(RigidBody.Type.STATIC);
            body.model = null;
            body.vertices = new float[12];
            scene.add(body, 0f, 0f, 0f);
            scene.steps(1);

            assertThat(log.messages()).hasSize(1);
            assertThat(log.messages().get(0)).contains("HULLS needs a model");
        }
    }
}
