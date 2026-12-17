package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.Test;

/** Walls, corners and movement from outside (F3-064, criteria 6 and 7). */
class WallTest {

    @Test
    void itSlidesAlongAWallAndRestsInACorner() {
        try (Ground g = new Ground()) {
            g.floor();
            int wall = g.box(RigidBody.Type.STATIC, 10f, 2f, 0.5f, 0f, 2f, 3.5f);
            g.box(RigidBody.Type.STATIC, 0.5f, 2f, 10f, 6.5f, 2f, 0f);
            int hero = g.hero(0f, 0f, 0f);
            g.walk(hero, 0.6f, 0.8f);
            g.seconds(1f);
            assertThat(g.walker(hero).wall).isEqualTo(wall);
            assertThat(g.walker(hero).wallNormal.z).isCloseTo(-1f, within(0.01f));
            float x = g.pos(hero).x;
            g.seconds(0.5f);
            assertThat(g.pos(hero).x - x).as("3 m/s along the wall").isGreaterThan(1.2f);
            assertThat(g.pos(hero).z).isCloseTo(3f - 0.35f, within(0.01f));
            g.seconds(2f);
            Vector3 last = new Vector3(g.pos(hero));
            assertThat(last.x).isCloseTo(6f - 0.35f, within(0.01f));
            for (int i = 0; i < 120; i++) {
                g.step();
                assertThat(g.pos(hero).dst(last)).as("in the corner, step " + i).isLessThan(0.001f);
                last.set(g.pos(hero));
            }
            g.walk(hero, -1f, 0f);
            g.seconds(0.5f);
            assertThat(g.walker(hero).wallNormal.x).as("the corner is left").isCloseTo(0f, within(0.01f));
        }
    }

    @Test
    void aWallTakesTheSpeedAndTheEndOfItDoesNotGiveItBack() {
        try (Ground g = new Ground()) {
            g.floor();
            g.box(RigidBody.Type.STATIC, 2f, 2f, 0.5f, 0f, 2f, 1.5f);
            int hero = g.hero(0f, 0f, 0f);
            g.walk(hero, 0f, 1f);
            g.seconds(1f);
            assertThat(g.walker(hero).velocity.len()).isLessThan(0.7f);
            assertThat(g.walker(hero).wall).isNotEqualTo(World.NONE);
        }
    }

    @Test
    void takenMotionStopsAtTheWallAtAnyFacing() {
        for (int yaw = 0; yaw < 360; yaw += 30) {
            try (Ground g = new Ground()) {
                g.floor();
                g.box(RigidBody.Type.STATIC, 10f, 2f, 0.5f, 0f, 2f, 1.5f);
                int hero = g.hero(0f, 0f, 0f);
                g.at(hero).setRotation(yaw, 0f, 0f);
                g.step();
                for (int i = 0; i < 60; i++) {
                    g.walker(hero).takeMotion(0f, 0f, 0.1f, 0f);
                    g.step();
                    assertThat(g.pos(hero).z).as("facing " + yaw).isLessThan(1f - 0.35f + 0.005f);
                }
                assertThat(g.walker(hero).yaw - yaw).satisfiesAnyOf(d -> assertThat(d).isCloseTo(0f, within(0.1f)),
                        d -> assertThat(d).isCloseTo(-360f, within(0.1f)));
                double to = Math.toRadians(yaw);
                assertThat(g.pos(hero).x).as("along the wall, facing " + yaw)
                        .isCloseTo(6f * (float) Math.sin(to), within(0.05f));
                if (Math.cos(to) < -0.01) {
                    assertThat(g.pos(hero).z).isCloseTo(6f * (float) Math.cos(to), within(0.05f));
                }
            }
        }
    }

    @Test
    void takenMotionTurnsAndAddedMotionComesOnTop() {
        try (Ground g = new Ground()) {
            g.floor();
            int hero = g.hero(0f, 0f, 0f);
            g.step();
            for (int i = 0; i < 90; i++) {
                g.walker(hero).takeMotion(0f, 0f, 0f, 1f);
                g.step();
            }
            assertThat(g.walker(hero).yaw).isCloseTo(90f, within(0.01f));
            g.walker(hero).takeMotion(0f, 0f, 0.1f, 0f);
            g.step();
            assertThat(g.pos(hero).x).isCloseTo(0.1f, within(0.002f));
            g.seconds(0.5f);
            float x = g.pos(hero).x;
            g.walk(hero, 0f, 1f);
            g.seconds(0.5f);
            float z = g.pos(hero).z;
            for (int i = 0; i < 60; i++) {
                g.walker(hero).addMotion(0.02f, 0f, 0f);
                g.step();
            }
            assertThat(g.pos(hero).x - x).isCloseTo(1.2f, within(0.01f));
            assertThat(g.pos(hero).z - z).isCloseTo(5f, within(0.02f));
            assertThat(g.walker(hero).velocity.x).as("is no speed of its own").isCloseTo(0f, within(0.01f));
        }
    }

    @Test
    void itHitsItsHeadAndFalls() {
        try (Ground g = new Ground()) {
            g.floor();
            g.box(RigidBody.Type.STATIC, 3f, 0.5f, 3f, 0f, 2.5f, 0f);
            int hero = g.hero(0f, 0f, 0f);
            g.step();
            g.walker(hero).velocity.y = 10f;
            g.step();
            float top = 0f;
            for (int i = 0; i < 30; i++) {
                g.step();
                top = Math.max(top, g.pos(hero).y);
            }
            assertThat(top).isCloseTo(0.3f, within(0.02f));
            assertThat(g.walker(hero).grounded).isTrue();
        }
    }
}
