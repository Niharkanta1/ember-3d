package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.Decals;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.Test;

/** Decal slots without GL (F3-018): placement, lifetime and fade, recycling, handles, capacity, misuse, allocation. */
class DecalsTest {

    final DecalPool decals = new DecalPool();
    final float[] out = new float[Decals.DEFAULT_CAPACITY * 4 * DecalPool.VERTEX_FLOATS];

    @Test
    void aFloorDecalIsASquareLiftedOffTheSurfaceAndTurnedAboutTheNormal() {
        decals.spawn(new DecalStyle("texture.scorch").setSize(2f), 5f, 0f, -3f, 0f, 3f, 0f, 0f);
        assertThat(decals.write(out)).isEqualTo(1);

        // corners (0,0), (1,0), (1,1), (0,1) of the texture; up-facing: u = +x, v = -z
        assertCorner(0, 4f, 0.01f, -2f);
        assertCorner(1, 6f, 0.01f, -2f);
        assertCorner(2, 6f, 0.01f, -4f);
        assertCorner(3, 4f, 0.01f, -4f);
        assertThat(out[3]).isZero();
        assertThat(out[4]).as("texture v of the first corner").isEqualTo(1f);

        decals.clear();
        decals.spawn(new DecalStyle("texture.scorch").setSize(2f), 0f, 0f, 0f, 0f, 1f, 0f, 90f);
        decals.write(out);
        assertCorner(0, 1f, 0.01f, 1f);   // u turned from +x to -z (right-handed about +y)
        assertCorner(1, 1f, 0.01f, -1f);
    }

    @Test
    void aWallDecalStandsUpright() {
        // a wall facing +z: u = +x, v = +y (up)
        decals.spawn(new DecalStyle("texture.hole").setSize(1f, 0.5f), 0f, 2f, 0f, 0f, 0f, 1f, 0f);
        decals.write(out);
        assertCorner(0, -0.5f, 1.75f, 0.01f);
        assertCorner(2, 0.5f, 2.25f, 0.01f);
    }

    @Test
    void decalsFadeAtTheEndOfTheirLifetimeAndThenGo() {
        DecalStyle style = new DecalStyle("texture.scorch").setLifetime(4f, 2f);
        style.color.set(1f, 0.5f, 0.25f, 0.8f);
        decals.spawn(style, 0f, 0f, 0f, 0f, 1f, 0f, 0f);
        decals.update(2f);
        decals.write(out);
        assertThat(out[5]).isEqualTo(1f);
        assertThat(out[6]).isEqualTo(0.5f);
        assertThat(out[8]).as("not fading yet").isEqualTo(0.8f, within(1e-6f));

        decals.update(1f);
        decals.write(out);
        assertThat(out[8]).as("half way through the fade").isEqualTo(0.4f, within(1e-6f));

        decals.update(1f);
        assertThat(decals.count()).isZero();
        assertThat(decals.write(out)).isZero();
    }

    @Test
    void whenFullTheOldestIsReplacedAndStaleHandlesDoNothing() {
        decals.setCapacity(3);
        DecalStyle style = new DecalStyle("texture.scorch");
        int first = decals.spawn(style, 1f, 0f, 0f, 0f, 1f, 0f, 0f);
        int second = decals.spawn(style, 2f, 0f, 0f, 0f, 1f, 0f, 0f);
        decals.spawn(style, 3f, 0f, 0f, 0f, 1f, 0f, 0f);
        int fourth = decals.spawn(style, 4f, 0f, 0f, 0f, 1f, 0f, 0f);

        assertThat(decals.count()).isEqualTo(3);
        assertThat(decals.despawn(first)).as("replaced by the fourth").isFalse();
        assertThat(fourth & 0xffff).as("the fourth reuses the first's slot").isEqualTo(first & 0xffff);
        assertThat(decals.despawn(second)).isTrue();
        assertThat(decals.despawn(second)).isFalse();
        assertThat(decals.count()).isEqualTo(2);

        decals.write(out);
        assertThat(out[0]).as("spawn order kept: the third first").isEqualTo(2.5f);
    }

