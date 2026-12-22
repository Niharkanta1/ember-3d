package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.utils.GdxNativesLoader;
import org.junit.jupiter.api.Test;

/** How often the picture is drawn over (F3-122). */
class OverdrawEstimateTest {

    private static final float[] WHOLE = {-8, -4.5f, 0, 8, -4.5f, 0, 8, 4.5f, 0, -8, 4.5f, 0};
    private static final float[] QUARTER = {0, 0, 0, 8, 0, 0, 8, 4.5f, 0, 0, 4.5f, 0};

    @Test
    void quadsAreCountedWhereTheyAre() {
        GdxNativesLoader.load();
        OrthographicCamera camera = new OrthographicCamera(16f, 9f);
        camera.position.set(0f, 0f, 5f);
        camera.update();
        float[] corners = new float[36];
        System.arraycopy(WHOLE, 0, corners, 0, 12);
        System.arraycopy(QUARTER, 0, corners, 12, 12);
        System.arraycopy(QUARTER, 0, corners, 24, 12);
        Overdraw drawn = new Overdraw();
        drawn.count(corners, 3, camera);
        assertThat(drawn.screens()).isCloseTo(1.5f, within(0.05f));
        assertThat(drawn.most()).isEqualTo(3);
        assertThat(drawn.layers[Overdraw.WIDE - 1]).as("above and right").isEqualTo(3);
        assertThat(drawn.layers[0]).as("above and left").isEqualTo(1);
        drawn.count(corners, 0, camera);
        assertThat(drawn.screens()).isZero();
    }
}
