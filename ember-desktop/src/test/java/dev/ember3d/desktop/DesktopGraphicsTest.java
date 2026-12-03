package dev.ember3d.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration.GLEmulation;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.render.QualityTier;
import java.lang.reflect.Field;
import org.junit.jupiter.api.Test;

/** DesktopGraphics (F3-005): the settings are read back from libGDX's package-private configuration fields. */
class DesktopGraphicsTest {

    static Object field(Lwjgl3ApplicationConfiguration window, String name) throws ReflectiveOperationException {
        for (Class<?> type = window.getClass(); type != null; type = type.getSuperclass()) {
            try {
                Field field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(window);
            } catch (NoSuchFieldException e) {
                // look in the superclass
            }
        }
        throw new NoSuchFieldException(name);
    }

    @Test
    void bothTiersGetAGl33CoreContextWithDepthAndStencil() throws Exception {
        for (QualityTier tier : QualityTier.values()) {
            EngineConfig config = new EngineConfig();
            config.qualityTier = tier;
            Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();

            assertThat(DesktopGraphics.configure(window, config)).isSameAs(window);

            assertThat(field(window, "glEmulation")).as(tier.name()).isEqualTo(GLEmulation.GL30);
            assertThat(field(window, "gles30ContextMajorVersion")).isEqualTo(3);
            assertThat(field(window, "gles30ContextMinorVersion")).isEqualTo(3);
            assertThat(field(window, "depth")).isEqualTo(24);
            assertThat(field(window, "stencil")).isEqualTo(8);
            assertThat(field(window, "r")).isEqualTo(8);
            assertThat(field(window, "a")).isEqualTo(8);
            assertThat(field(window, "samples")).isEqualTo(0);
        }
    }

    @Test
    void theGamesOwnWindowSettingsStay() throws Exception {
        Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
        window.setTitle("Arena");
        window.setWindowedMode(1280, 720);

        DesktopGraphics.configure(window, new EngineConfig());

        assertThat(field(window, "title")).isEqualTo("Arena");
        assertThat(field(window, "windowWidth")).isEqualTo(1280);
        assertThat(field(window, "windowHeight")).isEqualTo(720);
    }

    @Test
    void nullsAreRejected() {
        assertThatThrownBy(() -> DesktopGraphics.configure(null, new EngineConfig()))
                .isInstanceOf(NullPointerException.class).hasMessage("window");
        assertThatThrownBy(() -> DesktopGraphics.configure(new Lwjgl3ApplicationConfiguration(), null))
                .isInstanceOf(NullPointerException.class).hasMessage("config");
    }
}