    @Test
    void decalsAreWrittenGroupedByTexture() {
        decals.spawn(new DecalStyle("texture.a"), 0f, 0f, 0f, 0f, 1f, 0f, 0f);
        decals.spawn(new DecalStyle("texture.b"), 10f, 0f, 0f, 0f, 1f, 0f, 0f);
        decals.spawn(new DecalStyle("texture.a"), 20f, 0f, 0f, 0f, 1f, 0f, 0f);

        assertThat(decals.write(out)).isEqualTo(3);
        assertThat(decals.textures()).containsExactly("texture.a", "texture.b");
        assertThat(decals.groupStart(0)).isZero();
        assertThat(decals.groupCount(0)).isEqualTo(2);
        assertThat(decals.groupStart(1)).isEqualTo(2);
        assertThat(out[2 * 4 * DecalPool.VERTEX_FLOATS]).as("texture.b's decal last").isEqualTo(9.5f);
    }

    @Test
    void shrinkingKeepsTheNewestDecals() {
        DecalStyle style = new DecalStyle("texture.scorch");
        for (int i = 0; i < 5; i++) {
            decals.spawn(style, i, 0f, 0f, 0f, 1f, 0f, 0f);
        }
        decals.setCapacity(2);
        assertThat(decals.capacity()).isEqualTo(2);
        assertThat(decals.count()).isEqualTo(2);
        decals.write(out);
        assertThat(out[0]).isEqualTo(2.5f);
        assertThat(out[4 * DecalPool.VERTEX_FLOATS]).isEqualTo(3.5f);
    }

    @Test
    void misuseIsRefusedWithTheValue() {
        DecalStyle style = new DecalStyle("texture.scorch");
        assertThatThrownBy(() -> decals.spawn(null, 0f, 0f, 0f, 0f, 1f, 0f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("style is null");
        assertThatThrownBy(() -> decals.spawn(new DecalStyle(null), 0f, 0f, 0f, 0f, 1f, 0f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("DecalStyle has no texture and no material");
        assertThatThrownBy(() -> decals.spawn(style, 0f, 0f, 0f, 0f, 0f, 0f, 0f))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Decal normal must not be zero, got (0.0, 0.0, 0.0)");
        assertThatThrownBy(() -> decals.spawn(new DecalStyle("t").setSize(0f), 0f, 0f, 0f, 0f, 1f, 0f, 0f))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("DecalStyle 't' size must be > 0, got 0.0 x 0.0");
        assertThatThrownBy(() -> decals.setCapacity(0)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Decal capacity must be 1 to 16384, got 0");
        assertThat(decals.despawn(-1)).isFalse();
        assertThat(decals.despawn(12345)).isFalse();
    }

    @Test
    void spawningAgeingAndWritingAllocateNothing() {
        DecalStyle style = new DecalStyle("texture.scorch").setLifetime(1f, 0.5f);
        Runnable frame = () -> {
            int h = decals.spawn(style, 1f, 0f, 2f, 0f, 1f, 0f, 30f);
            decals.spawn(style, 3f, 1f, 2f, 1f, 0f, 0f, 60f);
            decals.despawn(h);
            decals.update(0.016f);
            decals.write(out);
        };
        for (int i = 0; i < 500; i++) {
            frame.run();
        }
        com.sun.management.ThreadMXBean threads =
                (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = Long.MAX_VALUE;
        for (int w = 0; w < 5; w++) {
            long before = threads.getThreadAllocatedBytes(id);
            for (int i = 0; i < 1000; i++) {
                frame.run();
            }
            allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
        }
        assertThat(allocated).as("bytes allocated by 1000 decal frames (fewest of five windows)").isZero();
    }

    private void assertCorner(int corner, float x, float y, float z) {
        int o = corner * DecalPool.VERTEX_FLOATS;
        assertThat(out[o]).as("corner " + corner + " x").isEqualTo(x, within(1e-5f));
        assertThat(out[o + 1]).as("corner " + corner + " y").isEqualTo(y, within(1e-5f));
        assertThat(out[o + 2]).as("corner " + corner + " z").isEqualTo(z, within(1e-5f));
    }
}
