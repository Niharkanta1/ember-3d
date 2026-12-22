package dev.ember3d.demo.tiles;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.terrain.Terrain;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The cottage in the hills without a window (F3-113, criteria 1, 3 and 4). */
class HillsTest extends HeadlessTiles {

    private final HousePlay play;
    private final Terrain land;
    private final CharacterController walker;

    HillsTest() throws Exception {
        play = new HousePlay(world, assets, prefabs, events, TilesDemo.HILLS);
        land = play.level.terrain();
        walker = world.get(play.player, CharacterController.class);
        int frames = 0;
        do {
            play.update(0L, 1f / 60f);
            Thread.sleep(5);
        } while (!play.settled() && frames++ < 4000);
        assertThat(play.settled()).isTrue();
    }

    @AfterEach
    void close() {
        world.clear();
        play.dispose();
    }

    private void step() {
        world.runPhase(Phase.FIXED, time);
        events.beginFrame();
        events.flush();
        world.runPhase(Phase.UPDATE, time);
        play.update(0L, 1f / 60f);
    }

    private boolean walk(float x, float z) {
        for (int i = 0; i < 1200; i++) {
            float dx = x - at(play.player).x;
            float dz = z - at(play.player).z;
            float away = (float) Math.sqrt(dx * dx + dz * dz);
            if (away < 0.1f) {
                walker.moveX = 0f;
                walker.moveZ = 0f;
                return true;
            }
            float part = Math.min(1f, away * 3f) / away;
            walker.moveX = dx * part;
            walker.moveZ = dz * part;
            step();
        }
        return false;
    }

    @Test
    void physicsHasTheGroundThatIsDrawn() {
        Random random = new Random(7);
        int hits = 0;
        float worst = 0f;
        for (int i = 0; i < 10_000; i++) {
            float x = random.nextFloat() * 250f - 125f;
            float z = random.nextFloat() * 250f - 125f;
            float y = land.heightAt(x, z);
            if (Float.isNaN(y) || Math.abs(x) < 8f && Math.abs(z) < 8f) {
                continue;
            }
            Vector3 from = new Vector3(x, 75f, z);
            assertThat(play.physics.raycast(from, new Vector3(0f, -1f, 0f), 120f, ~0, play.ray)).isTrue();
            if (world.get(play.ray.entity, RigidBody.class) == null
                    || world.get(play.ray.entity, RigidBody.class).shape != RigidBody.Shape.HEIGHT_FIELD) {
                continue;   // the guard, say
            }
            float off = Math.abs(play.ray.point.y - y);
            worst = Math.max(worst, off);
            if (land.slopeAt(x, z) < 60f) {   // the library keeps heights in 255 steps of four cells' range
                assertThat(off).isLessThan(0.01f);
            }
            hits++;
        }
        assertThat(hits).isGreaterThan(9_900);
        assertThat(worst).isLessThan(0.015f);
    }

    @Test
    void thePlayerWalksThePathAndNotUpTheRock() {
        assertThat(walk(3f, 20f)).isTrue();
        assertThat(walk(22f, 30f)).isTrue();
        assertThat(walk(28f, 48f)).isTrue();
        assertThat(walk(10f, 62f)).isTrue();
        assertThat(walk(-16f, 70f)).as("up the path, at " + at(play.player)).isTrue();
        assertThat(at(play.player).y).isGreaterThan(6f);
        assertThat(at(play.player).y).isBetween(land.heightAt(at(play.player).x, at(play.player).z) - 0.05f,
                land.heightAt(at(play.player).x, at(play.player).z) + 0.2f);
        world.get(play.player, Transform.class).teleport(-10f, land.heightAt(-10f, 28f) + 0.05f, 28f);
        assertThat(walk(-10f, 44f)).as("over the rock").isFalse();
        assertThat(at(play.player).z).isLessThan(36f);
    }

    @Test
    void thePlayerGoesDownIntoTheCellar() {
        assertThat(land.heightAt(0f, 0f)).isNaN();
        assertThat(walk(1f, 9f)).isTrue();
        assertThat(walk(1f, 4f)).as("through the door, at " + at(play.player)).isTrue();
        assertThat(at(play.player).y).isBetween(-0.05f, 0.1f);
        assertThat(walk(0f, -1.5f)).isTrue();
        assertThat(walk(3f, -2f)).isTrue();
        assertThat(walk(3f, 5f)).as("down the stairs, at " + at(play.player)).isTrue();
        assertThat(at(play.player).y).isBetween(-3.05f, -2.9f);
        assertThat(walk(-4f, 5f)).as("across the cellar").isTrue();
        assertThat(walk(-9f, 5f)).as("its wall holds").isFalse();
        assertThat(at(play.player).x).isGreaterThan(-6f);
    }

    @Test
    void theGuardGoesRoundTheRock() {
        world.get(play.player, Transform.class).teleport(0f, land.heightAt(0f, -14f) + 0.05f, -14f);
        float east = -100f;
        boolean there = false;
        for (int i = 0; i < 60 * 40 && !there; i++) {
            step();
            Vector3 at = at(play.guard);
            east = Math.max(east, at.x);
            float slope = land.slopeAt(at.x, at.z);
            assertThat(slope).as("at " + at).isLessThan(52f);
            there = at.z > 45f;
        }
        assertThat(there).as("behind the rock, at " + at(play.guard)).isTrue();
        assertThat(east).isGreaterThan(8f);
    }
}
