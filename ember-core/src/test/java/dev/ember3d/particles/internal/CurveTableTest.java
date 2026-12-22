package dev.ember3d.particles.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.Color;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Curves as tables (F3-120). */
class CurveTableTest {

    @Test
    void aTableFollowsItsPoints() {
        Curve c = Curve.of(List.of(new float[] {0.25f, 2f}, new float[] {0.5f, 4f}, new float[] {1f, 0f}));
        assertThat(c.at(0f)).isEqualTo(2f);
        assertThat(c.at(0.25f)).isEqualTo(2f);
        assertThat(c.at(0.375f)).isCloseTo(3f, within(1e-4f));
        assertThat(c.at(0.75f)).isCloseTo(2f, within(1e-4f));
        assertThat(c.at(1f)).isEqualTo(0f);
        assertThat(c.at(5f)).as("never far outside").isLessThanOrEqualTo(0f);
        assertThat(c.highest()).isEqualTo(4f);
    }

    @Test
    void coloursAndProducts() {
        Curve c = Curve.of(new Color(1f, 0f, 0f, 1f), new Color(0f, 0f, 1f, 1f));
        c.times(3, Curve.of(0.5f));
        assertThat(c.at(0.5f, 0)).isEqualTo(0.5f);
        assertThat(c.at(0.5f, 2)).isEqualTo(0.5f);
        assertThat(c.at(0.3f, 3)).isEqualTo(0.5f);
        assertThat(Curve.of(3f).at(0.77f)).isEqualTo(3f);
    }
}
