package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** Lights by the numbers on a lamp's box (F3-156). */
class RealLightTest {

    @Test
    void aBulbShinesEveryWay() {
        PointLight p = new PointLight();
        p.lumens(1257f);   // 100 candela

        assertThat(p.intensity).isCloseTo(10f, within(0.01f));
        assertThat(p.range).as("about the range of a new light with that intensity").isCloseTo(10f, within(0.1f));
    }

    @Test
    void theSameLumensAreBrighterInANarrowCone() {
        SpotLight wide = new SpotLight();
        wide.outerAngle = 60f;
        wide.lumens(800f);
        SpotLight narrow = new SpotLight();
        narrow.outerAngle = 15f;
        narrow.lumens(800f);

        assertThat(wide.intensity).isCloseTo(80f / (float) Math.PI, within(0.01f));
        assertThat(narrow.intensity).isGreaterThan(wide.intensity * 10f);
        assertThat(narrow.range).isGreaterThan(wide.range);
    }

    @Test
    void sunsGoByLux() {
        DirectionalLight sun = new DirectionalLight();
        sun.lux(50f);

        assertThat(sun.intensity).isEqualTo(5f);
        assertThatThrownBy(() -> sun.lux(-1f)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("lux must be 0 or more, got -1.0");
        assertThatThrownBy(() -> new PointLight().lumens(Float.NaN)).isInstanceOf(IllegalArgumentException.class);
    }
}
