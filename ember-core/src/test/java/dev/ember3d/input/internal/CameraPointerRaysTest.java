package dev.ember3d.input.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.Ray;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.event.internal.DefaultEventBus;
import com.badlogic.gdx.utils.GdxNativesLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** F3-002: rays from libGDX cameras, and where they meet a horizontal plane. Camera.update() needs the natives. */
class CameraPointerRaysTest {

    private static final float EPS = 1e-3f;

    @BeforeAll
    static void loadNatives() {
        GdxNativesLoader.load();
    }

    private final Ray ray = new Ray();
    private final Vector3 hit = new Vector3();

    private static PerspectiveCamera perspective() {
        PerspectiveCamera camera = new PerspectiveCamera(67f, 800f, 600f);
        camera.position.set(0f, 10f, 10f);
        camera.lookAt(0f, 0f, 0f);
        camera.near = 0.1f;
        camera.far = 100f;
        camera.update();
        return camera;
    }

    private static OrthographicCamera orthographic() {
        OrthographicCamera camera = new OrthographicCamera(20f, 15f);
        camera.position.set(0f, 10f, 10f);
        camera.lookAt(0f, 0f, 0f);
        camera.near = 0.1f;
        camera.far = 100f;
        camera.update();
        return camera;
    }

    /** Projects a world point to window pixels (y down) for a viewport, independently of the code under test. */
    private static float[] toScreen(Camera camera, Vector3 world, float vx, float vy, float vw, float vh) {
        Vector3 ndc = new Vector3(world).prj(camera.combined);
        return new float[] {vx + (ndc.x + 1f) / 2f * vw, vy + (1f - ndc.y) / 2f * vh};
    }

    private static void assertPixel(Camera camera, Ray ray, float vx, float vy, float vw, float vh, float sx, float sy) {
        for (float distance : new float[] {0f, 5f, 40f}) {
            Vector3 point = ray.getEndPoint(new Vector3(), distance);
            float[] screen = toScreen(camera, point, vx, vy, vw, vh);
            assertThat(screen[0]).as("x of the point %s along the ray", distance).isCloseTo(sx, within(0.01f));
            assertThat(screen[1]).as("y of the point %s along the ray", distance).isCloseTo(sy, within(0.01f));
        }
    }

    @Test
    void theCentrePixelOfAPerspectiveCameraLooksAlongItsDirection() {
        PerspectiveCamera camera = perspective();
        CameraPointerRays rays = new CameraPointerRays(camera).setViewport(0, 0, 800, 600);

        rays.pickRay(400f, 300f, ray);

        assertThat(ray.direction.len()).isCloseTo(1f, within(EPS));
        assertThat(ray.direction.dot(camera.direction)).isCloseTo(1f, within(EPS));
        assertThat(DefaultInput.intersectHorizontalPlane(ray, 0f, hit)).isTrue();
        assertThat(hit.len()).as("the camera looks at the origin").isCloseTo(0f, within(EPS));
    }

    @Test
    void everyRayStaysUnderItsPixel() {
        PerspectiveCamera camera = perspective();
        CameraPointerRays rays = new CameraPointerRays(camera).setViewport(0, 0, 800, 600);

        for (float[] pixel : new float[][] {{0f, 0f}, {799f, 0f}, {0f, 599f}, {123f, 456f}}) {
            rays.pickRay(pixel[0], pixel[1], ray);
            assertPixel(camera, ray, 0f, 0f, 800f, 600f, pixel[0], pixel[1]);
        }
    }

    @Test
    void aSubViewportIsMeasuredFromTheWindowsTopLeftCorner() {
        PerspectiveCamera camera = perspective();
        CameraPointerRays rays = new CameraPointerRays(camera).setViewport(100, 50, 400, 300);

        rays.pickRay(300f, 200f, ray);
        assertThat(ray.direction.dot(camera.direction)).isCloseTo(1f, within(EPS));

        rays.pickRay(120f, 60f, ray);
        assertPixel(camera, ray, 100f, 50f, 400f, 300f, 120f, 60f);
    }

