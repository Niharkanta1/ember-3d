package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** Views without perspective (F3-107). */
class WorldCameraTest {

    private final WorldCamera camera = new WorldCamera(60f);

    WorldCameraTest() {
        camera.viewportWidth = 200f;
        camera.viewportHeight = 100f;
        camera.near = 0.1f;
        camera.far = 1000f;
        camera.position.set(0f, 5f, 0f);
        camera.direction.set(0f, 0f, -1f);
        camera.update();
    }

    @Test
    void flatViewsHaveTheSameSizeAtEveryDistanceAndShowWhatIsBehind() {
        camera.flatHeight = 10f;
        camera.update();
        for (float z : new float[] {-100f, -1f, 50f}) {
            Vector3 corner = new Vector3(10f, 10f, z).prj(camera.combined);
            assertThat(corner.x).isCloseTo(1f, within(1e-4f));
            assertThat(corner.y).isCloseTo(1f, within(1e-4f));
            assertThat(camera.frustum.pointInFrustum(9f, 9f, z)).isTrue();
            assertThat(camera.frustum.pointInFrustum(11f, 5f, z)).isFalse();
        }
    }

    @Test
    void raysOfAFlatViewAreParallel() {
        camera.flatHeight = 10f;
        camera.update();
        // as Camera.getPickRay does, which needs a window
        Vector3 from = new Vector3(1f, 1f, -1f).prj(camera.invProjectionView);
        Vector3 to = new Vector3(1f, 1f, 1f).prj(camera.invProjectionView);
        assertThat(from.x).isCloseTo(10f, within(1e-2f));
        assertThat(from.y).isCloseTo(10f, within(1e-2f));
        Vector3 along = to.sub(from).nor();
        assertThat(along.epsilonEquals(new Vector3(0f, 0f, -1f), 1e-4f)).isTrue();
    }

    @Test
    void zeroBringsPerspectiveBack() {
        float[] before = camera.combined.val.clone();
        camera.flatHeight = 10f;
        camera.update();
        camera.flatHeight = 0f;
        camera.update();
        assertThat(camera.combined.val).containsExactly(before, within(1e-6f));
    }
}
