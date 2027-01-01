package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.render.internal.BillboardSource;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Particles around the camera and the wind (F3-074, criteria 2, 3, 4 and 6). */
class SurroundTest {

    static {
        com.badlogic.gdx.utils.GdxNativesLoader.load();   // the camera multiplies matrices natively
    }

    private static final float FRAME = 1f / 60f;
    private static final float[] BOX = {16f, 10f, 16f};
    private static final float[] DOWN = {0f, -1f, 0f};

    private final ParticlePool pool = new ParticlePool();
    private final SurroundPool around = pool.surrounding();
    private final PerspectiveCamera camera = new PerspectiveCamera(60f, 1600f, 900f);
    private final float[] out = new float[SurroundPool.CAPACITY * 4 * BillboardSource.VERTEX_FLOATS];

    SurroundTest() {
        pool.setSeed(1);
        around.setSeed(1);
        camera.position.set(0f, 2f, 0f);
        camera.direction.set(0f, 0f, -1f);
        camera.update();
    }

    @Test
    void onlyThoseOutOfThePictureAreLeftOut() {
        pool.define("still", still());
        pool.surround("still", 2000);
        camera.direction.set(0.5f, -0.4f, -0.8f).nor();
        camera.normalizeUp();
        camera.update();
        frame(FRAME);
        float[][] at = places("still");
        int left = 0;
        for (int i = 0; i < 2000; i++) {
            boolean in = camera.frustum.pointInFrustum(at[i][0], at[i][1], at[i][2]);
            boolean drawn = out[i * 4 * BillboardSource.VERTEX_FLOATS + 8] > 0f;
            if (in) {
                assertThat(drawn).as("particle " + i).isTrue();
            }
            left += drawn ? 0 : 1;
        }
        assertThat(left).as("left out").isGreaterThan(500);
    }

    private void frame(float delta) {
        pool.update(delta);
        around.look(camera);
        around.update(delta);
        around.write(out, camera);
    }

    private void frames(int n) {
        for (int i = 0; i < n; i++) {
            frame(FRAME);
        }
    }

    private static ParticleEffect still() {
        ParticleEffect e = new ParticleEffect().setSpeed(0f, 0f).setLifetime(5f, 5f);
        e.endColor.a = 1f;
        return e;
    }

    private float[][] places(String effect) {
        float[][] p = new float[SurroundPool.CAPACITY][];
        around.each(effect, (i, x, y, z, shown) -> p[i] = new float[] {x, y, z, shown});
        return p;
    }

    @Test
    void theirNumberStaysWhatWasAskedForWhereverTheCameraGoes() {
        pool.setDensity(0.5f);
        pool.surround("ember.snow", 400);
        frame(FRAME);
        assertThat(around.count()).isEqualTo(200);
        for (int i = 0; i < 600; i++) {
            camera.position.x += 0.1f;
            camera.direction.set((float) Math.sin(i * 0.05), 0f, (float) Math.cos(i * 0.05));
            if (i % 100 == 99) {
                camera.position.z += 300f;   // a jump
            }
            frame(FRAME);
            assertThat(around.count()).isEqualTo(200);
        }
        float cx = camera.position.x + camera.direction.x * 8f;
        float cz = camera.position.z + camera.direction.z * 8f;
        around.each("ember.snow", (i, x, y, z, shown) -> {
            assertThat(x).isBetween(cx - 8.01f, cx + 8.01f);
            assertThat(y).isBetween(2f - 5.01f, 2f + 5.01f);
            assertThat(z).isBetween(cz - 8.01f, cz + 8.01f);
        });
    }

    @Test
    void movingTheCameraLeavesThemWhereTheyAre() {
        pool.define("still", still());
        pool.surround("still", 300);
        frame(FRAME);
        float[][] before = places("still");
        camera.position.x += 1f;
        frame(FRAME);
        float[][] after = places("still");
        int stayed = 0;
        for (int i = 0; i < 300; i++) {
            float moved = after[i][0] - before[i][0];
            assertThat(moved == 0f || Math.abs(moved - 16f) < 0.001f).as("moved by " + moved).isTrue();
            stayed += moved == 0f ? 1 : 0;
        }
        assertThat(stayed).isBetween(260, 299);   // a sixteenth of them came in on the other side
    }

