package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.physics.RigidBody;
import org.junit.jupiter.api.Test;

/** Pushing bodies and being in their way (F3-064, criterion 5). */
class PushTest {

    @Test
    void itPushesALightCrateAndNotAHeavyOne() {
        try (Ground g = new Ground()) {
            g.floor();
            int light = g.crate(60f, 0f, 2f);
            int heavy = g.crate(200f, 6f, 2f);
            int one = g.hero(0.1f, 0f, 0f);   // not quite in the middle
            int two = g.hero(6f, 0f, 0f);
            g.seconds(0.5f);
            g.walk(one, 0f, 1f);
            g.walk(two, 0f, 1f);
            float fastest = 0f;
            Vector3 up = new Vector3();
            for (int i = 0; i < 180; i++) {
                g.step();
                fastest = Math.max(fastest, g.physics.getVelocity(light, up).len());
                assertThat(g.at(light).getUp(up).y).as("upright, step " + i).isGreaterThan(0.995f);
            }
            assertThat(g.pos(light).z).isGreaterThan(6f);
            assertThat(fastest).as("is not shot away").isLessThan(5.5f);
            assertThat(g.pos(heavy).z).isCloseTo(2f, within(0.02f));
            assertThat(g.pos(two).z).isCloseTo(2f - 0.4f - 0.35f, within(0.03f));
            assertThat(g.walker(two).wall).isEqualTo(heavy);
            g.walk(one, 0f, 0f);
            g.seconds(1f);
            assertThat(g.physics.getVelocity(light, up).len()).isLessThan(0.05f);
        }
    }

    @Test
    void itsWeightPressesOnWhatItStandsOn() {
        try (Ground g = new Ground()) {
            g.floor();
            int plank = g.box(RigidBody.Type.DYNAMIC, 0.4f, 0.05f, 2f, 0f, 0.35f, 0f);
            g.world.get(plank, RigidBody.class).mass = 20f;
            g.box(RigidBody.Type.STATIC, 0.4f, 0.15f, 0.1f, 0f, 0.15f, 0f);   // a seesaw
            int hero = g.hero(0f, 0.4f, 1.5f);
            g.seconds(1.5f);
            assertThat(g.pos(hero).y).isLessThan(0.2f);
            assertThat(g.at(plank).getForward(new Vector3()).y).isLessThan(-0.05f);
        }
    }

    @Test
    void aThrownCrateBouncesOffIt() {
        try (Ground g = new Ground()) {
            g.floor();
            int hero = g.hero(0f, 0f, 0f);
            int crate = g.crate(40f, 0f, 3f);
            g.world.get(crate, RigidBody.class).startVelocity.set(0f, 2f, -10f);
            for (int i = 0; i < 120; i++) {
                g.step();
                assertThat(g.pos(hero).dst(0f, 0f, 0f)).as("step " + i).isLessThan(0.1f);
            }
            assertThat(g.pos(crate).z - g.pos(hero).z).as("against it").isGreaterThan(0.4f + 0.35f - 0.03f);
        }
    }

    @Test
    void twoCharactersStandInEachOthersWay() {
        try (Ground g = new Ground()) {
            g.floor();
            int one = g.hero(0f, 0f, 0f);
            int two = g.hero(0f, 0f, 4f);
            g.walk(one, 0f, 1f);
            g.walk(two, 0f, -1f);
            g.seconds(2f);
            Vector3 a = new Vector3(g.pos(one));
            Vector3 b = new Vector3(g.pos(two));
            assertThat(a.dst(b)).isBetween(0.66f, 0.75f);
            g.walk(one, 0f, 0f);
            g.walk(two, 0f, 0f);
            g.seconds(0.5f);
            a.set(g.pos(one));
            g.seconds(1f);
            assertThat(g.pos(one).dst(a)).as("no shaking").isLessThan(0.001f);
        }
    }
}
