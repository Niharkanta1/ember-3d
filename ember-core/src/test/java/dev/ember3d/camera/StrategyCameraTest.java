package dev.ember3d.camera;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** The camera of a strategy game (F3-144, criteria 1, 2, 3 and 5), with real input events. */
class StrategyCameraTest {

    static final double FRAME = 1.0 / 60.0;
    static final CameraGround HILLS = (x, z) -> 4f * MathUtils.sin(x * 0.11f) * MathUtils.cos(z * 0.09f);

    final CameraHarness h = new CameraHarness();
    final StrategyCamera rig = h.world.add(h.world.create(), new StrategyCamera());
    final StrategyCameraSystem system = new StrategyCameraSystem(h.world, h.camera, h.time, h.input);

    StrategyCameraTest() {
        h.world.addSystem(system);
        h.source.mouseMoved(640, 360);
    }

    /** Where a world point is in the window, y down. */
    private float[] seen(Vector3 point) {
        Vector3 p = new Vector3(point).prj(h.camera.combined);
        return new float[] {(p.x + 1f) * 640f, (1f - p.y) * 360f};
    }

    private Vector3 under(float x, float y, CameraGround ground) {
        Vector3 near = new Vector3(x / 640f - 1f, 1f - y / 360f, -1f).prj(h.camera.invProjectionView);
        Vector3 far = new Vector3(x / 640f - 1f, 1f - y / 360f, 1f).prj(h.camera.invProjectionView);
        Vector3 d = far.sub(near).nor();
        Vector3 p = new Vector3(near);
        while (p.y > ground.heightAt(p.x, p.z)) {
            p.mulAdd(d, 0.002f);
        }
        return p;
    }

    @Test
    void theGroundThatIsDraggedStaysUnderThePointer() {
        for (CameraGround ground : new CameraGround[] {(x, z) -> 0f, HILLS}) {
            system.setGround(ground);
            rig.fingerDrag = true;
            for (float zoom = 0f; zoom <= 1f; zoom += 0.25f) {
                rig.jumpTo(0f, 0f);
                rig.zoom = zoom;
                rig.yaw = zoom * 200f;
                h.frames(200, FRAME);
                Vector3 point = under(500f, 300f, ground);
                h.source.touchDown(500, 300, 0, Buttons.LEFT);
                h.frame(FRAME);
                for (int i = 1; i <= 30; i++) {
                    int x = 500 + i * 10;
                    int y = 300 + i * 5;
                    h.source.touchDragged(x, y, 0);
                    h.frame(FRAME);
                    if (i > 1) {
                        assertThat(seen(point)[0]).as("zoom %s, step %s", zoom, i).isCloseTo(x, within(2f));
                        assertThat(seen(point)[1]).as("zoom %s, step %s", zoom, i).isCloseTo(y, within(2f));
                    }
                }
                h.source.touchUp(800, 450, 0, Buttons.LEFT);
                h.frames(5, FRAME);
            }
        }
    }

    @Test
    void theWheelZoomsTowardsThePointer() {
        for (CameraGround ground : new CameraGround[] {(x, z) -> 0f, HILLS}) {
            system.setGround(ground);
            rig.jumpTo(0f, 0f);
            h.frames(120, FRAME);
            h.source.mouseMoved(900, 250);
            h.frame(FRAME);
            Vector3 point = under(900f, 250f, ground);
            for (int step : new int[] {-3, 5, -2}) {
                float before = rig.zoom;
                h.source.scrolled(0f, step);
                for (int i = 0; i < 90; i++) {
                    h.frame(FRAME);
                    assertThat(seen(point)[0]).isCloseTo(900f, within(2f));
                    assertThat(seen(point)[1]).isCloseTo(250f, within(2f));
                }
                assertThat(rig.zoom).isCloseTo(before + step * rig.wheelZoom, within(1e-3f));
            }
        }
    }

