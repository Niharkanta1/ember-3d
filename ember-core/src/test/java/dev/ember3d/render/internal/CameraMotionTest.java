package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Where a place was in the last picture, for motion blur (F3-158). */
class CameraMotionTest {

    private static final float FRAME = 1f / 60f;
    private final CameraMotion motion = new CameraMotion();
    private final PerspectiveCamera camera = new PerspectiveCamera(60f, 1280f, 720f);

    @BeforeAll
    static void load() {
        GdxNativesLoader.load();
    }

    private void look(float x, float z, float turn, float delta) {
        camera.position.set(x, 2f, z);
        camera.direction.set((float) Math.sin(turn), 0f, (float) Math.cos(turn));
        camera.up.set(Vector3.Y);
        camera.near = 0.1f;
        camera.far = 200f;
        camera.update();
        motion.follow(camera, delta);
    }

    @Test
    void itKnowsWhereAPlaceWasEvenFarFromTheMiddleOfTheWorld() {
        for (float far : new float[] {0f, 8000f}) {
            look(far, far, 0f, FRAME);
            Vector3 place = new Vector3(far + 1f, 1f, far + 12f);
            Vector3 was = place.cpy().prj(camera.combined);
            look(far + 0.125f, far + 0.25f, 0.05f, FRAME);
            assertThat(motion.shutter).isCloseTo(1f, within(0.001f));
            Vector3 found = place.cpy().prj(camera.combined).prj(motion.back);
            assertThat(found.x).isCloseTo(was.x, within(0.004f));
            assertThat(found.y).isCloseTo(was.y, within(0.004f));
        }
    }

    @Test
    void aCutBlursNothing() {
        look(0f, 0f, 0f, FRAME);
        assertThat(motion.shutter).as("the first picture").isZero();
        look(0.1f, 0f, 0f, FRAME);
        assertThat(motion.shutter).isPositive();
        look(50f, 0f, 0f, FRAME);
        assertThat(motion.shutter).as("to another place").isZero();
        look(50f, 0f, 1.5f, FRAME);
        assertThat(motion.shutter).as("another way").isZero();
        look(50f, 0f, 1.5f, 0f);
        assertThat(motion.shutter).as("a pause").isZero();
    }

    @Test
    void itLooksTheSameAtAnyFrameRate() {
        look(0f, 0f, 0f, FRAME);
        look(0.2f, 0f, 0f, 2f * FRAME);
        assertThat(motion.shutter).isCloseTo(0.5f, within(0.001f));
        look(0.21f, 0f, 0f, FRAME / 100f);
        assertThat(motion.shutter).as("not without end").isEqualTo(4f);
    }
}
