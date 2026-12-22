package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** Particles hit the ground and walls (F3-120). */
class ParticleCollisionTest {

    private final TestEffects fx = new TestEffects();
    private int asked;

    private int play(String emitter, float y) {
        fx.file("effect.c", "{ \"lifetime\": 100, " + emitter + " }");
        return fx.pool.play("effect.c", 0f, y, 0f);
    }

    @Test
    void theyBounceOnTheGroundAndComeToRest() {
        fx.ground = 1f;
        int h = play("\"bursts\": [[0, 50]], \"speed\": 3, \"gravity\": 10, \"collide\": { \"bounce\": 0.5 }", 3f);
        fx.run(60);
        Cloud c = fx.cloud(h, 0);
        boolean up = false;
        for (int i = 0; i < c.count; i++) {
            assertThat(TestEffects.at(c, i).y).isGreaterThanOrEqualTo(1f);
            up |= c.hits[i] > 0 && TestEffects.speed(c, i).y > 0.5f;
        }
        assertThat(up).isTrue();
        fx.run(900);
        for (int i = 0; i < c.count; i++) {
            assertThat(TestEffects.at(c, i).y).isCloseTo(1.02f, within(0.01f));
            assertThat(TestEffects.speed(c, i).len()).isLessThan(0.2f);
        }
    }

    @Test
    void withoutAGroundItIsFlatWhereTheEffectWasPlayedAndAPlaneHasItsHeight() {
        int h = play("\"bursts\": [[0, 9]], \"speed\": 2, \"gravity\": 9, \"collide\": \"ground\"", 5f);
        fx.run(400);
        assertThat(TestEffects.at(fx.cloud(h, 0), 3).y).isCloseTo(5.02f, within(0.01f));
        h = play("\"bursts\": [[0, 9]], \"speed\": 2, \"gravity\": 9, "
                + "\"collide\": { \"with\": \"plane\", \"height\": -2, \"then\": \"stick\" }", 5f);
        fx.run(400);
        assertThat(TestEffects.at(fx.cloud(h, 0), 3).y).isCloseTo(-1.98f, within(0.01f));
        assertThat(fx.cloud(h, 0).hits[3]).isEqualTo(Cloud.STUCK);
    }

    @Test
    void theyEndAtTheirHits() {
        int h = play("\"bursts\": [[0, 9]], \"speed\": 2, \"gravity\": 9, \"collide\": { \"then\": \"die\" }", 0f);
        fx.run(100);
        assertThat(fx.pool.isPlaying(h)).isFalse();
    }

    /** A wall at x = 2 that is asked by few particles a frame, and yet none gets through. */
    @Test
    void theRaysAreSpreadAndNothingGetsThroughAWall() {
        fx.pool.playing().limits(20_000, 1f, 16);
        fx.pool.collideWith("wall", (from, to, point, normal) -> {
            asked++;
            if (from.x > 2f || to.x <= 2f) {
                return false;
            }
            float t = (2f - from.x) / (to.x - from.x);
            point.set(from).lerp(to, t);
            normal.set(-1f, 0f, 0f);
            return true;
        });
        int h = play("\"bursts\": [[0, 200]], \"speed\": [1, 6], \"collide\": { \"with\": \"wall\" }", 0f);
        for (int i = 0; i < 240; i++) {
            asked = 0;
            fx.run(1);
            assertThat(asked).isLessThanOrEqualTo(16);
        }
        fx.pool.playing().limits(20_000, 1f, 100_000);
        fx.run(1);
        Cloud c = fx.cloud(h, 0);
        for (int i = 0; i < c.count; i++) {
            assertThat(TestEffects.at(c, i).x).isLessThan(2.01f);
        }
        World other = new World(false);
        fx.living.clear();
        fx.living.add(other);
        fx.world = other;
        asked = 0;
        play("\"bursts\": [[0, 20]], \"speed\": 5, \"collide\": { \"with\": \"wall\" }", 0f);
        fx.run(5);
        assertThat(asked).as("the wall went with its world").isZero();
    }

    @Test
    void aSlopeSendsThemItsWay() {
        TestEffects hill = new TestEffects() ;
        hill.pool.playing().host(new EffectHostOnASlope(hill));
        hill.file("effect.c", "{ \"lifetime\": 100, \"bursts\": [[0, 1]], \"speed\": 0, \"gravity\": 10, "
                + "\"collide\": { \"bounce\": 0.8, \"friction\": 0 } }");
        int h = hill.pool.play("effect.c", 0f, 3f, 0f);
        hill.run(60);
        assertThat(TestEffects.speed(hill.cloud(h, 0), 0).x).as("down the slope").isLessThan(-1f);
    }

    /** Rises by one metre a metre along x. */
    private record EffectHostOnASlope(TestEffects of) implements EffectHost {

        @Override
        public World world() {
            return of.world;
        }

        @Override
        public boolean lives(World world) {
            return true;
        }

        @Override
        public boolean hasGround() {
            return true;
        }

        @Override
        public float ground(float x, float z) {
            return x;
        }

        @Override
        public void sound(String id, float x, float y, float z, float volume) {
        }

        @Override
        public void decal(dev.ember3d.render.DecalStyle style, float x, float y, float z, float normalX,
                float normalY, float normalZ, float turn) {
        }
    }

    @Test
    void aDirectionStaysWithTheEffect() {
        fx.file("effect.c", "{ \"bursts\": [[0, 1]], \"shape\": \"cone\", \"lifetime\": 9 }");
        assertThat(fx.pool.play("effect.c", new Vector3(), new Vector3())).as("no direction is up").isPositive();
    }
}
