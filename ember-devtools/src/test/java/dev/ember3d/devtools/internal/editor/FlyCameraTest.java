package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import org.junit.jupiter.api.Test;

/** The editor's camera (F3-055). */
class FlyCameraTest {

    private final FlyCamera fly = new FlyCamera();

    private void level() {
        fly.position.setZero();
        fly.yaw = 0f;
        fly.pitch = 0f;
        fly.distance = 10f;
    }

    private static void close(Vector3 actual, float x, float y, float z) {
        assertThat(actual.epsilonEquals(x, y, z, 1e-3f)).as("%s is (%s, %s, %s)", actual, x, y, z).isTrue();
    }

    @Test
    void itStartsLookingAtTheOrigin() {
        assertThat(fly.focus(new Vector3()).len()).isLessThan(0.1f);
    }

    @Test
    void fliesRightUpAndForward() {
        level();
        fly.fly(2f, 3f, 5f);
        close(fly.position, 2f, 3f, -5f);
        fly.look(90f, 0f);   // to the right: now along +X
        fly.fly(0f, 0f, 1f);
        close(fly.position, 3f, 3f, -5f);
    }

    @Test
    void neverLooksOverThePole() {
        level();
        fly.look(0f, 500f);
        assertThat(fly.pitch).isEqualTo(FlyCamera.MAX_PITCH);
        fly.look(0f, -500f);
        assertThat(fly.pitch).isEqualTo(-FlyCamera.MAX_PITCH);
    }

    @Test
    void zoomKeepsThePointInView() {
        Vector3 before = fly.focus(new Vector3());
        float distance = fly.distance;
        fly.zoom(1f);
        assertThat(fly.distance).isCloseTo(distance * 5f / 6f, within(1e-3f));
        close(fly.focus(new Vector3()), before.x, before.y, before.z);
        fly.zoom(1000f);
        assertThat(fly.distance).isEqualTo(FlyCamera.MIN_DISTANCE);
        close(fly.focus(new Vector3()), before.x, before.y, before.z);
    }

    @Test
    void panningTheWholeHeightMovesByWhatIsInView() {
        level();
        fly.pan(0f, 1f, 90f);
        close(fly.position, 0f, 20f, 0f);   // 90 degrees at 10 m shows 20 m
    }

    @Test
    void framingShowsTheWholeBox() {
        BoundingBox box = new BoundingBox(new Vector3(-12f, 0f, -6f), new Vector3(12f, 2f, 18f));
        float aspect = 0.5f;   // narrow: the width decides
        fly.frame(box, 50f, aspect);
        double halfWidth = Math.atan(Math.tan(Math.toRadians(25)) * aspect);
        Vector3 forward = fly.focus(new Vector3()).sub(fly.position).nor();
        for (Vector3 corner : new Vector3[] {box.getCorner000(new Vector3()), box.getCorner111(new Vector3()),
                box.getCorner001(new Vector3()), box.getCorner100(new Vector3())}) {
            double angle = Math.acos(corner.sub(fly.position).nor().dot(forward));
            assertThat(angle).as("seen from the middle").isLessThanOrEqualTo(halfWidth + 1e-3);
        }
        Vector3 centre = box.getCenter(new Vector3());
        close(fly.focus(new Vector3()), centre.x, centre.y, centre.z);
    }

    @Test
    void orbitingKeepsThePointInView() {
        FlyCamera camera = new FlyCamera();
        Vector3 before = camera.focus(new Vector3());
        camera.orbit(70f, 20f);
        assertThat(camera.focus(new Vector3()).epsilonEquals(before, 1e-3f)).isTrue();
        assertThat(camera.yaw).isEqualTo(70f);
    }

    @Test
    void aViewAlongAnAxisIsFlatUntilItIsTurned() {
        FlyCamera camera = new FlyCamera();
        Vector3 middle = camera.focus(new Vector3());
        camera.along(0f, -90f);
        assertThat(camera.flat).isTrue();
        assertThat(camera.position.epsilonEquals(middle.x, middle.y + camera.distance, middle.z, 1e-3f)).isTrue();
        assertThat(camera.flatHeight(90f)).isCloseTo(2f * camera.distance, within(1e-3f));
        camera.orbit(5f, 5f);
        assertThat(camera.flat).isFalse();
        assertThat(camera.flatHeight(90f)).isZero();

        camera.setFlat(true);
        camera.along(-90f, 0f);
        camera.orbit(5f, 5f);
        assertThat(camera.flat).as("switched on by the user").isTrue();
    }
}
