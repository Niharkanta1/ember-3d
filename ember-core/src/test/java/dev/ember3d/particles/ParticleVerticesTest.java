package dev.ember3d.particles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.particles.internal.ParticlePool;
import dev.ember3d.render.internal.BillboardSource;
import org.junit.jupiter.api.Test;

/**
 * Particle quads (F3-031), criterion 3, seen by a camera looking along -Z with +Y up (right is +X). Vertices are
 * position (3), texture coordinates (2) and colour (4).
 */
class ParticleVerticesTest {

    static final float EPS = 1e-4f;
    static final int F = BillboardSource.VERTEX_FLOATS;

    final ParticlePool pool = new ParticlePool();
    final PerspectiveCamera camera = new PerspectiveCamera();   // direction (0, 0, -1), up (0, 1, 0)
    final float[] out = new float[pool.capacity() * 4 * F];

    ParticleEffect still(float size) {
        ParticleEffect e = new ParticleEffect().setSpeed(0f, 0f).setLifetime(1f, 1f).setSizes(size, size);
        e.count = 1;
        e.randomRotation = false;
        return e;
    }

    float[] vertex(int quad, int corner) {
        float[] v = new float[F];
        System.arraycopy(out, (quad * 4 + corner) * F, v, 0, F);
        return v;
    }

    @Test
    void aQuadFacesTheCameraWithItsColourAndSizeOverLife() {
        ParticleEffect e = still(2f).setColors(new Color(1f, 0f, 0f, 1f), new Color(0f, 0f, 1f, 0f));
        e.endSize = 1f;
        pool.burst(e, 1f, 2f, 3f, 0f, 1f, 0f);
        assertThat(pool.write(out, camera)).isEqualTo(1);
        assertThat(vertex(0, 0)).containsExactly(new float[] {0f, 1f, 3f, 0f, 1f, 1f, 0f, 0f, 1f}, within(EPS));
        assertThat(vertex(0, 1)).containsExactly(new float[] {2f, 1f, 3f, 1f, 1f, 1f, 0f, 0f, 1f}, within(EPS));
        assertThat(vertex(0, 2)).containsExactly(new float[] {2f, 3f, 3f, 1f, 0f, 1f, 0f, 0f, 1f}, within(EPS));
        assertThat(vertex(0, 3)).containsExactly(new float[] {0f, 3f, 3f, 0f, 0f, 1f, 0f, 0f, 1f}, within(EPS));

        pool.update(0.5f);   // half its life: size 1.5, colour half way
        pool.write(out, camera);
        assertThat(vertex(0, 0)).containsExactly(new float[] {0.25f, 1.25f, 3f, 0f, 1f, 0.5f, 0f, 0.5f, 0.5f},
                within(EPS));
    }

    @Test
    void itTurnsByItsAngleAboutTheViewDirection() {
        ParticleEffect e = still(2f);
        e.minSpin = 900f;
        e.maxSpin = 900f;
        pool.burst(e, 0f, 0f, 0f, 0f, 1f, 0f);
        pool.update(0.1f);   // 90 degrees
        pool.write(out, camera);
        // corner 0 (texture 0,1) moves from bottom left to bottom right
        assertThat(vertex(0, 0)[0]).isCloseTo(1f, within(1e-3f));
        assertThat(vertex(0, 0)[1]).isCloseTo(-1f, within(1e-3f));
    }

    @Test
    void aStretchedParticleLiesAlongItsMotionAcrossTheView() {
        ParticleEffect e = still(0.2f).setSpeed(4f, 4f);
        e.spread = 0f;
        e.stretch = 0.5f;
        pool.burst(e, 0f, 0f, 0f, 1f, 0f, 0f);
        pool.write(out, camera);
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        for (int c = 0; c < 4; c++) {
            float[] v = vertex(0, c);
            minX = Math.min(minX, v[0]);
            maxX = Math.max(maxX, v[0]);
            minY = Math.min(minY, v[1]);
            maxY = Math.max(maxY, v[1]);
        }
        assertThat(maxX - minX).isCloseTo(2.2f, within(EPS));   // size + speed × stretch
        assertThat(maxY - minY).isCloseTo(0.2f, within(EPS));

        pool.clear();
        e.minSpeed = 0f;   // standing still: a plain quad
        e.maxSpeed = 0f;
        pool.burst(e, 0f, 0f, 0f, 1f, 0f, 0f);
        pool.write(out, camera);
        assertThat(vertex(0, 1)[0] - vertex(0, 0)[0]).isCloseTo(0.2f, within(EPS));
    }

    @Test
    void quadsAreWrittenGroupedByTextureAndBlend() {
        ParticleEffect glow = still(1f);
        ParticleEffect smoke = still(1f);
        smoke.texture = "texture.smoke";
        smoke.additive = false;
        ParticleEffect smokeGlow = still(1f);
        smokeGlow.texture = "texture.smoke";
        pool.burst(glow, 0f, 0f, 0f, 0f, 1f, 0f);
        pool.burst(smoke, 10f, 0f, 0f, 0f, 1f, 0f);
        pool.burst(glow, 0f, 0f, 0f, 0f, 1f, 0f);
        pool.burst(smokeGlow, 20f, 0f, 0f, 0f, 1f, 0f);
        pool.burst(smoke, 10f, 0f, 0f, 0f, 1f, 0f);
        assertThat(pool.write(out, camera)).isEqualTo(5);
        assertThat(pool.groups()).isEqualTo(3);
        assertThat(pool.groupTexture(0)).isNull();
        assertThat(pool.groupAdditive(0)).isTrue();
        assertThat(pool.groupTexture(1)).isEqualTo("texture.smoke");
        assertThat(pool.groupAdditive(1)).isFalse();
        assertThat(pool.groupAdditive(2)).isTrue();
        assertThat(new int[] {pool.groupCount(0), pool.groupCount(1), pool.groupCount(2)}).containsExactly(2, 2, 1);
        assertThat(new int[] {pool.groupStart(0), pool.groupStart(1), pool.groupStart(2)}).containsExactly(0, 2, 4);
        assertThat(vertex(0, 0)[0]).isCloseTo(-0.5f, within(EPS));
        assertThat(vertex(1, 0)[0]).isCloseTo(-0.5f, within(EPS));
        assertThat(vertex(2, 0)[0]).isCloseTo(9.5f, within(EPS));
        assertThat(vertex(3, 0)[0]).isCloseTo(9.5f, within(EPS));
        assertThat(vertex(4, 0)[0]).isCloseTo(19.5f, within(EPS));
    }
}
