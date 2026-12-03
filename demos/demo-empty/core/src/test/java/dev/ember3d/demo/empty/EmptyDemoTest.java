package dev.ember3d.demo.empty;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.app.EngineConfig;
import dev.ember3d.data.ComponentRegistry;
import org.junit.jupiter.api.Test;

class EmptyDemoTest {

    @Test
    void configStartsTheEmptySceneWithTheDemoComponents() {
        EngineConfig config = EmptyDemo.config(false);

        assertThat(config.firstScene).isNotNull();
        assertThat(config.firstScene.get()).isInstanceOf(EmptyScene.class);
        assertThat(config.components).isInstanceOf(DemoComponents.class);
        config.validate();
    }

    @Test
    void debugOverlayIsVisibleAtStartOnlyInDevMode() {
        assertThat(EmptyDemo.config(true).debugOverlayVisibleAtStart).isTrue();
        assertThat(EmptyDemo.config(true).devMode).isTrue();
        assertThat(EmptyDemo.config(false).debugOverlayVisibleAtStart).isFalse();
        assertThat(EmptyDemo.config(false).devMode).isFalse();
    }

    @Test
    void demoComponentsRegisterTheReferenceGrid() {
        ComponentRegistry registry = new ComponentRegistry();
        new DemoComponents().register(registry);

        assertThat(registry.names()).contains("ReferenceGrid");
    }
}
