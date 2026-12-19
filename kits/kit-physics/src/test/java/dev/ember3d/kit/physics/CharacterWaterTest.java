package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.MathUtils;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.Jump;
import dev.ember3d.physics.EnteredWater;
import dev.ember3d.physics.LeftWater;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.physics.Water;
import org.junit.jupiter.api.Test;

/** Characters at and in water (F3-082, criteria 2 and 3). */
class CharacterWaterTest {

    /** Water over everything from y = -1 up to {@code level}. */
    private static int water(Ground g, float level) {
        int e = g.world.create();
        float half = (level + 1f) / 2f;
        g.world.add(e, new Transform()).teleport(0f, level - half, 0f);
        g.world.add(e, new Water()).halfExtents.set(40f, half, 40f);
        return e;
    }

    @Test
    void fiveWalksDownAShoreNeverGoDeeperThanDeep() {
        for (int walk = 0; walk < 5; walk++) {
            try (Ground g = new Ground()) {
                g.floor();
                g.ramp(20f);   // from 0 at z = 4 up to 4.1 m at z = 15.3
                int water = water(g, 3f);
                g.world.get(water, Water.class).deep = 0.9f;
                int hero = g.hero(0f, 3.7f, 14f);
                float angle = (walk - 2) * 12f;
                g.walk(hero, MathUtils.sinDeg(angle), -MathUtils.cosDeg(angle));
                float deepest = 0f;
                for (int i = 0; i < 300; i++) {
                    g.step();
                    if (Math.abs(g.pos(hero).x) < 2.5f) {   // the ramp has edges to fall from
                        deepest = Math.max(deepest, 3f - g.pos(hero).y);
                    } else {
                        g.walk(hero, 0f, -1f);
                    }
                }
                assertThat(deepest).as("walk %d", walk).isBetween(0.6f, 0.9f);
                g.walk(hero, 0f, 1f);
                g.seconds(2f);
                assertThat(g.pos(hero).y).as("back on the land").isGreaterThan(3f);
                assertThat(g.sent(EnteredWater.class)).hasSize(1);
                assertThat(g.sent(EnteredWater.class).get(0).speed()).isCloseTo(5f, within(0.5f));
                assertThat(g.sent(LeftWater.class)).containsExactly(new LeftWater(hero));
            }
        }
    }

    @Test
    void wadingThroughSixtyCentimetresHalvesItsSpeed() {
        try (Ground g = new Ground()) {
            g.floor();
            water(g, 0.6f);
            int hero = g.hero(-5f, 0f, 0f);
            g.walk(hero, 1f, 0f);
            g.seconds(1f);
            float x = g.pos(hero).x;
            g.seconds(2f);
            assertThat((g.pos(hero).x - x) / 2f).isCloseTo(2.5f, within(0.06f));
        }
    }

    @Test
    void itJumpsOutOfShallowWater() {
        try (Ground g = new Ground()) {
            g.floor();
            water(g, 0.5f);
            Abler a = new Abler(g, 0f, 0f, 0f);
            a.with(new Jump());
            g.seconds(0.5f);
            a.press();
            assertThat(a.until(() -> a.at().y > 0.8f, 1f)).isTrue();
            assertThat(a.until(() -> a.at().y < 0.01f, 2f)).isTrue();
            g.seconds(0.2f);
            assertThat(g.sent(LeftWater.class)).hasSize(1);
            assertThat(g.sent(EnteredWater.class)).hasSize(2);
        }
    }

    @Test
    void whoLandsInDeepWaterWalksOut() {
        try (Ground g = new Ground()) {
            g.floor();
            g.ramp(20f);
            water(g, 2f);
            int hero = g.hero(0f, 0f, 1f);
            g.walk(hero, 0f, 1f);
            g.seconds(8f);
            assertThat(g.pos(hero).y).isGreaterThan(2f);
        }
    }

    @Test
    void aBridgeOverDeepWaterIsDry() {
        try (Ground g = new Ground()) {
            g.floor();
            water(g, 2f);
            g.box(RigidBody.Type.STATIC, 10f, 0.2f, 1f, 0f, 2.8f, 0f);
            int hero = g.hero(-8f, 3f, 0f);
            g.walk(hero, 1f, 0f);
            g.seconds(2f);
            assertThat(g.pos(hero).x).isCloseTo(2f, within(0.4f));
            g.walk(hero, 0f, 1f);
            g.seconds(2f);
            assertThat(g.pos(hero).y).as("it does not walk off into the deep").isCloseTo(3f, within(0.05f));
            assertThat(g.sent(EnteredWater.class)).isEmpty();
        }
    }
}
