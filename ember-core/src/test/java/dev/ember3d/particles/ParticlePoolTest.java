package dev.ember3d.particles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.particles.internal.ParticlePool;
import org.junit.jupiter.api.Test;

/** The particle pool (F3-031), criteria 1-2: emission, motion, life, the full pool, capacity, seeds and misuse. */
class ParticlePoolTest {

    static final float EPS = 1e-4f;

    final ParticlePool pool = new ParticlePool();
    final float[] v = new float[3];
    final float[] p = new float[3];
    final float[] a = new float[2];

    ParticleEffect straight() {   // one particle, no spread: easy to follow
        ParticleEffect e = new ParticleEffect().setSpeed(2f, 2f).setLifetime(1f, 1f);
        e.spread = 0f;
        e.count = 1;
        return e;
    }

    @Test
    void aBurstThrowsCountParticlesInsideTheConeWithinTheRanges() {   // criterion 1
        ParticleEffect e = new ParticleEffect().setSpeed(2f, 5f).setLifetime(0.3f, 0.6f);
        e.count = 300;
        e.spread = 30f;
        assertThat(pool.burst(e, 1f, 2f, 3f, 5f, 0f, 0f)).isEqualTo(300);
        assertThat(pool.count()).isEqualTo(300);
        float cos30 = (float) Math.cos(Math.toRadians(30.0));
        float widest = 1f;
        for (int i = 0; i < 300; i++) {
            pool.position(i, p);
            assertThat(p).containsExactly(new float[] {1f, 2f, 3f}, within(EPS));
            pool.velocity(i, v);
            float speed = (float) Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
            assertThat(speed).isBetween(2f - EPS, 5f + EPS);
            float cos = v[0] / speed;
            assertThat(cos).isGreaterThanOrEqualTo(cos30 - EPS);
            widest = Math.min(widest, cos);
            pool.age(i, a);
            assertThat(a[0]).isZero();
            assertThat(a[1]).isBetween(0.3f, 0.6f);
        }
        assertThat(widest).as("the cone is used, not just its axis").isLessThan(0.9f);

        pool.clear();
        e.spread = 180f;
        pool.burst(e, 0f, 0f, 0f, 1f, 0f, 0f);
        boolean backwards = false;
        for (int i = 0; i < 300; i++) {
            pool.velocity(i, v);
            backwards |= v[0] < -1f;
        }
        assertThat(backwards).as("180 throws all around").isTrue();
    }

    @Test
    void aZeroDirectionMeansUp() {   // criterion 1
        pool.burst(straight(), 0f, 0f, 0f, 0f, 0f, 0f);
        pool.velocity(0, v);
        assertThat(v).containsExactly(new float[] {0f, 2f, 0f}, within(EPS));
    }

    @Test
    void particlesFallSlowSpinAndEndAtTheirLifetime() {   // criterion 1
        ParticleEffect e = straight();
        e.gravity = 10f;
        e.randomRotation = false;
        e.minSpin = 90f;
        e.maxSpin = 90f;
        pool.burst(e, 0f, 0f, 0f, 1f, 0f, 0f);
        pool.update(0.1f);
        pool.velocity(0, v);
        assertThat(v).containsExactly(new float[] {2f, -1f, 0f}, within(EPS));
        pool.position(0, p);
        assertThat(p).containsExactly(new float[] {0.2f, -0.1f, 0f}, within(EPS));
        assertThat(pool.angle(0)).isCloseTo(9f, within(EPS));

        pool.clear();
        e.gravity = 0f;
        e.drag = 2f;
        pool.burst(e, 0f, 0f, 0f, 1f, 0f, 0f);
        pool.update(0.1f);
        pool.velocity(0, v);
        assertThat(v[0]).isCloseTo(1.6f, within(EPS));   // 20 % lost in 0.1 s

        pool.update(0.85f);
        assertThat(pool.count()).isEqualTo(1);
        pool.update(0.05f);   // 1 s: gone
        assertThat(pool.count()).isZero();
    }

