package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.render.FogVolume;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Where a {@link FogVolume} is how thick (F3-166), and where the cells of lit fog begin. */
class FogVolumeTest {

    private final FogVolume fog = new FogVolume();
    private final LitFogCells.Volume volume = new LitFogCells.Volume();

    @BeforeAll
    static void natives() {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    @Test
    void aBoxIsFullInTheMiddleAndNothingFromItsSidesOn() {
        assertThat(volume.set(fog, new Matrix4().setToTranslation(10f, 1f, 0f))).isTrue();

        assertThat(volume.at(10f, 1f, 0f)).isEqualTo(0.2f, within(1e-5f));
        assertThat(volume.at(11.9f, 1f, 0f)).as("a metre from the side").isEqualTo(0.2f, within(1e-5f));
        assertThat(volume.at(12.5f, 1f, 0f)).as("half of the edge").isEqualTo(0.1f, within(1e-5f));
        assertThat(volume.at(13f, 1f, 0f)).isZero();
        assertThat(volume.at(10f, 2.01f, 0f)).isZero();
        assertThat(volume.at(30f, 1f, 0f)).isZero();
    }

    @Test
    void itTurnsAndGrowsWithItsTransform() {
        fog.size.set(4f, 2f, 1f);
        fog.edge = 0.1f;
        volume.set(fog, new Matrix4().set(new Vector3(0f, 0f, 5f), new Quaternion(Vector3.Y, 90f),
                new Vector3(2f, 1f, 1f)));

        assertThat(volume.at(0f, 0f, 8.8f)).as("its long side lies along Z").isEqualTo(0.2f, within(1e-5f));
        assertThat(volume.at(0f, 0f, 9.1f)).isZero();
        assertThat(volume.at(0.6f, 0f, 5f)).isZero();
    }

    @Test
    void aBallHasNoCorners() {
        fog.round = true;
        fog.size.set(6f, 6f, 6f);
        volume.set(fog, new Matrix4());

        assertThat(volume.at(0f, 1.9f, 0f)).isEqualTo(0.2f, within(1e-5f));
        assertThat(volume.at(0f, 3.01f, 0f)).isZero();
        assertThat(volume.at(2f, 2f, 2f)).isZero();
    }

    @Test
    void nowhereDoesItsThicknessStep() {
        Random r = new Random(3);
        for (int k = 0; k < 40; k++) {
            fog.round = k % 2 == 0;
            fog.size.set(1f + r.nextFloat() * 8f, 1f + r.nextFloat() * 4f, 1f + r.nextFloat() * 8f);
            fog.edge = 0.5f + r.nextFloat() * 3f;   // wider than a thin box has room for: it is cut to fit
            volume.set(fog, new Matrix4().setToRotation(r.nextFloat(), 1f, r.nextFloat(), r.nextInt(360)));
            Vector3 way = new Vector3(r.nextFloat() - 0.5f, r.nextFloat() - 0.5f, r.nextFloat() - 0.5f).nor();
            float before = 0f;
            for (float d = -10f; d < 10f; d += 0.01f) {
                float now = volume.at(way.x * d, way.y * d, way.z * d);
                assertThat(Math.abs(now - before)).isLessThan(0.2f * 0.05f);
                before = now;
            }
            assertThat(volume.at(0f, 0f, 0f)).isEqualTo(0.2f, within(1e-5f));
        }
    }

    @Test
    void oneWithoutSizeOrThicknessIsLeftOut() {
        fog.size.y = 0f;
        assertThat(volume.set(fog, new Matrix4())).isFalse();
        fog.size.y = 1f;
        fog.thickness = 0f;
        assertThat(volume.set(fog, new Matrix4())).isFalse();
        fog.thickness = Float.NaN;
        assertThat(volume.set(fog, new Matrix4())).isFalse();
        fog.thickness = 1f;
        assertThat(volume.set(fog, new Matrix4().setToScaling(1f, 0f, 1f))).isFalse();
    }

    @Test
    void aCameraAboveTheTopHasItsCellsWhereFogCanBe() {
        PerspectiveCamera c = new PerspectiveCamera(60f, 16f, 9f);
        c.near = 0.1f;
        c.position.set(0f, 40f, 0f);
        c.direction.set(0f, -1f, -1f).nor();
        c.normalizeUp();
        c.update();
        float start = LitFogCells.start(c, 10f);
        assertThat(start).isBetween(20f, 40f);
        // nowhere in the picture is there a place below the top that is nearer
        for (int corner = 4; corner < 8; corner++) {
            Vector3 way = new Vector3(c.frustum.planePoints[corner]).sub(c.position);
            way.scl(1f / way.dot(c.direction));
            assertThat(c.position.y + way.y * start * 0.999f).isGreaterThanOrEqualTo(10f);
        }
        assertThat(LitFogCells.start(c, 50f)).isEqualTo(0.1f);
    }
}
