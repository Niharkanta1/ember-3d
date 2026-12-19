package dev.ember3d.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.Application.ApplicationType;
import dev.ember3d.render.GraphicsLevel;
import org.junit.jupiter.api.Test;

/** The graphics level a game starts at (F3-083). */
class GraphicsLevelDefaultTest {

    @Test
    void theDeviceChoosesUnlessTheConfigNamesALevel() {
        EngineConfig config = new EngineConfig();
        assertThat(EmberGame.graphicsLevel(config, ApplicationType.Android)).isEqualTo(GraphicsLevel.MEDIUM);
        assertThat(EmberGame.graphicsLevel(config, ApplicationType.iOS)).isEqualTo(GraphicsLevel.MEDIUM);
        assertThat(EmberGame.graphicsLevel(config, ApplicationType.Desktop)).isEqualTo(GraphicsLevel.HIGH);

        config.graphicsLevel = GraphicsLevel.LOW;
        assertThat(EmberGame.graphicsLevel(config, ApplicationType.Android)).isEqualTo(GraphicsLevel.LOW);
        assertThat(EmberGame.graphicsLevel(config, ApplicationType.Desktop)).isEqualTo(GraphicsLevel.LOW);
    }
}