    @Test
    void theyAreFaintAtTheBoxesSidesAndNearTheEye() {
        pool.define("still", still());
        pool.surround("still", 2000);
        frame(FRAME);
        float[][] at = places("still");
        int checked = 0;
        for (int i = 0; i < 2000; i++) {
            float alpha = out[i * 4 * BillboardSource.VERTEX_FLOATS + 8];
            float side = 8f - Math.abs(at[i][0]);
            if (side < 0.16f) {
                assertThat(alpha).isLessThan(0.11f);
                checked++;
            }
            if (-at[i][2] < 0.3f) {
                assertThat(alpha).isZero();
                checked++;
            }
        }
        assertThat(checked).isGreaterThan(20);
        assertThat(out[8]).isBetween(0f, 1f);
    }

    @Test
    void moreComeUpSlowlyAndFewerGoAwayOverTheirLifetime() {
        pool.surround("ember.rain", 100);
        frame(FRAME);
        assertThat(places("ember.rain")[0][3]).as("there from a world's first frame on").isEqualTo(1f);
        pool.surround("ember.rain", 200);
        frame(FRAME);
        assertThat(around.count()).isEqualTo(200);
        assertThat(places("ember.rain")[150][3]).isLessThan(0.05f);
        frames(70);
        assertThat(places("ember.rain")[150][3]).isEqualTo(1f);
        pool.surround("ember.rain", 0);
        frames(45);
        assertThat(around.count()).isEqualTo(200);
        assertThat(places("ember.rain")[0][3]).isBetween(0.4f, 0.6f);
        frames(60);
        assertThat(around.count()).isZero();
    }

    @Test
    void theEnvironmentsStayWithAWorldsChangeAndTheGamesEnd() {
        around.beginAir();
        around.air("ember.dust", 50f, BOX, DOWN);
        around.endAir();
        pool.surround("ember.snow", 30);
        frame(FRAME);
        assertThat(around.count()).isEqualTo(80);
        pool.surround("ember.leaves", 7);   // by the new scene, before its first frame
        around.clear();
        frame(FRAME);
        assertThat(around.count()).isEqualTo(57);
        // of the same effect the game's goes first
        pool.surround("ember.dust", 10);
        frames(60 * 5);
        assertThat(around.count()).isEqualTo(17);
        // an environment without it
        pool.surround("ember.dust", 0);
        around.beginAir();
        around.endAir();
        frames(60 * 5);
        assertThat(around.count()).isEqualTo(7);
    }

    @Test
    void theyTakeNoBurstsPlaceAndShareTheRoomThereIs() {
        pool.setCapacity(64);
        pool.surround("ember.rain", 3000);
        pool.surround("ember.snow", 3000);
        frame(FRAME);
        assertThat(around.count()).isBetween(4090, SurroundPool.CAPACITY);
        assertThat(pool.emit(new ParticleEffect(), 0f, 0f, 0f, 0f, 1f, 0f, 64)).isEqualTo(64);
        assertThat(pool.dropped()).isZero();
    }

    @Test
    void windCarriesLeavesMoreThanRain() {
        pool.surround("ember.leaves", 200);
        pool.surround("ember.rain", 200);
        pool.setGusts(0f);
        pool.wind().set(2f, 0f, 0f);
        frame(FRAME);
        float leaves = drift("ember.leaves");
        assertThat(leaves).isEqualTo(2f * pool.effect("ember.leaves").windShare, within(0.35f));
        assertThat(drift("ember.rain")).isEqualTo(2f * pool.effect("ember.rain").windShare, within(0.1f));
        assertThat(leaves).isGreaterThan(1.5f * drift("ember.rain"));
    }

    /** Metres per second along X over ten frames, on average, with what wrapped around left out. */
    private float drift(String effect) {
        float[][] before = places(effect);
        frames(10);
        float[][] after = places(effect);
        float sum = 0f;
        int n = 0;
        for (int i = 0; i < 200; i++) {
            float way = after[i][0] - before[i][0];
            if (Math.abs(way) < 2f && Math.abs(after[i][2] - before[i][2]) < 2f) {
                sum += way;
                n++;
            }
        }
        return sum / n / (10 * FRAME);
    }

