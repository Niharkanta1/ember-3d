package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.testing.Garbage;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The camera for several targets (F3-181), and rigs that move the camera of their seat. */
class GroupCameraTest {

    private static final double FRAME = 1 / 60.0;

    private final CameraHarness h = new CameraHarness();

    private GroupCamera group(int... targets) {
        GroupCamera rig = h.world.add(h.world.create(), new GroupCamera());
        for (int t : targets) {
            rig.targets.add(h.ref(t));
        }
        h.world.addSystem(new GroupCameraSystem(h.world, h.camera, h.time));
        return rig;
    }

    /** How far out a point is: 1 at the picture's edge. */
    private float outwards(float x, float y, float z) {
        Vector3 p = new Vector3(x, y, z).prj(h.camera.combined);
        return Math.max(Math.abs(p.x), Math.abs(p.y));
    }

    @Test
    void withOneTargetItIsATopDownCamera() {
        CameraHarness other = new CameraHarness();
        TopDownCamera top = other.world.add(other.world.create(), new TopDownCamera());
        other.world.addSystem(new TopDownCameraSystem(other.world, other.camera, other.time));
        int a = h.target(3f, 1f, 4f);
        int b = other.target(3f, 1f, 4f);
        GroupCamera rig = group(a);
        top.target = other.ref(b);
        top.distance = rig.nearest;
        top.yaw = rig.yaw = 30f;
        top.focusOffset.set(rig.focusOffset.set(0f, 1f, 0f));
        for (int i = 0; i < 120; i++) {
            float x = 3f + 0.08f * Math.min(i, 60);
            h.move(a, x, 1f + 0.01f * i, 4f - 0.03f * i);
            other.move(b, x, 1f + 0.01f * i, 4f - 0.03f * i);
            h.frame(FRAME);
            other.frame(FRAME);
            for (int k = 0; k < 16; k++) {
                assertThat(h.camera.combined.val[k]).as("frame %d", i).isCloseTo(other.camera.combined.val[k],
                        within(2e-3f));
            }
        }
        assertThat(rig.distance).isEqualTo(rig.nearest);
    }

    @Test
    void fourRunningApartAndTogetherAreNeverOutsideBeforeTheLimit() {
        Random random = new Random(7);
        int[] heroes = new int[4];
        float[][] at = new float[4][2];
        float[][] way = new float[4][2];
        for (int i = 0; i < 4; i++) {
            heroes[i] = h.target(i, 0f, 0f);
            at[i][0] = i;
        }
        GroupCamera rig = group(heroes);
        rig.focusOffset.y = 1f;
        float farthest = 0f;
        float outmost = 0f;
        int beyond = 0;
        for (int f = 0; f < 3600; f++) {
            for (int i = 0; i < 4; i++) {
                if (f % 70 == 0) {   // runs at 7 m/s, now out and now back
                    double angle = f / 70 % 6 < 3 ? i * Math.PI / 2 + random.nextDouble()
                            : Math.atan2(-at[i][1], -at[i][0]) + 0.4 * random.nextDouble();
                    way[i][0] = 7f * (float) Math.cos(angle);
                    way[i][1] = 7f * (float) Math.sin(angle);
                }
                at[i][0] += way[i][0] / 60f;
                at[i][1] += way[i][1] / 60f;
                h.move(heroes[i], at[i][0], 0f, at[i][1]);
            }
            h.frame(FRAME);
            farthest = Math.max(farthest, rig.distance);
            if (rig.wanted > rig.farthest) {
                beyond++;
                continue;
            }
            for (int i = 0; i < 4; i++) {
                outmost = Math.max(outmost, outwards(at[i][0], 1f, at[i][1]));
            }
        }
        assertThat(farthest).as("it was put to use").isGreaterThan(20f);
        assertThat(beyond).as("frames at the limit").isLessThan(2400);
        assertThat(outmost).as("the margin of 12% was kept").isLessThan(0.77f);
    }

