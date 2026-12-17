package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** The side rig (F3-066, criteria 4 and 5). */
class SideCameraTest {

    private static final double FRAME = 1.0 / 60.0;

    private final CameraHarness h = new CameraHarness();
    private final int hero = h.target(0f, 0f, 0f);
    private final SideCamera rig;

    SideCameraTest() {
        rig = h.world.add(h.world.create(), new SideCamera());
        rig.target = h.ref(hero);
        h.world.addSystem(new SideCameraSystem(h.world, h.camera, h.time));
        h.frame(FRAME);
    }

    private Vector3 at() {
        return h.world.get(hero, Transform.class).position;
    }

    private void go(float vx, float vy, float vz, float seconds) {
        for (int i = 0; i < Math.round(seconds * 60f); i++) {
            h.move(hero, at().x + vx / 60f, at().y + vy / 60f, at().z + vz / 60f);
            h.frame(FRAME);
        }
    }

    @Test
    void theAxisGoesToTheRight() {
        for (Vector3 axis : new Vector3[] {new Vector3(1f, 0f, 0f), new Vector3(0f, 0f, 2f), new Vector3(-1f, 5f, 1f)}) {
            rig.axis.set(axis);
            h.frame(FRAME);
            Vector3 right = new Vector3(h.camera.direction).crs(h.camera.up);
            Vector3 flat = new Vector3(axis.x, 0f, axis.z).nor();
            assertThat(right.dst(flat)).isLessThan(1e-3f);
            assertThat(h.lookedAt(12f).dst(0f, 1.5f, 0f)).isLessThan(1e-3f);
        }
    }

    @Test
    void itKeepsStillInTheDeadZoneAndLooksAheadBothWays() {
        Vector3 eye = new Vector3(h.camera.position);
        go(1f, 0f, 0f, 0.5f);
        go(-1f, 0f, 0f, 1f);
        go(1f, 0f, 0f, 0.5f);
        assertThat(h.camera.position.dst(eye)).isLessThan(1e-4f);

        go(6f, 0f, 0f, 3f);
        go(0f, 0f, 0f, 2f);
        assertThat(rig.focus.x - at().x).as("ahead, less half the dead zone").isCloseTo(2.5f - 0.6f, within(0.02f));
        eye.set(h.camera.position);
        go(-2f, 0f, 0f, 0.5f);
        assertThat(h.camera.position.dst(eye)).as("turning round inside the zone").isLessThan(0.01f);
        go(-6f, 0f, 0f, 3f);
        go(0f, 0f, 0f, 2f);
        assertThat(rig.focus.x - at().x).isCloseTo(-1.9f, within(0.02f));
    }

    @Test
    void aJumpDoesNotMoveItALandingDoes() {
        float y = h.camera.position.y;
        rig.targetGrounded = false;
        go(0f, 6f, 0f, 0.4f);
        go(0f, -6f, 0f, 0.4f);
        rig.targetGrounded = true;
        go(0f, 0f, 0f, 0.5f);
        assertThat(h.camera.position.y).isEqualTo(y);

        rig.targetGrounded = false;
        go(0f, 6f, 0f, 0.4f);
        assertThat(h.camera.position.y).isEqualTo(y);
        rig.targetGrounded = true;   // on something 2.4 m up
        go(0f, 0f, 0f, 3f);
        assertThat(h.camera.position.y - y).isCloseTo(1.4f, within(0.01f));
    }

    @Test
    void aLongFallAndAHighClimbAreFollowed() {
        rig.targetGrounded = false;
        go(0f, -20f, 0f, 1.5f);
        assertThat(rig.focus.y).isLessThan(at().y + 1.5f + 4f);
        Vector3 seen = h.camera.project(new Vector3(at()).add(0f, 1.5f, 0f), 0f, 0f, 1280f, 720f);
        assertThat(seen.y).isBetween(0f, 720f);
        go(0f, 8f, 0f, 2f);
        seen = h.camera.project(new Vector3(at()).add(0f, 1.5f, 0f), 0f, 0f, 1280f, 720f);
        assertThat(seen.y).isBetween(360f, 700f);
        rig.waitForLanding = false;
        rig.targetGrounded = false;
        go(0f, 0f, 0f, 3f);
        assertThat(rig.focus.y).isCloseTo(at().y + 1.5f - 1f, within(0.02f));
    }

    /** Where a corner of the picture is on the upright plane through z = 0. */
    private Vector3 corner(float x, float y) {
        Ray ray = h.camera.getPickRay(x, y, 0f, 0f, h.camera.viewportWidth, h.camera.viewportHeight);
        return new Vector3(ray.direction).scl(-ray.origin.z / ray.direction.z).add(ray.origin);
    }

    @Test
    void theLimitsHoldForEveryEdgeAtAnyShape() {
        com.badlogic.gdx.Gdx.graphics = new com.badlogic.gdx.backends.headless.mock.graphics.MockGraphics() {
            @Override
            public int getHeight() {
                return (int) h.camera.viewportHeight;
            }
        };
        try {
            rig.bounds = new Rectangle(-40f, -3f, 80f, 25f);
            float[][] shapes = {{1280f, 720f}, {2400f, 1080f}, {720f, 1280f}, {800f, 800f}};
            for (float[] shape : shapes) {
                for (float pitch : new float[] {8f, 0f, 25f, -20f}) {
                    h.camera.viewportWidth = shape[0];
                    h.camera.viewportHeight = shape[1];
                    rig.pitch = pitch;
                    for (float[] to : new float[][] {{-39f, 0f}, {39f, 0f}, {39f, 20f}, {-39f, 20f}}) {
                        h.move(hero, to[0], to[1], 0f);
                        h.frames(200, FRAME);
                        float least = Float.MAX_VALUE;
                        for (int c = 0; c < 4; c++) {
                            Vector3 p = corner((c & 1) * shape[0], (c >> 1) * shape[1]);
                            assertThat(p.x).isBetween(-40.01f, 40.01f);
                            assertThat(p.y).isBetween(-3.01f, 22.01f);
                            least = Math.min(least, 40f - Math.abs(p.x));
                        }
                        assertThat(least).as("no farther than needed").isLessThan(0.02f);
                    }
                }
            }
            rig.bounds.set(0f, 0f, 2f, 1f);
            rig.pitch = 0f;
            h.frames(200, FRAME);
            assertThat(rig.focus.epsilonEquals(new Vector3(1f, 0.5f, 0f), 1e-3f)).as("too small: its middle").isTrue();
        } finally {
            com.badlogic.gdx.Gdx.graphics = null;
        }
    }

    @Test
    void itFollowsInDepthAndSnapsToOneThatIsPutElsewhere() {
        go(0f, 0f, 2f, 1f);
        go(0f, 0f, 0f, 3f);
        assertThat(rig.focus.z).isCloseTo(2f, within(0.01f));
        h.move(hero, 30f, 10f, 0f);
        h.frame(FRAME);
        assertThat(rig.focus.epsilonEquals(new Vector3(30f, 11.5f, 0f), 1e-4f)).isTrue();
    }
}
