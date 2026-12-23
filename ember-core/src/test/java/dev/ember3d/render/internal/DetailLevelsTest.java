package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.render.DetailLevels;
import org.junit.jupiter.api.Test;

/** The level by the size on the screen, without flickering at a limit (F3-143, criterion 4). */
class DetailLevelsTest {

    private static int after(DetailLevels d, float share) {
        d.level = DetailChoice.level(d, share);
        return d.level;
    }

    @Test
    void theLevelFollowsTheSize() {
        DetailLevels d = new DetailLevels("model.middle", "model.far");
        assertThat(after(d, 0.5f)).isZero();
        assertThat(DetailChoice.asset(d)).isNull();
        assertThat(after(d, 0.1f)).isEqualTo(1);
        assertThat(DetailChoice.asset(d)).isEqualTo("model.middle");
        assertThat(after(d, 0.03f)).isEqualTo(2);
        assertThat(DetailChoice.asset(d)).isEqualTo("model.far");
        assertThat(after(d, 0.005f)).isEqualTo(DetailChoice.GONE);
        assertThat(after(d, 0.5f)).as("straight back").isZero();
    }

    @Test
    void itDoesNotGoToAndFroAtTheLimit() {
        DetailLevels d = new DetailLevels("model.middle", "model.far");
        int changes = 0;
        for (int i = 0; i < 100; i++) {
            int before = d.level;
            changes += after(d, 0.2f + (i % 2 == 0 ? -0.005f : 0.005f)) == before ? 0 : 1;
        }
        assertThat(changes).isEqualTo(1);
        assertThat(after(d, 0.23f)).as("a tenth larger").isZero();
    }

    @Test
    void levelsWithoutAModelAreLeftOut() {
        DetailLevels d = new DetailLevels(null, "model.far");
        assertThat(after(d, 0.1f)).isZero();
        assertThat(after(d, 0.05f)).isEqualTo(2);
        d.far = null;
        assertThat(after(d, 0.05f)).isZero();
        d.goneBelow = 0f;
        assertThat(after(d, 0.0001f)).isZero();
    }
}
