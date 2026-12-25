package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The lists of lamps for the blocks of a view (F3-156), against a slow check of single points. */
class LightBlocksTest {

    static {
        GdxNativesLoader.load();
    }

    private final Random random = new Random(156);
    private final LightBlocks blocks = new LightBlocks();
    private final Vector3 at = new Vector3();
    private final Vector3 way = new Vector3();

    private float in(float low, float high) {
        return low + random.nextFloat() * (high - low);
    }

    /** Points everywhere in the view: each lamp that reaches one is in the list of its block. */
    private void checkPoints(Camera camera, int lamps) {
        Vector3[] places = new Vector3[lamps];
        Vector3[] ways = new Vector3[lamps];
        float[] ranges = new float[lamps];
        float[] outer = new float[lamps];
        blocks.begin(camera);
        for (int i = 0; i < lamps; i++) {
            places[i] = new Vector3(in(-30f, 30f), in(-3f, 8f), in(-30f, 30f));
            ranges[i] = in(1f, 12f);
            if (i % 3 == 0) {
                ways[i] = new Vector3(in(-1f, 1f), in(-1f, 1f), in(-1f, 1f)).nor();
                outer[i] = (float) Math.cos(Math.toRadians(in(10f, 85f)));
            }
            // the red says which one it is, as the lists count only those in the view
            blocks.offer(places[i], ranges[i], 1f + i, 0f, 0f, -1f, ways[i], ways[i] == null ? 0f : 10f,
                    ways[i] == null ? 1f : -outer[i] * 10f, 1f);
        }
        blocks.finish(LightBlocks.MOST);
        assertThat(blocks.dropped).isZero();
        int reached = 0;
        for (int n = 0; n < 20_000; n++) {
            at.set(in(-1f, 1f), in(-1f, 1f), in(-1f, 1f)).prj(camera.invProjectionView);
            if (n % 2 == 0) {   // most points of a projection are near its far end
                at.sub(camera.position).scl(random.nextFloat()).add(camera.position);
            }
            if (!camera.frustum.pointInFrustum(at)) {
                continue;
            }
            int block = blocks.block(at.x, at.y, at.z);
            for (int i = 0; i < lamps; i++) {
                way.set(at).sub(places[i]);
                float d = way.len();
                if (d >= ranges[i] || ways[i] != null && way.dot(ways[i]) / d <= outer[i]) {
                    continue;
                }
                reached++;
                assertThat(listed(block, 1f + i)).as("lamp %d at %s, %s m away", i, at, d).isTrue();
            }
        }
        assertThat(reached).isGreaterThan(Math.min(1000, lamps * 8));
    }

    private boolean listed(int block, float red) {
        for (int k = 0;; k++) {
            int lamp = blocks.lamp(block, k);
            if (lamp < 0) {
                return false;
            }
            if (blocks.lamps[lamp * LightBlocks.FLOATS + 4] == red) {
                return true;
            }
        }
    }

    private static PerspectiveCamera view(float yaw) {
        PerspectiveCamera c = new PerspectiveCamera(67f, 1600f, 900f);
        c.near = 0.1f;
        c.far = 120f;
        c.position.set(2f, 1.7f, -12f);
        c.direction.set(0f, -0.1f, 1f).rotate(Vector3.Y, yaw).nor();
        c.normalizeUp();
        c.update();
        return c;
    }

    @Test
    void aPointsBlockListsEveryLampThatReachesIt() {
        for (int i = 0; i < 4; i++) {
            checkPoints(view(i * 40f - 60f), 200);
        }
    }

    @Test
    void soItDoesInAViewWithoutPerspective() {
        OrthographicCamera c = new OrthographicCamera(40f, 22.5f);
        c.near = 0.1f;
        c.far = 80f;
        c.position.set(0f, 30f, 0f);
        c.direction.set(0f, -1f, 0.2f).nor();
        c.up.set(Vector3.Z);
        c.normalizeUp();
        c.update();

        checkPoints(c, 200);
    }

    @Test
    void theBitsForFewLampsSayTheSameAsTheLists() {
        checkPoints(view(20f), 32);
        assertThat(blocks.count).isBetween(8, 32);
        for (int b = 0; b < LightBlocks.COUNT; b++) {
            int mask = 0;
            for (int k = 0; blocks.lamp(b, k) >= 0; k++) {
                mask |= 1 << blocks.lamp(b, k);
            }
            assertThat(blocks.mask(b)).isEqualTo(mask);
        }
    }

    @Test
    void listsAreShortWhereLampsReachLittle() {
        blocks.begin(view(0f));
        for (int i = 0; i < 100; i++) {
            blocks.offer(at.set((i % 10 - 4.5f) * 4f, 2f, i / 10 * 6f), 3f, 1f, 1f, 1f, -1f, null, 0f, 1f, 1f);
        }
        blocks.finish(LightBlocks.MOST);

        assertThat(blocks.fullest).isBetween(1, 25);
        assertThat(blocks.entryCount).isLessThan(LightBlocks.ENTRIES / 4);
    }

    @Test
    void lampsOutsideTheViewAndDarkOnesAreLeftOut() {
        blocks.begin(view(0f));
        blocks.offer(at.set(2f, 1f, -40f), 5f, 1f, 1f, 1f, -1f, null, 0f, 1f, 1f);
        blocks.offer(at.set(2f, 1f, 0f), 5f, 0f, 0f, 0f, -1f, null, 0f, 1f, 1f);
        blocks.finish(LightBlocks.MOST);

        assertThat(blocks.count).isZero();
        assertThat(blocks.dropped).isZero();
        assertThat(blocks.fullest).isZero();
    }

    @Test
    void theWeakestGoFirstWhenThereAreTooMany() {
        blocks.begin(view(0f));
        for (int i = 0; i < 300; i++) {
            blocks.offer(at.set(2f, 1f, 5f), 6f, 1f + i * 7 % 300, 0f, 0f, -1f, null, 0f, 1f, 1f);
        }
        blocks.finish(64);

        assertThat(blocks.count).isEqualTo(64);
        assertThat(blocks.dropped).isEqualTo(236);
        for (int i = 0; i < 64; i++) {
            assertThat(blocks.lamps[i * LightBlocks.FLOATS + 4]).isGreaterThan(236f);
        }
    }

    @Test
    void soTheyDoWhenTheListsAreFull() {
        blocks.begin(view(0f));
        for (int i = 0; i < 256; i++) {
            blocks.offer(at.set(2f, 1.7f, -12f), 500f, 1f + i, 0f, 0f, -1f, null, 0f, 1f, 1f);
        }
        blocks.finish(LightBlocks.MOST);

        int fit = LightBlocks.ENTRIES / LightBlocks.COUNT;
        assertThat(blocks.count).isEqualTo(fit);
        assertThat(blocks.dropped).isEqualTo(256 - fit);
        assertThat(blocks.entryCount).isEqualTo(fit * LightBlocks.COUNT);
        assertThat(blocks.lamps[4]).as("the strongest").isEqualTo(256f);
    }
}