    @Test
    void orthographicRaysAreParallelToTheCameraDirection() {
        OrthographicCamera camera = orthographic();
        CameraPointerRays rays = new CameraPointerRays(camera).setViewport(0, 0, 800, 600);

        rays.pickRay(400f, 300f, ray);
        assertThat(DefaultInput.intersectHorizontalPlane(ray, 0f, hit)).isTrue();
        assertThat(hit.len()).isCloseTo(0f, within(EPS));

        rays.pickRay(10f, 590f, ray);
        assertThat(ray.direction.dot(camera.direction)).isCloseTo(1f, within(EPS));
        assertPixel(camera, ray, 0f, 0f, 800f, 600f, 10f, 590f);
    }

    @Test
    void switchingCamerasUsesTheNewOne() {
        CameraPointerRays rays = new CameraPointerRays(perspective()).setViewport(0, 0, 800, 600);
        OrthographicCamera ortho = orthographic();

        rays.setCamera(ortho).pickRay(10f, 10f, ray);

        assertThat(rays.camera()).isSameAs(ortho);
        assertThat(ray.direction.dot(ortho.direction)).isCloseTo(1f, within(EPS));
    }

    @Test
    void badViewportSizesAreRejected() {
        CameraPointerRays rays = new CameraPointerRays(perspective());

        assertThatThrownBy(() -> rays.setViewport(0, 0, -1, 10)).hasMessageContaining("Viewport size");
        assertThatThrownBy(() -> rays.setViewport(0, 0, 10, 0)).hasMessageContaining("Viewport size");
        assertThatThrownBy(() -> new CameraPointerRays(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void theInputAimsAtTheFloorThroughACamera() {
        DefaultInput input = new DefaultInput(new TimeState(1f / 60f), new DefaultEventBus(false));
        input.setPointerRays(new CameraPointerRays(perspective()).setViewport(0, 0, 800, 600));
        input.source().mouseMoved(400, 300);

        assertThat(input.pointerOnPlane(0f, hit)).isTrue();
        assertThat(hit.len()).isCloseTo(0f, within(EPS));
        assertThat(input.pointerOnPlane(1f, hit)).isTrue();
        assertThat(hit.y).isEqualTo(1f);
        assertThat(hit.z).as("a higher plane is met sooner, nearer the camera").isCloseTo(1f, within(EPS));
    }

    // ------------------------------------------------------------------------------------------------
    // The plane
    // ------------------------------------------------------------------------------------------------

    @Test
    void aParallelRayMissesAndLeavesOutUnchanged() {
        hit.set(7f, 7f, 7f);
        ray.set(0f, 5f, 0f, 1f, 0f, 0f);

        assertThat(DefaultInput.intersectHorizontalPlane(ray, 0f, hit)).isFalse();
        assertThat(hit).isEqualTo(new Vector3(7f, 7f, 7f));

        ray.set(0f, 5f, 0f, 0f, 0f, 0f);
        assertThat(DefaultInput.intersectHorizontalPlane(ray, 0f, hit)).as("zero direction").isFalse();
    }

    @Test
    void aPlaneBehindTheRayIsMissed() {
        hit.set(7f, 7f, 7f);

        ray.set(0f, 10f, 0f, 0f, 1f, 0f);
        assertThat(DefaultInput.intersectHorizontalPlane(ray, 0f, hit)).as("looking up, floor below").isFalse();
        ray.set(0f, -5f, 0f, 0f, -1f, 0f);
        assertThat(DefaultInput.intersectHorizontalPlane(ray, 0f, hit)).as("below the floor, looking down").isFalse();
        assertThat(hit).isEqualTo(new Vector3(7f, 7f, 7f));

        ray.set(1f, -5f, 2f, 0f, 1f, 0f);
        assertThat(DefaultInput.intersectHorizontalPlane(ray, 0f, hit)).as("below the floor, looking up").isTrue();
        assertThat(hit).isEqualTo(new Vector3(1f, 0f, 2f));
    }

    @Test
    void aSlantedRayMeetsAPlaneAtAnyHeight() {
        ray.set(0f, 10f, 0f, 1f, -1f, 0f);
        ray.direction.nor();

        assertThat(DefaultInput.intersectHorizontalPlane(ray, 2f, hit)).isTrue();
        assertThat(hit.x).isCloseTo(8f, within(EPS));
        assertThat(hit.y).isEqualTo(2f);
        assertThat(hit.z).isCloseTo(0f, within(EPS));
    }
}