    @Test
    void deadParticlesAreReplacedByTheLastAndTheRestLiveOn() {   // criterion 1
        ParticleEffect shortLived = straight().setLifetime(0.1f, 0.1f);
        ParticleEffect longLived = straight().setLifetime(1f, 1f);
        pool.burst(shortLived, 0f, 0f, 0f, 0f, 1f, 0f);
        pool.burst(longLived, 5f, 0f, 0f, 0f, 1f, 0f);
        pool.burst(shortLived, 0f, 0f, 0f, 0f, 1f, 0f);
        pool.burst(longLived, 6f, 0f, 0f, 0f, 1f, 0f);
        pool.update(0.2f);
        assertThat(pool.count()).isEqualTo(2);
        pool.position(0, p);
        float first = p[0];
        pool.position(1, p);
        assertThat(new float[] {first, p[0]}).containsExactlyInAnyOrder(5f, 6f);
    }

    @Test
    void aFullPoolDropsNewParticlesAndCountsThem() {   // criterion 2
        pool.setCapacity(10);
        ParticleEffect e = straight();
        assertThat(pool.emit(e, 0f, 0f, 0f, 0f, 1f, 0f, 15)).isEqualTo(10);
        assertThat(pool.emit(e, 0f, 0f, 0f, 0f, 1f, 0f, 3)).isZero();
        assertThat(pool.dropped()).isEqualTo(8);
        assertThat(pool.count()).isEqualTo(10);

        pool.setCapacity(4);   // as many live particles as fit stay
        assertThat(pool.count()).isEqualTo(4);
        assertThat(pool.capacity()).isEqualTo(4);
        pool.setCapacity(50);
        assertThat(pool.count()).isEqualTo(4);
        pool.clear();
        assertThat(pool.count()).isZero();
        assertThat(pool.emit(e, 0f, 0f, 0f, 0f, 1f, 0f, 0)).isZero();
    }

    @Test
    void theSameSeedGivesTheSameParticles() {   // criterion 2
        ParticleEffect e = new ParticleEffect();
        pool.setSeed(42L);
        pool.burst(e, 0f, 0f, 0f, 0f, 1f, 0f);
        float[] first = new float[3];
        pool.velocity(5, first);
        pool.clear();
        pool.setSeed(42L);
        pool.burst(e, 0f, 0f, 0f, 0f, 1f, 0f);
        pool.velocity(5, v);
        assertThat(v).containsExactly(first, within(0f));
    }

    @Test
    void namedEffectsAndMisuse() {   // criterion 2
        ParticleEffect e = straight();
        pool.define("puff", e);
        assertThat(pool.effect("puff")).isSameAs(e);
        assertThat(pool.burst("puff", 0f, 0f, 0f, 0f, 1f, 0f)).isEqualTo(1);
        assertThat(pool.burst("nothing", 0f, 0f, 0f, 0f, 1f, 0f)).isZero();   // logged once
        assertThat(pool.emit("nothing", 0f, 0f, 0f, 0f, 1f, 0f, 5)).isZero();
        assertThat(pool.effect("nothing")).isNull();

        assertThatThrownBy(() -> pool.burst((ParticleEffect) null, 0f, 0f, 0f, 0f, 1f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("null");
        assertThatThrownBy(() -> pool.emit(e, 0f, 0f, 0f, 0f, 1f, 0f, -1))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("-1");
        assertThatThrownBy(() -> pool.define("bad", new ParticleEffect().setLifetime(0f, 1f)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("lifetimes");
        assertThatThrownBy(() -> pool.burst(new ParticleEffect().setSpeed(5f, 1f), 0f, 0f, 0f, 0f, 1f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("5.0 to 1.0");
        assertThatThrownBy(() -> pool.burst(new ParticleEffect().setSizes(-1f, 0f), 0f, 0f, 0f, 0f, 1f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("sizes");
        ParticleEffect negative = new ParticleEffect();
        negative.count = -2;
        assertThatThrownBy(() -> pool.burst(negative, 0f, 0f, 0f, 0f, 1f, 0f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("-2");
        assertThatThrownBy(() -> pool.setCapacity(0)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("16384");
        assertThatThrownBy(() -> pool.setCapacity(20_000)).isInstanceOf(IllegalArgumentException.class);
    }
}
