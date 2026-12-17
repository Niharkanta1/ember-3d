package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.physics.PathMover;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.Test;

/** Platforms carry and turn characters and give them their speed (F3-064, criteria 3 and 4). */
class PlatformRideTest {

    @Test
    void itStaysInItsPlaceOnAFerryAndALift() {
        try (Ground g = new Ground()) {
            int ferry = g.platform(0f, 0f, 0f, 9f, 0f, 0f);
            int lift = g.platform(20f, 0f, 0f, 0f, 7f, 0f);
            g.world.get(ferry, PathMover.class).speed = 4f;
            g.world.get(lift, PathMover.class).speed = 4f;
            int one = g.hero(0.4f, 0.1f, 0.3f);
            int two = g.hero(20.4f, 0.1f, 0.3f);
            for (int i = 0; i < 1200; i++) {
                g.step();
                assertThat(g.pos(one).dst(g.pos(ferry).x + 0.4f, 0.1f, 0.3f)).as("ferry, step " + i).isLessThan(0.02f);
                assertThat(g.pos(two).dst(20.4f, g.pos(lift).y + 0.1f, 0.3f)).as("lift, step " + i).isLessThan(0.02f);
                assertThat(g.walker(one).grounded && g.walker(two).grounded).as("step " + i).isTrue();
            }
            assertThat(g.sent(Landed.class)).isEmpty();
        }
    }

    @Test
    void aWheelCarriesItRoundAndTurnsIt() {
        try (Ground g = new Ground()) {
            int wheel = g.box(RigidBody.Type.KINEMATIC, 4f, 0.1f, 4f, 0f, 0f, 0f);
            g.world.add(wheel, new PathMover()).spin.set(0f, 60f, 0f);
            int hero = g.hero(2.5f, 0.1f, 0f);
            Vector3 place = new Vector3();
            Vector3 front = new Vector3();
            Vector3 wheelFront = new Vector3();
            for (int i = 0; i < 1200; i++) {   // more than three rounds
                g.step();
                g.at(wheel).rotation.transform(place.set(2.5f, 0.1f, 0f));
                assertThat(g.pos(hero).dst(place)).as("step " + i).isLessThan(0.02f);
            }
            g.at(hero).getForward(front);
            g.at(wheel).getForward(wheelFront);
            assertThat(front.dot(wheelFront)).isGreaterThan(0.9995f);
        }
    }

    @Test
    void aPlatformMovedByTheGameCarriesIt() {
        try (Ground g = new Ground()) {
            int deck = g.box(RigidBody.Type.KINEMATIC, 1.5f, 0.1f, 1.5f, 0f, 0f, 0f);
            int hero = g.hero(0f, 0.1f, 0f);
            g.step();
            for (int i = 1; i <= 600; i++) {
                g.pos(deck).set(2f * (float) Math.sin(i / 60f), 1f - (float) Math.cos(i / 40f), 0f);
                g.step();
                assertThat(g.pos(hero).dst(g.pos(deck).x, g.pos(deck).y + 0.1f, 0f)).as("step " + i).isLessThan(0.02f);
            }
        }
    }

    @Test
    void itKeepsTheSpeedWhenItWalksOff() {
        try (Ground g = new Ground()) {
            int ferry = g.platform(0f, 5f, 0f, 30f, 0f, 0f);
            g.world.get(ferry, PathMover.class).speed = 4f;
            int hero = g.hero(0f, 5.1f, 0f);
            int other = g.hero(-0.8f, 5.1f, 0f);
            g.walker(other).keepPlatformSpeed = false;
            g.seconds(2f);
            g.walk(hero, 0f, 1f);
            g.walk(other, 0f, 1f);
            g.seconds(0.5f);
            assertThat(g.walker(hero).grounded).isFalse();
            float x = g.pos(hero).x;
            float otherX = g.pos(other).x;
            g.seconds(0.4f);
            assertThat(g.pos(hero).x - x).isCloseTo(1.6f, within(0.05f));
            assertThat(g.pos(other).x - otherX).isCloseTo(0f, within(0.05f));
        }
    }

    @Test
    void itKeepsARisingLiftsSpeedWhenItLeaves() {
        try (Ground g = new Ground()) {
            int lift = g.platform(0f, 0f, 0f, 0f, 20f, 0f);
            g.world.get(lift, PathMover.class).speed = 4f;
            int hero = g.hero(0f, 0.1f, 0f);
            g.seconds(2f);
            float y = g.pos(hero).y;
            g.walker(hero).velocity.y = 6f;
            g.step();
            assertThat(g.walker(hero).grounded).isFalse();
            g.seconds(0.2f);
            // 10 m/s up at 25 m/s² for 0.217 s
            assertThat(g.pos(hero).y - y).isCloseTo(10f * 0.217f - 12.5f * 0.217f * 0.217f, within(0.1f));
        }
    }

    @Test
    void itLandsOnAMovingFerryAndGoesWithIt() {
        try (Ground g = new Ground()) {
            int ferry = g.platform(0f, 0f, 0f, 30f, 0f, 0f);
            g.world.get(ferry, PathMover.class).speed = 3f;
            g.seconds(1f);
            int hero = g.hero(g.pos(ferry).x + 0.5f, 0.6f, 0f);
            g.seconds(1f);
            float away = g.pos(hero).x - g.pos(ferry).x;
            g.seconds(2f);
            assertThat(g.walker(hero).ground).isEqualTo(ferry);
            assertThat(g.pos(hero).x - g.pos(ferry).x).isCloseTo(away, within(0.01f));
        }
    }
}
