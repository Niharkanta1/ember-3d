package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.animation.RootMotion;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** What a clip's movement does with walls, slopes and edges (F3-068, criterion 4); the clip itself is played here. */
class RootMotionMoveTest {

    private final Ground g = new Ground();

    @AfterEach
    void close() {
        g.close();
    }

    /** A step as {@code RootMotionSystem} writes it: so many metres a step. */
    private RootMotion clip(int hero, float x, float y, float z, float turn) {
        RootMotion motion = g.world.get(hero, RootMotion.class);
        if (motion == null) {
            motion = g.world.add(hero, new RootMotion());
        }
        motion.active = true;
        motion.step.set(x, y, z);
        motion.turn = turn;
        return motion;
    }

    private int hero(float x, float y, float z) {
        int hero = g.hero(x, y, z);
        g.seconds(0.2f);
        return hero;
    }

    @Test
    void onFlatGroundItGoesExactlyAsFarAndWalksOnAfterwards() {
        g.floor();
        int hero = hero(0f, 0f, 0f);
        g.walk(hero, 1f, 0f);   // the stick does not count while the clip plays
        RootMotion motion = clip(hero, 0f, 0f, 0.05f, 0f);
        for (int i = 0; i < 24; i++) {
            g.step();
        }
        assertThat(g.pos(hero).z).isCloseTo(1.2f, within(0.001f));
        assertThat(g.pos(hero).x).isCloseTo(0f, within(0.001f));
        assertThat(g.walker(hero).grounded).isTrue();
        motion.active = false;
        g.seconds(0.5f);
        assertThat(g.pos(hero).x).isGreaterThan(0.5f);
    }

    @Test
    void itEndsAtAWallAndSlidesAlongOne() {
        g.floor();
        g.box(RigidBody.Type.STATIC, 10f, 2f, 0.5f, 0f, 2f, 2f);   // its face is at z = 1.5
        int hero = hero(0f, 0f, 0f);
        float radius = g.world.get(hero, dev.ember3d.physics.CapsuleBody.class).radius;
        clip(hero, 0f, 0f, 0.1f, 0f);
        for (int i = 0; i < 40; i++) {
            g.step();
        }
        assertThat(g.pos(hero).z).isBetween(1.5f - radius - 0.05f, 1.5f - radius + 0.01f);
        clip(hero, 0.05f, 0f, 0.05f, 0f);
        for (int i = 0; i < 40; i++) {
            g.step();
        }
        assertThat(g.pos(hero).x).isGreaterThan(1.5f);
        assertThat(g.pos(hero).z).isLessThan(1.5f - radius + 0.01f);
    }

    @Test
    void itFollowsASlopeUpAndDown() {
        g.floor();
        g.ramp(30f);
        int hero = hero(0f, 0f, 3f);
        clip(hero, 0f, 0f, 0.05f, 0f);
        for (int i = 0; i < 100; i++) {
            g.step();
            assertThat(g.walker(hero).grounded).as("step " + i).isTrue();
        }
        assertThat(g.pos(hero).y).isGreaterThan(1.2f);
        clip(hero, 0f, 0f, -0.05f, 0f);
        for (int i = 0; i < 120; i++) {
            g.step();
            assertThat(g.walker(hero).grounded).as("step " + i).isTrue();
        }
        assertThat(g.pos(hero).y).isCloseTo(0f, within(0.05f));
    }

    @Test
    void overAnEdgeItFallsUnlessTheClipHasTheHeight() {
        g.box(RigidBody.Type.STATIC, 2f, 0.5f, 2f, 0f, -0.5f, 0f);
        int hero = hero(0f, 0f, 1f);
        clip(hero, 0f, 0f, 0.05f, 0f);
        for (int i = 0; i < 60; i++) {
            g.step();
        }
        assertThat(g.pos(hero).z).as("rounding the edge costs a little").isCloseTo(4f, within(0.03f));
        assertThat(g.pos(hero).y).as("gravity went on").isLessThan(-1f);
        int climber = hero(0f, 0f, 0f);
        clip(climber, 0f, 0.02f, 0f, 0f).vertical = true;
        for (int i = 0; i < 50; i++) {
            g.step();
        }
        assertThat(g.pos(climber).y).isCloseTo(1f, within(0.02f));
    }

    @Test
    void itTurnsTheCharacterAndACallOfTheGameWins() {
        g.floor();
        int hero = hero(0f, 0f, 0f);
        clip(hero, 0f, 0f, 0f, 3f);
        for (int i = 0; i < 30; i++) {
            g.step();
        }
        assertThat(g.walker(hero).yaw).isCloseTo(90f, within(0.01f));
        clip(hero, 0f, 0f, 0.05f, 0f);
        for (int i = 0; i < 20; i++) {
            g.step();
        }
        assertThat(g.pos(hero).x).as("forward is +X now").isCloseTo(1f, within(0.001f));
        for (int i = 0; i < 20; i++) {
            g.walker(hero).takeMotion(0f, 0f, -0.05f, 0f);
            g.step();
        }
        assertThat(g.pos(hero).x).isCloseTo(0f, within(0.002f));
    }
}