    @Test
    void gustsChangeTheWindSmoothlyAndOnAverageNot() {
        Wind wind = new Wind();
        wind.steady.set(0f, 0f, 4f);
        wind.gusts = 0.5f;
        float min = 9f;
        float max = 0f;
        float sum = 0f;
        Vector3 last = new Vector3();
        for (int i = 0; i < 60 * 120; i++) {
            wind.advance(FRAME);
            float speed = wind.now.len();
            assertThat(i == 0 ? 0f : wind.now.dst(last)).isLessThan(0.25f);
            last.set(wind.now);
            min = Math.min(min, speed);
            max = Math.max(max, speed);
            sum += speed;
        }
        assertThat(min).isBetween(1.9f, 3f);
        assertThat(max).isBetween(5f, 6.1f);
        assertThat(sum / (60 * 120)).isEqualTo(4f, within(0.4f));
    }

    @Test
    void theEnvironmentsWindIsWrittenAndEndsWithIt() {
        pool.wind().set(1f, 0f, 0f);
        around.wind(false, 0f, 0f, 0f);
        assertThat(pool.wind().x).as("the game's stays").isEqualTo(1f);
        around.wind(true, 0f, 3f, 0.2f);
        assertThat(pool.wind()).isEqualTo(new Vector3(0f, 0f, 3f));
        around.wind(false, 0f, 0f, 0f);
        assertThat(pool.wind().isZero()).isTrue();
    }

    @Test
    void burstsHaveWindFadeInAndFloorToo() {
        ParticleEffect e = new ParticleEffect().setSpeed(0f, 0f).setLifetime(2f, 2f);
        e.windShare = 0.5f;
        e.fadeIn = 0.5f;
        e.gravity = 1f;
        e.floor = -1f;
        pool.setGusts(0f);
        pool.wind().set(4f, 0f, 0f);
        pool.emit(e, 0f, 0f, 0f, 0f, 1f, 0f, 1);
        pool.update(0.5f);
        float[] at = new float[3];
        pool.position(0, at);
        assertThat(at[0]).isEqualTo(1f, within(1e-4f));
        pool.write(out, camera);
        assertThat(out[8]).isEqualTo(0.75f * 0.5f, within(1e-4f));   // a quarter of its life, half faded in
        for (int i = 0; i < 70; i++) {
            pool.update(FRAME);
        }
        assertThat(pool.count()).as("below its floor").isZero();
    }

    @Test
    void mistakesAreNamed() {
        assertThatThrownBy(() -> pool.surround("ember.rain", -1)).hasMessageContaining("-1");
        assertThatThrownBy(() -> pool.setDensity(2f)).hasMessageContaining("2.0");
        assertThatThrownBy(() -> pool.setGusts(-1f)).hasMessageContaining("-1.0");
        assertThatThrownBy(() -> pool.surround("ember.rain", 1, new Vector3(), DOWN_VECTOR))
                .hasMessageContaining("box");
        assertThatThrownBy(() -> pool.define("ember.rain", new ParticleEffect())).hasMessageContaining("ember.rain");
        pool.surround("nothing", 5);   // logged with the names there are
        frame(FRAME);
        assertThat(around.count()).isZero();
    }

    private static final Vector3 DOWN_VECTOR = new Vector3(0f, -1f, 0f);

    @Test
    void aFrameAllocatesNothing() {
        for (String effect : EffectLibrary.BUILT_IN) {
            pool.surround(effect, 200);
        }
        pool.wind().set(2f, 0f, 1f);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 8; batch++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 500; i++) {
                camera.position.x += 0.05f;
                around.beginAir();
                around.air("ember.snow", 100f, BOX, DOWN);
                around.endAir();
                around.wind(true, 1f, 1f, 0.5f);
                frame(FRAME);
            }
            best = Math.min(best, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(best).isLessThan(500);
    }

    @Test
    @Tag("timing")
    void threeThousandCostLittle() {
        pool.surround("ember.snow", 1500);
        pool.surround("ember.rain", 1500);
        pool.wind().set(2f, 0f, 1f);
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch < 8; batch++) {
            long start = System.nanoTime();
            frames(100);
            best = Math.min(best, System.nanoTime() - start);
        }
        float ms = best / 100 / 1e6f;
        System.out.println("3000 surrounding particles: " + ms + " ms a frame (best of 8)");
        assertThat(ms).as("ms a frame; the budget is 1").isLessThan(1f);
    }
}
