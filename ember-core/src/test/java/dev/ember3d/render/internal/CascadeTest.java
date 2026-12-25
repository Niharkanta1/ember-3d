package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** F3-155: how the sun's maps are split, and that they move by whole points. */
class CascadeTest {

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
    }

    private static final int SIZE = 2048;
    private final Vector3 sun = new Vector3(-0.5f, -1f, -0.35f).nor();
    private final PerspectiveCamera camera = new PerspectiveCamera(67f, 1920f, 1080f);
    private final Cascades cascades = new Cascades();

    private void place(boolean around) {
        camera.near = 0.1f;
        camera.far = 300f;
        camera.update();
        cascades.place(camera.position, camera.direction, camera.near,
                (float) Math.tan(Math.toRadians(camera.fieldOfView * 0.5f)),
                camera.viewportWidth / camera.viewportHeight, sun, 4, SIZE, 150f, 0.7f, around);
    }

    @Test
    void splitsGoFromEvenToMostlyNear() {
        assertThat(Cascades.end(3, 4, 150f, 0.7f)).isCloseTo(150f, within(0.01f));
        assertThat(Cascades.end(1, 4, 150f, 0f)).isCloseTo(75.25f, within(0.01f));
        assertThat(Cascades.end(0, 4, 150f, 1f)).isLessThan(3f);
        assertThat(Cascades.end(0, 4, 150f, 0.7f)).isBetween(10f, 15f);
        for (int i = 1; i < 4; i++) {
            assertThat(Cascades.end(i, 4, 150f, 0.7f)).isGreaterThan(Cascades.end(i - 1, 4, 150f, 0.7f));
        }
    }

    @Test
    void whatTheCameraSeesLiesInItsMap() {
        Random random = new Random(155);
        Vector3 p = new Vector3();
        for (int frame = 0; frame < 200; frame++) {
            camera.position.add(random.nextFloat() * 0.2f, 0f, random.nextFloat() * 0.1f);
            camera.direction.rotate(Vector3.Y, 1f);
            place(false);
            float from = camera.near;
            for (int i = 0; i < 4; i++) {
                float depth = from + (cascades.end(i) - from) * random.nextFloat();
                float up = (float) Math.tan(Math.toRadians(camera.fieldOfView * 0.5f)) * (random.nextInt(2) * 2 - 1);
                float side = up * 1920f / 1080f * (random.nextInt(2) * 2 - 1);
                p.set(camera.direction).crs(camera.up).nor().scl(side).mulAdd(camera.up, up).add(camera.direction);
                p.scl(depth / p.dot(camera.direction)).add(camera.position);
                assertThat(cascades.passes[i].camera.frustum.pointInFrustum(p)).as("frame %d, map %d", frame, i)
                        .isTrue();
                from = cascades.end(i);
            }
        }
    }

    @Test
    void aMapMovesByWholePointsAndKeepsItsSize() {
        Vector3 fixed = new Vector3(3f, 0f, -4f);
        Vector3 p = new Vector3();
        float[] x = new float[4];
        float[] y = new float[4];
        float[] size = new float[4];
        for (int frame = 0; frame < 300; frame++) {
            camera.position.add(0.013f, 0.002f, 0.007f);
            camera.direction.rotate(Vector3.Y, 0.21f);
            place(false);
            for (int i = 0; i < 4; i++) {
                p.set(fixed).prj(cascades.passes[i].camera.combined);
                float px = (p.x * 0.5f + 0.5f) * SIZE;
                float py = (p.y * 0.5f + 0.5f) * SIZE;
                if (frame > 0) {
                    assertThat(cascades.radius[i]).isEqualTo(size[i]);
                    assertThat(Math.abs(px - x[i] - Math.round(px - x[i]))).as("map %d", i).isLessThan(0.02f);
                    assertThat(Math.abs(py - y[i] - Math.round(py - y[i]))).as("map %d", i).isLessThan(0.02f);
                }
                x[i] = px;
                y[i] = py;
                size[i] = cascades.radius[i];
            }
        }
    }

    @Test
    void farMapsAreDrawnEverySecondFrameWhileTheSunStands() {
        place(false);
        int[] drawn = new int[4];
        for (int frame = 0; frame < 10; frame++) {
            place(false);
            for (int i = 0; i < 4; i++) {
                drawn[i] += cascades.passes[i].draw ? 1 : 0;
            }
        }
        assertThat(drawn).containsExactly(10, 10, 5, 5);
        sun.rotate(Vector3.Y, 1f);
        place(false);
        assertThat(cascades.passes[2].draw && cascades.passes[3].draw).isTrue();
        camera.position.x += 100f;   // a jump
        place(false);
        assertThat(cascades.passes[2].draw && cascades.passes[3].draw).isTrue();
    }

    @Test
    void forAProbeTheyLieAroundIt() {
        place(true);
        for (int i = 0; i < 4; i++) {
            float r = cascades.end(i) * 0.99f;
            for (Vector3 d : new Vector3[] {Vector3.X, Vector3.Y, Vector3.Z}) {
                for (int s = -1; s <= 1; s += 2) {
                    Vector3 p = new Vector3(camera.position).mulAdd(d, r * s);
                    assertThat(cascades.passes[i].camera.frustum.pointInFrustum(p)).isTrue();
                }
            }
        }
    }
}
