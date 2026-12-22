package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import org.junit.jupiter.api.Test;

/** What moves particles (F3-120). */
class ForceTest {

    private final TestEffects fx = new TestEffects();

    private Cloud after(int frames, String emitter) {
        fx.file("effect.f", "{ \"lifetime\": 100, \"shape\": { \"spread\": 0 }, " + emitter + " }");
        int h = fx.pool.play("effect.f", 0f, 0f, 0f);
        fx.run(frames);
        return fx.cloud(h, 0);
    }

    @Test
    void gravityAndDrag() {
        Cloud c = after(60, "\"bursts\": [[0, 1]], \"speed\": 10, \"gravity\": 10");
        assertThat(TestEffects.at(c, 0).y).isCloseTo(5f, within(0.2f));
        assertThat(TestEffects.speed(c, 0).y).isCloseTo(0f, within(0.2f));
        c = after(60, "\"bursts\": [[0, 1]], \"speed\": 10, \"drag\": 3");
        assertThat(TestEffects.speed(c, 0).y).isCloseTo(10f * (float) Math.exp(-3), within(0.1f));
    }

    @Test
    void windCarries() {
        fx.pool.wind().set(4f, 0f, 0f);
        fx.pool.setGusts(0f);
        fx.pool.update(0.01f);   // the wind is worked out with the other particles
        Cloud c = after(61, "\"bursts\": [[0, 1]], \"speed\": 0, \"wind\": 0.5");
        assertThat(TestEffects.at(c, 0).x).isCloseTo(2f, within(0.05f));
    }

    @Test
    void aSwirlKeepsTheDistance() {
        Cloud c = after(91, "\"bursts\": [[0, 20]], \"speed\": 0, \"swirl\": 90, "
                + "\"shape\": { \"type\": \"ring\", \"radius\": 2 }");
        for (int i = 0; i < c.count; i++) {
            Vector3 at = TestEffects.at(c, i);
            assertThat(at.len()).isCloseTo(2f, within(0.01f));
        }
    }

    @Test
    void aPullGathersAndEnds() {
        String pulled = "\"bursts\": [[0, 20]], \"speed\": 0, \"drag\": 2, \"shape\": { \"type\": \"ball\", "
                + "\"radius\": 2, \"from\": \"edge\" }, \"pull\": { \"strength\": 5, \"to\": [0, 1, 0], \"end\": 0.3 }";
        assertThat(after(300, pulled)).isNull();
        Cloud c = after(20, pulled);
        for (int i = 0; i < c.count; i++) {
            assertThat(TestEffects.at(c, i).dst(0f, 1f, 0f)).isLessThan(3f);
        }
    }

    @Test
    void turbulenceStirsWithoutBlowingAway() {
        Cloud c = after(120, "\"bursts\": [[0, 200]], \"speed\": 0, \"turbulence\": 1, "
                + "\"shape\": { \"type\": \"box\", \"size\": [8, 8, 8] }");
        Vector3 middle = new Vector3();
        for (int i = 0; i < c.count; i++) {
            middle.add(TestEffects.at(c, i));
        }
        assertThat(middle.scl(1f / c.count).len()).isLessThan(1.2f);
    }

    @Test
    void theSameSeedMakesTheSameAndAPauseHoldsIt() {
        String busy = "\"rate\": 50, \"speed\": [1, 3], \"turbulence\": 1, \"swirl\": 40, \"shape\": \"ball\"";
        Cloud a = after(40, busy);
        fx.pool.playing().update(0f);
        TestEffects other = new TestEffects();
        other.file("effect.f", "{ \"lifetime\": 100, \"shape\": { \"spread\": 0 }, " + busy + " }");
        int h = other.pool.play("effect.f", 0f, 0f, 0f);
        other.run(40);
        Cloud b = other.cloud(h, 0);
        assertThat(a.count).isEqualTo(b.count).isGreaterThan(20);
        assertThat(a.position).isEqualTo(b.position);
    }
}