    @Test
    void theFarthestApartAreEquallyFarFromTheEdges() {
        int a = h.target(-9f, 0f, 2f);
        int b = h.target(12f, 0f, 2f);
        GroupCamera rig = group(a, b);
        h.frame(FRAME);
        float left = new Vector3(12f, 0f, 2f).prj(h.camera.combined).x;
        float right = new Vector3(-9f, 0f, 2f).prj(h.camera.combined).x;
        assertThat(left).isCloseTo(-0.76f, within(0.01f));
        assertThat(right).isCloseTo(0.76f, within(0.01f));
        assertThat(rig.distance).isCloseTo(rig.wanted, within(1e-4f));

        h.world.destroy(b);
        h.frames(600, FRAME);
        assertThat(rig.focus.x).as("the dead are skipped").isCloseTo(-9f, within(0.01f));
        assertThat(rig.distance).isCloseTo(rig.nearest, within(0.01f));
        h.world.destroy(a);
        Vector3 before = new Vector3(h.camera.position);
        h.frame(FRAME);
        assertThat(h.camera.position).isEqualTo(before);
    }

    @Test
    void atTheLimitItHoldsWhoGoesOutwards() {
        int a = h.target(0f, 0f, 0f);
        int b = h.target(0f, 0f, 0f);
        GroupCamera rig = group(a, b);
        h.frame(FRAME);
        Vector2 move = new Vector2(1f, 0f);
        assertThat(rig.hold(h.world, a, move)).as("while they are near").isFalse();
        float x = 0f;
        float z = 0f;
        for (int i = 0; i < 1200; i++) {   // one stays, the other runs away for 20 s
            move.set(1f, 0.1f);
            rig.hold(h.world, a, move);
            x += move.x * 7f / 60f;
            z += move.y * 7f / 60f;
            h.move(a, x, 0f, z);
            h.frame(FRAME);
            assertThat(outwards(x, 0f, z)).isLessThan(0.775f);
            assertThat(outwards(0f, 0f, 0f)).isLessThan(0.775f);
        }
        assertThat(x).isGreaterThan(20f).isLessThan(60f);
        assertThat(rig.wanted).isCloseTo(rig.farthest, within(0.3f));
        move.set(1f, 0f);
        assertThat(rig.hold(h.world, a, move)).isTrue();
        assertThat(move.x).isLessThan(0.15f);
        move.set(-1f, 0f);
        assertThat(rig.hold(h.world, a, move)).as("back").isFalse();
        move.set(1f, 0f);
        assertThat(rig.hold(h.world, b, move)).as("the other coming along").isFalse();
        for (int i = 0; i < 60; i++) {   // both the same way
            move.set(1f, 0f);
            rig.hold(h.world, a, move);
            x += move.x * 7f / 60f;
            h.move(a, x, 0f, z);
            h.move(b, 7f * (i + 1) / 60f, 0f, 0f);
            h.frame(FRAME);
        }
        assertThat(outwards(x, 0f, z)).isLessThan(0.775f);
        rig.softness = 0f;
        assertThat(rig.hold(h.world, h.target(99f, 0f, 0f), move.set(1f, 0f))).as("not a target").isFalse();
    }

    @Test
    void rigsMoveTheCameraOfTheirSeat() {
        PerspectiveCamera[] cameras = {h.camera, new PerspectiveCamera(60f, 1280f, 720f)};
        for (int i = 0; i < 2; i++) {
            TopDownCamera rig = h.world.add(h.world.create(), new TopDownCamera());
            rig.seat = i;
            rig.target = h.ref(h.target(10f * i, 0f, 0f));
        }
        h.world.addSystem(new TopDownCameraSystem(h.world, seat -> cameras[seat], h.time));
        h.frame(FRAME);
        assertThat(cameras[0].position.x).isCloseTo(0f, within(1e-4f));
        assertThat(cameras[1].position.x).isCloseTo(10f, within(1e-4f));
    }

    @Test
    void makesNoGarbage() {
        int[] heroes = {h.target(0f, 0f, 0f), h.target(9f, 0f, 0f), h.target(0f, 0f, 9f), h.target(-5f, 0f, 3f)};
        GroupCamera rig = group(heroes);
        Vector2 move = new Vector2();
        int[] n = {0};
        Runnable work = () -> {
            h.move(heroes[1], 9f + n[0]++ % 200 * 0.1f, 0f, 0f);
            h.frame(FRAME);
            rig.hold(h.world, heroes[1], move.set(1f, 0f));
        };
        Garbage.fewest(1, 20_000, work);
        assertThat(Garbage.fewest(4, 1_000, work)).isZero();
        long start = System.nanoTime();
        for (int i = 0; i < 20_000; i++) {
            work.run();
        }
        System.out.printf("F3-181: a frame with a group camera for four: %.4f ms%n",
                (System.nanoTime() - start) / 20_000 / 1e6);
    }
}
