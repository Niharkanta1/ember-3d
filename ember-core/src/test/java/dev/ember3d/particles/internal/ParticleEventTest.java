package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Births, hits and deaths start other things (F3-120). */
class ParticleEventTest {

    private final TestEffects fx = new TestEffects();

    @Test
    void aHitLeavesAMarkASoundAndSparks() {
        fx.file("effect.e", """
                { "name": "stone", "bursts": [[0, 3]], "lifetime": 100, "speed": 0, "gravity": 10,
                  "collide": { "then": "die" }, "shape": "ball",
                  "onHit": { "start": "sparks", "decal": "texture.scorch", "sound": "sfx.hit", "volume": 0.5 } },
                { "name": "sparks", "bursts": [[0, 4]], "lifetime": 100, "shape": { "type": "cone", "angle": 5 } }""");
        fx.ground = -5f;
        int h = fx.pool.play("effect.e", 0f, 0f, 0f);
        fx.run(5);
        assertThat(fx.cloud(h, 1)).as("waits for its event").isNull();
        fx.run(100);
        assertThat(fx.cloud(h, 0).count).isZero();
        assertThat(fx.cloud(h, 1).count).isEqualTo(12);
        assertThat(TestEffects.speed(fx.cloud(h, 1), 0).y).as("away from the ground").isGreaterThan(0.9f);
        assertThat(fx.happened).filteredOn(s -> s.equals("sfx.hit 0.5")).hasSize(3);
        assertThat(fx.happened).filteredOn(s -> s.equals("texture.scorch 0.0 1.0 0.0")).hasSize(3);
        assertThat(fx.decals).allMatch(at -> Math.abs(at.y + 4.98f) < 0.01f);
    }

    @Test
    void aChainOfDeathsGoesThroughAndEnds() {
        fx.file("effect.e", """
                { "name": "a", "bursts": [[0, 2]], "lifetime": 0.1, "onDeath": { "start": "b" } },
                { "name": "b", "bursts": [[0, 3]], "lifetime": 0.1, "onDeath": { "start": "c" } },
                { "name": "c", "bursts": [[0, 2]], "lifetime": 0.1, "onBirth": { "sound": "sfx.pop" } }""");
        int h = fx.pool.play("effect.e", 0f, 0f, 0f);
        fx.run(14);
        assertThat(fx.happened).hasSize(12);
        assertThat(fx.pool.isPlaying(h)).isTrue();
        fx.run(10);
        assertThat(fx.pool.isPlaying(h)).isFalse();
        assertThat(fx.pool.effectParticles()).isZero();
    }

    @Test
    void aChanceHappensAsOftenAsItSays() {
        fx.file("effect.e", """
                { "bursts": [[0, 1000]], "lifetime": 0.1, "onDeath": { "sound": "sfx.pop", "chance": 0.3 } }""");
        fx.pool.play("effect.e", 0f, 0f, 0f);
        fx.run(10);
        assertThat(fx.happened.size()).isBetween(250, 350);
    }
}
