package dev.ember3d.demo.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.input.InputBindings;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class PhysicsDemoTest {

    @Test
    void theConfigIsValidAndRegistersTheBodies() {
        EngineConfig config = PhysicsDemo.config(false);
        config.validate();
        ComponentRegistry registry = new ComponentRegistry();
        config.components.register(registry);
        assertThat(registry.names()).contains("RigidBody", "Joint", "PathMover", "PathPoint");
        assertThat(registry.levelWords()).contains("body");
        assertThat(config.firstScene.get()).isInstanceOf(HeapScene.class);
    }

    @Test
    void everyFileOfTheManifestExists() throws IOException {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json"),
                StandardCharsets.UTF_8));
        for (JsonValue a = manifest.get("assets").child; a != null; a = a.next) {
            assertThat(Path.of("assets", a.getString("path"))).exists();
        }
    }

    @Test
    void theControlsAreValidAndHaveTheActionsOfTheWalker() throws IOException {
        InputBindings bindings = InputBindings.parse(new JsonReader().parse(Files.readString(
                Path.of("assets/input.json"), StandardCharsets.UTF_8)), "input.json");
        assertThat(bindings.actions()).contains("jump", "drop", "lift");
    }
}
