package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.RigidBody;
import dev.ember3d.render.Model;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The camera over the shoulder keeps out of walls and of its character (F3-161, criterion 4). */
class ShoulderCameraTest {

    private final Dolls d = new Dolls(0f, 0f, 0f);
    private final CastHit hit = new CastHit();

    @AfterEach
    void close() {
        d.close();
    }

    /** Nothing may be within the near plane's corners, nor between the shoulder and the camera. */
    private void clear(String when) {
        Vector3 eye = d.rig.eye;
        for (int i = 0; i < 26; i++) {
            Vector3 way = new Vector3(i % 3 - 1, i / 3 % 3 - 1, i / 9 - 1);
            if (way.isZero()) {
                continue;
            }
            assertThat(d.g.physics.raycast(eye, way.nor(), 0.13f, ~0, d.hero, hit)).as("a wall at the camera " + when)
                    .isFalse();
        }
        Vector3 way = new Vector3(eye).sub(d.rig.shoulder);
        if (way.len() > 0.05f) {
            assertThat(d.g.physics.raycast(d.rig.shoulder, way.cpy().nor(), way.len(), ~0, d.hero, hit))
                    .as("a wall before the camera " + when).isFalse();
        }
        float flat = Vector3.len(eye.x - d.g.pos(d.hero).x, 0f, eye.z - d.g.pos(d.hero).z);
        if (flat < 0.45f && eye.y < d.g.pos(d.hero).y + 1.75f) {
            assertThat(d.g.world.get(d.hero, Model.class).shown).as("the inside of the character " + when).isZero();
        }
    }

    @Test
    void aRunRoundCornersShowsNoInsideOfWalls() {
        Random r = new Random(4);
        for (int i = 0; i < 70; i++) {   // pillars and walls all over, a camera's width apart at the least
            boolean along = r.nextBoolean();
            float x = -14f + 28f * r.nextFloat();
            float z = -14f + 28f * r.nextFloat();
            if (Math.abs(x) + Math.abs(z) > 3f) {
                d.g.box(RigidBody.Type.STATIC, along ? 1.5f : 0.15f, 1.5f, along ? 0.15f : 1.5f, x, 1.5f, z);
            }
        }
        int[] keys = {Keys.W, Keys.A, Keys.S, Keys.D};
        int down = 0;
        for (int i = 0; i < 6000; i++) {
            if (i % 45 == 0) {
                d.input.source().keyUp(keys[down]);
                down = r.nextInt(3) == 0 ? r.nextInt(4) : 0;
                d.input.source().keyDown(keys[down]);
            }
            if (i % 200 == 0) {
                d.rig.side = -d.rig.side;
            }
            d.rig.yaw += 5f * (float) Math.sin(i * 0.013f) + (i % 330 == 0 ? 170f : 0f);
            d.rig.pitch = 40f * (float) Math.sin(i * 0.021f);
            d.rig.aim = Math.max(0f, Math.min(1f, (float) Math.sin(i * 0.03f) * 2f));
            d.frame(1 / 60.0);
            clear("in frame " + i);
        }
        assertThat(d.g.pos(d.hero).len()).as("it got somewhere").isGreaterThan(1f);
    }

    @Test
    void aWallPushesTheCameraInAndLetsItOutGently() {
        for (int i = 0; i < 30; i++) {
            d.frame(1 / 60.0);
        }
        float free = d.rig.eye.dst(d.rig.shoulder);
        assertThat(free).isBetween(3.19f, 3.21f);
        int wall = d.g.box(RigidBody.Type.STATIC, 4f, 2f, 0.1f, 0f, 2f, -1.2f);
        d.frame(1 / 60.0);
        d.frame(1 / 60.0);
        assertThat(d.rig.eye.z).isGreaterThan(-1.1f);
        d.g.world.destroy(wall);
        float last = d.rig.eye.z;
        for (int i = 0; i < 120; i++) {
            d.frame(1 / 60.0);
            assertThat(last - d.rig.eye.z).as("a jump out").isLessThan(0.25f);
            last = d.rig.eye.z;
        }
        assertThat(d.rig.eye.dst(d.rig.shoulder)).isGreaterThan(free - 0.05f);
    }

    @Test
    void theCharacterFadesWhenTheCameraIsClose() {
        Model model = d.g.world.get(d.hero, Model.class);
        d.frame(1 / 60.0);
        assertThat(model.shown).isEqualTo(1f);
        d.g.box(RigidBody.Type.STATIC, 4f, 2f, 0.1f, 0f, 2f, -0.95f);
        d.frame(1 / 60.0);
        d.frame(1 / 60.0);
        assertThat(model.shown).isLessThan(1f);
        d.rig.enabled = false;
        d.frame(1 / 60.0);
        assertThat(model.shown).isEqualTo(1f);
    }

    @Test
    void theShoulderChangesWithoutAJump() {
        d.frame(1 / 60.0);
        assertThat(d.rig.eye.x).as("right of one that looks along +Z").isLessThan(-0.45f);
        d.rig.side = -1;
        float last = d.rig.eye.x;
        for (int i = 0; i < 20; i++) {
            d.frame(1 / 60.0);
            assertThat(Math.abs(d.rig.eye.x - last)).isLessThan(0.1f);
            last = d.rig.eye.x;
        }
        assertThat(last).isGreaterThan(0.45f);
    }

    @Test
    void theCrossPointsPastTheCharacterAndAtNothingInTheSky() {
        Vector3 p = new Vector3();
        d.rig.pitch = 30f;
        d.frame(1 / 60.0);
        assertThat(d.rig.point(p)).isFalse();
        d.g.world.create();
        d.rig.pitch = -30f;
        d.frame(1 / 60.0);
        assertThat(d.rig.point(p)).isTrue();
        assertThat(p.y).isBetween(-0.01f, 0.01f);
        assertThat(new IntArray(new int[] {d.hero}).contains(hit.entity)).isFalse();
    }
}
