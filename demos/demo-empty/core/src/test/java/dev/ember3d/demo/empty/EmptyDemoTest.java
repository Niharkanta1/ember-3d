package dev.ember3d.demo.empty;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.data.ComponentRegistry;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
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

    /** The level's nodes by name, with their custom properties (F3-021); loading itself is tested in ember-core. */
    private static Map<String, JsonValue> roomNodes() throws IOException {
        JsonValue room = new JsonReader().parse(Files.readString(Path.of("assets/levels/room.gltf"),
                StandardCharsets.UTF_8));
        Map<String, JsonValue> nodes = new HashMap<>();
        for (JsonValue n = room.get("nodes").child; n != null; n = n.next) {
            nodes.put(n.getString("name"), n);
        }
        return nodes;
    }

    @Test
    void theRoomHasAPlayerSpawnPointAPrefabNodeAndALight() throws IOException {
        Map<String, JsonValue> nodes = roomNodes();

        assertThat(nodes.get("spawn-player").get("extras").getString("spawn")).isEqualTo("player");
        assertThat(nodes.get("crate-1").get("extras").getString("prefab")).isEqualTo("prefab.crate");
        assertThat(nodes.get("lamp").get("extensions").has("KHR_lights_punctual")).isTrue();
        assertThat(nodes.get("floor").has("mesh")).isTrue();
    }

    @Test
    void theManifestListsTheLevelAndEveryPrefabTheSceneUses() throws IOException {
        JsonValue manifest = new JsonReader().parse(Files.readString(Path.of("assets/manifest.json"),
                StandardCharsets.UTF_8));
        Map<String, String> paths = new HashMap<>();
        for (JsonValue a = manifest.get("assets").child; a != null; a = a.next) {
            paths.put(a.getString("id"), a.getString("path"));
        }

        assertThat(paths).containsKeys(EmptyScene.LEVEL, "prefab.crate", "prefab.pawn", "model.crate", "model.pawn");
        for (String path : paths.values()) {
            assertThat(Path.of("assets", path)).exists();
        }
    }
}
