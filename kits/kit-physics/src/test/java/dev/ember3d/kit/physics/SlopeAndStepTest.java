package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.physics.CapsuleBody;
import dev.ember3d.physics.RigidBody;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Slopes and steps (F3-064, criteria 1 and 2). */
class SlopeAndStepTest {

    @Test
    void itStandsOnTheFloorWithItsFeetAndWalksAtItsSpeed() {
        try (Ground g = new Ground()) {
            g.floor();
            int hero = g.hero(0f, 0f, 0f);
            g.seconds(1f);
            assertThat(g.pos(hero).y).isCloseTo(0f, within(0.005f));
            assertThat(g.walker(hero).grounded).isTrue();
            g.walk(hero, 0f, 1f);
            g.seconds(1f);
            float z = g.pos(hero).z;
            g.seconds(2f);
            assertThat(g.pos(hero).z - z).isCloseTo(10f, within(0.02f));
            assertThat(g.walker(hero).yaw).isCloseTo(0f, within(0.01f));
            assertThat(g.sent(Landed.class)).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {20f, 45f})
    void itWalksUpAndDownAsFastAsOnTheFloorAndStaysOnTheGround(float degrees) {
        try (Ground g = new Ground()) {
            g.floor();
            g.ramp(degrees);
            int hero = g.hero(0f, 0f, 0f);
            g.walk(hero, 0f, 1f);
            g.seconds(1.5f);
            Vector3 from = new Vector3(g.pos(hero));
            assertThat(from.y).isGreaterThan(0.5f);
            for (int i = 0; i < 48; i++) {
                g.step();
                assertThat(g.walker(hero).grounded).as("up, step " + i).isTrue();
            }
            assertThat(g.pos(hero).dst(from)).as("0.8 s up").isCloseTo(4f, within(0.1f));
            g.walk(hero, 0f, -1f);
            g.seconds(0.3f);
            from.set(g.pos(hero));
            for (int i = 0; i < 30; i++) {
                g.step();
                assertThat(g.walker(hero).grounded).as("down, step " + i).isTrue();
            }
            assertThat(g.pos(hero).dst(from)).as("0.5 s down").isCloseTo(2.5f, within(0.1f));
            g.seconds(2f);
            assertThat(g.pos(hero).y).isCloseTo(0f, within(0.01f));
            assertThat(g.sent(Landed.class)).isEmpty();
        }
    }

    @Test
    void itDoesNotClimbSixtyDegreesAndSlidesDownThem() {
        try (Ground g = new Ground()) {
            g.floor();
            g.ramp(60f);
            int hero = g.hero(0f, 0f, 0f);
            g.walk(hero, 0f, 1f);
            float top = 0f;
            for (int i = 0; i < 300; i++) {
                g.step();
                top = Math.max(top, g.pos(hero).y);
            }
            assertThat(top).isLessThan(0.3f);
            g.world.destroy(hero);
            int high = g.hero(0f, 6f, 6f);
            g.seconds(3f);
            assertThat(g.pos(high).y).as("slid down").isLessThan(0.3f);
            assertThat(g.pos(high).z).isLessThan(5f);
        }
    }

    @Test
    void itStandsStillOnThirtyDegreesForAMinute() {
        try (Ground g = new Ground()) {
            g.ramp(30f);
            int hero = g.hero(0f, 3f, 7f);
            g.seconds(2f);
            Vector3 from = new Vector3(g.pos(hero));
            assertThat(g.walker(hero).grounded).isTrue();
            g.seconds(60f);
            assertThat(g.pos(hero).dst(from)).isLessThan(0.005f);
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {0.2f, 0.35f, 0.5f})
    void itTakesStepsUpToItsStepHeight(float height) {
        try (Ground g = new Ground()) {
            g.floor();
            g.box(RigidBody.Type.STATIC, 3f, height / 2f, 3f, 0f, height / 2f, 6f);
            int hero = g.hero(0f, 0f, 0f);
            g.walk(hero, 0f, 1f);
            g.seconds(1.4f);
            if (height > 0.4f) {
                assertThat(g.pos(hero).y).isCloseTo(0f, within(0.02f));
                assertThat(g.pos(hero).z).isLessThan(2.7f);
                return;
            }
            assertThat(g.pos(hero).y).isCloseTo(height, within(0.01f));
            g.seconds(1f);
            assertThat(g.pos(hero).y).as("down again").isCloseTo(0f, within(0.01f));
            assertThat(g.sent(Landed.class)).as("without falling").isEmpty();
        }
    }

    @Test
    void itRunsUpAndDownStairsWithoutLeavingThem() {
        try (Ground g = new Ground()) {
            g.floor();
            for (int i = 0; i < 12; i++) {   // up to 2.4 m and down again
                float height = 0.2f * (i + 1);
                g.box(RigidBody.Type.STATIC, 2f, height / 2f, 0.15f, 0f, height / 2f, 3f + i * 0.3f);
                g.box(RigidBody.Type.STATIC, 2f, height / 2f, 0.15f, 0f, height / 2f, 9.9f - i * 0.3f);
            }
            int hero = g.hero(0f, 0f, 0f);
            g.walk(hero, 0f, 1f);
            float top = 0f;
            int steps = 0;
            while (g.pos(hero).z < 11f && steps < 600) {
                g.step();
                steps++;
                top = Math.max(top, g.pos(hero).y);
                assertThat(g.walker(hero).grounded).as("at z " + g.pos(hero).z).isTrue();
            }
            assertThat(top).isCloseTo(2.4f, within(0.02f));
            assertThat(steps).as("a run of 11 m over 2.4 m").isLessThan(240);
        }
    }

    /** It stops anywhere on the stairs, on the edge of a step too, goes sideways, and must still get up and down. */
    @ParameterizedTest
    @CsvSource({"0.2, 0.3", "0.25, 0.375", "0.3, 0.3", "0.15, 0.5"})
    void itGoesOnFromEveryPlaceOnStairs(float rise, float depth) {
        List<String> stuck = new ArrayList<>();
        try (Ground g = new Ground()) {
            g.floor();
            for (int i = 0; i < 16; i++) {
                float top = rise * (i + 1);
                g.box(RigidBody.Type.STATIC, 2f, top / 2f, depth / 2f, 0f, top / 2f, 3f + i * depth);
            }
            int hero = g.hero(0f, 0f, 0f);
            for (float z = 3f + 2f * depth; z < 3f + 5f * depth; z += 0.02f) {
                for (int side = -1; side <= 1; side++) {
                    for (int way = -1; way <= 1; way += 2) {
                        g.walk(hero, 0f, 0f);
                        g.at(hero).teleport(0f, rise * ((z - 3f) / depth + 1.5f) + 0.1f, z);
                        g.seconds(0.4f);
                        g.walk(hero, side, 0f);
                        g.seconds(0.2f);
                        Vector3 from = new Vector3(g.pos(hero));
                        g.walk(hero, 0f, way);
                        g.seconds(0.5f);
                        if ((g.pos(hero).z - from.z) * way < 1f) {
                            stuck.add("from " + from + " after going " + side + " sideways, " + way + " along, to "
                                    + g.pos(hero));
                        }
                    }
                }
            }
        }
        assertThat(stuck).isEmpty();
    }

    @Test
    void itWalksOverTheEdgesInsideAMesh() {
        try (Ground g = new Ground()) {
            int ground = g.world.create();
            g.world.add(ground, new dev.ember3d.ecs.Transform());
            RigidBody body = g.world.add(ground, new RigidBody());
            body.shape = RigidBody.Shape.MESH;
            body.vertices = new float[41 * 41 * 3];
            body.indices = new int[40 * 40 * 6];
            int n = 0;
            for (int i = 0; i <= 40; i++) {
                for (int j = 0; j <= 40; j++) {
                    body.vertices[n++] = (i - 20) * 0.5f;
                    body.vertices[n++] = 0f;
                    body.vertices[n++] = (j - 20) * 0.5f;
                }
            }
            n = 0;
            for (int i = 0; i < 40; i++) {
                for (int j = 0; j < 40; j++) {
                    int a = i * 41 + j;
                    for (int index : new int[] {a, a + 1, a + 42, a, a + 42, a + 41}) {
                        body.indices[n++] = index;
                    }
                }
            }
            int hero = g.hero(-7f, 0f, -6.6f);
            g.walk(hero, 0.8f, 0.6f);
            g.seconds(0.5f);
            Vector3 last = new Vector3(g.pos(hero));
            for (int i = 0; i < 120; i++) {
                g.step();
                assertThat(g.pos(hero).dst(last)).as("step " + i).isCloseTo(5f / 60f, within(0.003f));
                assertThat(g.pos(hero).y).isCloseTo(0f, within(0.005f));
                last.set(g.pos(hero));
            }
        }
    }

    @Test
    void itWalksOffAnEdgeAndFalls() {
        try (Ground g = new Ground()) {
            g.floor();
            g.box(RigidBody.Type.STATIC, 1f, 1f, 1f, 0f, 1f, 0f);
            int hero = g.hero(0f, 2f, 0f);
            g.walk(hero, 0f, 1f);
            g.seconds(2f);
            assertThat(g.pos(hero).y).isCloseTo(0f, within(0.01f));
            assertThat(g.sent(Landed.class)).hasSize(1);
            // 2 m at 25 m/s²: 10 m/s
            assertThat(g.sent(Landed.class).get(0).speed()).isCloseTo(10f, within(0.6f));
        }
    }

    @Test
    void itIsStoppedBelowTheFallLimit() {
        try (Ground g = new Ground()) {
            g.box(RigidBody.Type.STATIC, 1f, 1f, 1f, 50f, 1f, 0f);
            int hero = g.hero(0f, -90f, 0f);
            g.world.get(hero, CapsuleBody.class).radius = 0.35f;
            g.seconds(10f);
            assertThat(g.pos(hero).y).isBetween(-1001f, -90f);
        }
    }
}
