package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Quick bodies and thin walls (F3-060, acceptance 5). */
class FastBodyTest {

    private static float thrown(boolean fast) {
        try (Scene scene = new Scene()) {
            scene.add(Scene.box(RigidBody.Type.STATIC, 0.05f, 5f, 5f), 10f, 0f, 0f);
            RigidBody ball = Scene.ball(0.1f);
            ball.fast = fast;
            ball.startVelocity.set(57f, 0f, 0f);
            int entity = scene.add(ball, 0f, 0f, 0f);
            return scene.seconds(1f).at(entity).position.x;
        }
    }

    @Test
    void aFastBodyStopsAtAThinWallAndAnotherPasses() {
        assertThat(thrown(true)).isLessThan(10f);
        assertThat(thrown(false)).isGreaterThan(20f);
    }
}
