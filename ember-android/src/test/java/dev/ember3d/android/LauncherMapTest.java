package dev.ember3d.android;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.app.EngineContext;
import dev.ember3d.app.Scene;
import org.junit.jupiter.api.Test;

/** A debug build started with a map (F3-108). */
class LauncherMapTest {

    private final Scene title = new Empty();
    private final Scene yard = new Empty();

    @Test
    void theGameBeginsWithTheMap() {
        EngineConfig config = new EngineConfig();
        config.firstScene = () -> title;
        EmberAndroidLauncher.startWith("map.yard", config, map -> map.equals("map.yard") ? yard : null);
        assertThat(config.firstScene.get()).isSameAs(yard);
    }

    @Test
    void aGameWithoutAMapSceneBeginsAsAlways() {
        EngineConfig config = new EngineConfig();
        config.firstScene = () -> title;
        EmberAndroidLauncher.startWith("map.yard", config, map -> null);
        assertThat(config.firstScene.get()).isSameAs(title);
    }

    private static final class Empty extends Scene {
        @Override
        protected void enter(EngineContext context) {
        }
    }
}
