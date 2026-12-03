package dev.ember3d.android;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration;
import org.junit.jupiter.api.Test;

/** The Android launcher's default libGDX settings (F3-005), as a local JVM unit test. */
class AndroidLauncherConfigTest {

    @Test
    void defaultsAskForEs30WithDepthAndStencil() {
        AndroidApplicationConfiguration configuration = EmberAndroidLauncher.defaultConfiguration();

        assertThat(configuration.useGL30).isTrue();
        assertThat(configuration.depth).isEqualTo(24);
        assertThat(configuration.stencil).isEqualTo(8);
    }

    @Test
    void ember2dsSettingsStay() {
        AndroidApplicationConfiguration configuration = EmberAndroidLauncher.defaultConfiguration();

        assertThat(configuration.useImmersiveMode).isTrue();
        assertThat(configuration.renderUnderCutout).isTrue();
        assertThat(configuration.useAccelerometer).isFalse();
        assertThat(configuration.useCompass).isFalse();
    }

    @Test
    void everyCallGivesANewObject() {
        assertThat(EmberAndroidLauncher.defaultConfiguration()).isNotSameAs(EmberAndroidLauncher.defaultConfiguration());
    }
}
