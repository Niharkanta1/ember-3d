package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.render.SeeThroughWindow.Style;
import org.junit.jupiter.api.Test;

/** The see-through window's settings (F3-081). */
class SeeThroughWindowTest {

    @Test
    void startsOffAndDitheredWithTheSoftMask() {
        SeeThroughWindow w = new SeeThroughWindow(QualityTier.SEMIREALISTIC);

        assertThat(w.isEnabled()).isFalse();
        assertThat(w.hasFocus()).isFalse();
        assertThat(w.style()).isEqualTo(Style.DITHERED);
        assertThat(w.mask()).isEqualTo("ember.window-soft");
        assertThat(w.radius()).isEqualTo(0.12f);
        w.setEnabled(true).setFocus(1f, 2f, 3f).setRadius(0.2f).setMask("texture.mine").setStyle(Style.CUT);
        assertThat(w.getFocus(new Vector3())).isEqualTo(new Vector3(1f, 2f, 3f));
        assertThat(w.hasFocus()).isTrue();
    }

    @Test
    void smoothIsDitheredOnThePhonesTierOnly() {
        SeeThroughWindow phone = new SeeThroughWindow(QualityTier.LOW_POLY).setStyle(Style.SMOOTH);
        SeeThroughWindow desktop = new SeeThroughWindow(QualityTier.SEMIREALISTIC).setStyle(Style.SMOOTH);

        assertThat(phone.style()).isEqualTo(Style.SMOOTH);
        assertThat(phone.effectiveStyle()).isEqualTo(Style.DITHERED);
        assertThat(phone.setStyle(Style.CUT).effectiveStyle()).isEqualTo(Style.CUT);
        assertThat(desktop.effectiveStyle()).isEqualTo(Style.SMOOTH);
    }

    @Test
    void refusesRadiiThatAreNoWindow() {
        SeeThroughWindow w = new SeeThroughWindow(QualityTier.LOW_POLY);
        for (float bad : new float[] {0f, -1f, 2.1f, Float.NaN}) {
            assertThatThrownBy(() -> w.setRadius(bad)).isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("screen heights");
        }
    }
}
