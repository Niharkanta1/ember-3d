package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.HeadlessGdx;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** View culling (F3-036): sphere tests against the camera's frustum and the shadow box. */
class ViewCullingTest {

    private final PerspectiveCamera camera = new PerspectiveCamera(60f, 16f, 9f);
    private final ViewCulling culling = new ViewCulling();

    @BeforeAll
    static void headlessLibgdx() {
        HeadlessGdx.install();   // the frustum's matrix code is native
    }

    @AfterAll
    static void clearLibgdx() {
        HeadlessGdx.clear();
    }

    @BeforeEach
    void camera() {
        camera.position.set(0f, 0f, 0f);
        camera.direction.set(0f, 0f, -1f);
        camera.up.set(0f, 1f, 0f);
        camera.near = 0.1f;
        camera.far = 100f;
        camera.update();
        culling.begin(camera);
    }

    @Test
    void spheresAreCulledOnlyWhenEntirelyOutsideTheFrustum() {
        assertThat(culling.inView(0f, 0f, -10f, 1f)).as("ahead").isTrue();
        assertThat(culling.inView(0f, 0f, 10f, 1f)).as("behind").isFalse();
        assertThat(culling.inView(0f, 0f, -150f, 1f)).as("beyond far").isFalse();
        assertThat(culling.inView(0f, 0f, -100.5f, 1f)).as("crossing far").isTrue();
        // At 10 m the half height is 10 tan 30 = 5.77 m and the half width 16/9 of it = 10.26 m.
        assertThat(culling.inView(13f, 0f, -10f, 1f)).as("right, outside").isFalse();
        assertThat(culling.inView(-13f, 0f, -10f, 1f)).as("left, outside").isFalse();
        assertThat(culling.inView(0f, 8f, -10f, 1f)).as("above, outside").isFalse();
        assertThat(culling.inView(0f, -8f, -10f, 1f)).as("below, outside").isFalse();
        assertThat(culling.inView(10.8f, 0f, -10f, 1f)).as("crossing the right plane").isTrue();
        assertThat(culling.inView(0f, 6.2f, -10f, 1f)).as("crossing the top plane").isTrue();
    }

    @Test
    void skinnedModelsUseTwiceTheirRadius() {
        float r = ViewCulling.radius(1f, true);
        assertThat(r).isEqualTo(2f);
        assertThat(ViewCulling.radius(1f, false)).isEqualTo(1f);
        // 1.5 m beyond the right plane: a 1 m sphere is out, a skinned one (2 m) is still in.
        assertThat(culling.inView(12.5f, 0f, -10f, ViewCulling.radius(1f, false))).isFalse();
        assertThat(culling.inView(12.5f, 0f, -10f, r)).isTrue();
    }

    @Test
    void theShadowBoxFollowsTheLightAroundItsCentre() {
        assertThat(culling.castsShadow(0f, 0f, -10f, 1f)).as("no shadow box this frame").isFalse();

        OrthographicCamera light = new OrthographicCamera(30f, 30f);
        light.near = 0.1f;
        light.far = 60f;
        Vector3 down = new Vector3(0f, -1f, 0.01f).nor();   // straight down would leave the box's up undefined
        culling.shadow(light, down, new Vector3(0f, 0f, -15f));

        assertThat(culling.castsShadow(0f, 0f, -15f, 0.5f)).as("centre").isTrue();
        assertThat(culling.castsShadow(14f, 0f, -10f, 0.5f)).as("inside, off screen to the right").isTrue();
        assertThat(culling.inView(14f, 0f, -10f, 0.5f)).as("...and not in view").isFalse();
        assertThat(culling.castsShadow(20f, 0f, -15f, 1f)).as("beyond the box's side").isFalse();
        assertThat(culling.castsShadow(0f, 0f, -35f, 1f)).as("beyond the box's other side").isFalse();
        assertThat(culling.castsShadow(0f, 40f, -15f, 1f)).as("above the light's near plane").isFalse();

        culling.begin(camera);
        assertThat(culling.castsShadow(0f, 0f, -15f, 0.5f)).as("cleared by the next frame").isFalse();
    }

    @Test
    void disabledCullingDrawsEverything() {
        culling.setEnabled(false);
        culling.begin(camera);
        assertThat(culling.inView(0f, 0f, 50f, 1f)).isTrue();
        assertThat(culling.castsShadow(0f, 0f, 50f, 1f)).as("no shadow box: still nothing casts").isFalse();
        culling.shadow(new OrthographicCamera(10f, 10f), new Vector3(0f, -1f, 0.01f).nor(), new Vector3());
        assertThat(culling.castsShadow(500f, 0f, 50f, 1f)).isTrue();
    }

    @Test
    void countsSkippedModelsPerFrame() {
        culling.skipped();
        culling.skipped();
        assertThat(culling.culled()).isEqualTo(2);
        culling.begin(camera);
        assertThat(culling.culled()).isZero();
    }

    @Test
    void noAllocationPerFrame() {
        OrthographicCamera light = new OrthographicCamera(30f, 30f);
        light.near = 0.1f;
        light.far = 60f;
        Vector3 down = new Vector3(0.3f, -1f, 0.2f);
        Vector3 centre = new Vector3(0f, 0f, -15f);
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        int sink = 0;
        for (int i = 0; i < 20_000; i++) {   // warm up (JIT)
            sink += frame(light, down, centre, i);
        }
        threads.getThreadAllocatedBytes(id);
        long allocated = Long.MAX_VALUE;
        for (int window = 0; window < 5; window++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 2_000; i++) {
                sink += frame(light, down, centre, i);
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(sink).isNotZero();
        assertThat(allocated).as("bytes allocated by 2000 frames of 100 tests (fewest of five windows)").isZero();
    }

    private int frame(OrthographicCamera light, Vector3 down, Vector3 centre, int n) {
        culling.begin(camera);
        culling.shadow(light, down, centre);
        int count = 0;
        for (int i = 0; i < 50; i++) {
            float x = (i * 7 + n) % 60 - 30;
            if (culling.inView(x, 0f, -10f - i, 1f)) {
                count++;
            } else {
                culling.skipped();
            }
            if (culling.castsShadow(x, 0f, -10f - i, ViewCulling.radius(1f, (i & 1) == 0))) {
                count++;
            }
        }
        return count + culling.culled() + 1;
    }
}