    @Test
    void twoFingersMoveZoomAndTurn() {
        h.frame(FRAME);
        h.source.touchDown(540, 360, 0, Buttons.LEFT);
        h.source.touchDown(740, 360, 1, Buttons.LEFT);
        h.frame(FRAME);
        Vector3 point = under(640f, 360f, (x, z) -> 0f);
        float zoom = rig.zoom;
        h.source.touchDragged(640, 260, 0);   // a quarter turn clockwise: the left finger goes up
        h.source.touchDragged(640, 660, 1);   // and twice as far apart
        h.frame(FRAME);

        assertThat(rig.zoom).isLessThan(zoom);
        assertThat(rig.yaw).isCloseTo(90f, within(0.1f));
        assertThat(seen(point)[0]).isCloseTo(640f, within(2f));
        assertThat(seen(point)[1]).isCloseTo(460f, within(2f));
    }

    @Test
    void itStaysInItsBoundsAndAboveTheHills() {
        system.setGround(HILLS);
        rig.bounds = new Rectangle(-20f, -10f, 40f, 30f);
        rig.nearDistance = 5f;
        rig.nearPitch = 8f;
        rig.zoom = 0f;
        for (int i = 0; i < 1500; i++) {
            rig.move.set(MathUtils.sinDeg(i * 0.9f), MathUtils.cosDeg(i * 0.7f));
            rig.turn = 0.4f;
            h.frame(FRAME);
            assertThat(rig.focus.x).isBetween(-20f, 20f);
            assertThat(rig.focus.z).isBetween(-10f, 20f);
            assertThat(h.camera.position.y)
                    .isGreaterThan(HILLS.heightAt(h.camera.position.x, h.camera.position.z) + 1.4f);
        }
        rig.jumpTo(500f, 500f);
        h.frame(FRAME);
        assertThat(rig.focus.x).isEqualTo(20f);
        assertThat(rig.focus.z).isEqualTo(20f);
    }

    @Test
    void itMovesTheSameWhateverTheTimeScale() {
        float[] way = new float[4];
        for (int i = 0; i < 4; i++) {
            rig.jumpTo(0f, 0f);
            rig.move.setZero();
            h.frame(FRAME);
            h.time.setTimeScale(i == 2 ? 3f : 1f);
            h.time.setPaused(i == 0);
            if (i == 3) {
                h.time.setTimeScale(0f);
            }
            rig.move.set(0f, 1f);
            h.frames(60, FRAME);
            way[i] = rig.focus.z;
        }
        assertThat(way[1]).isGreaterThan(10f);
        assertThat(way[0]).isEqualTo(way[1]);
        assertThat(way[2]).isEqualTo(way[1]);
        assertThat(way[3]).isEqualTo(way[1]);
    }

    @Test
    void theEdgeMovesItOnceTheMouseHasMoved() {
        StrategyCameraTest untouched = new StrategyCameraTest();
        untouched.h.source.mouseMoved(0, 360);
        untouched.h.frames(30, FRAME);
        assertThat(untouched.rig.focus.x).isZero();

        h.frame(FRAME);
        h.source.mouseMoved(0, 360);
        h.frames(30, FRAME);
        assertThat(rig.focus.x).isGreaterThan(1f);   // yaw 0 looks along +Z: left is +X

        float there = rig.focus.x;
        rig.screenEdge = false;
        rig.velocity.setZero();
        h.frames(30, FRAME);
        assertThat(rig.focus.x).isEqualTo(there);
    }

    @Test
    void glidingArrivesAndThePlayerCanEndIt() {
        h.frame(FRAME);
        rig.glideTo(30f, 10f, 1f);
        h.frames(30, FRAME);
        assertThat(rig.focus.x).isCloseTo(15f, within(0.5f));
        h.frames(31, FRAME);
        assertThat(rig.focus.x).isEqualTo(30f);
        assertThat(rig.gliding()).isFalse();

        rig.glideTo(0f, 0f, 1f);
        rig.move.set(1f, 0f);
        h.frame(FRAME);
        assertThat(rig.gliding()).isFalse();
    }

    @Test
    void itMakesNoGarbage() {
        system.setGround(HILLS);
        rig.fingerDrag = true;
        h.source.touchDown(500, 300, 0, Buttons.LEFT);
        h.frames(400, FRAME);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int batch = 0; batch < 3; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1_000; i++) {
                h.world.runPhase(dev.ember3d.core.Phase.LATE, h.time);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).isZero();
    }
}
