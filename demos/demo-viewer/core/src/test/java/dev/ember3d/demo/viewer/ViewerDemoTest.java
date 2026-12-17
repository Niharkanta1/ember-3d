package dev.ember3d.demo.viewer;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.app.EngineConfig;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The viewer's setup and content (F3-022); level loading itself is tested in ember-core (F3-021). */
class ViewerDemoTest {

    private static JsonValue json(String path) throws IOException {
        return new JsonReader().parse(Files.readString(Path.of("assets", path), StandardCharsets.UTF_8));
    }

    private static Map<String, String> manifest() throws IOException {
        Map<String, String> paths = new HashMap<>();
        for (JsonValue a = json("manifest.json").get("assets").child; a != null; a = a.next) {
            paths.put(a.getString("id"), a.getString("path"));
        }
        return paths;
    }

    /** Values of one custom property over the room's nodes, in node order. */
    private static List<String> property(JsonValue room, String key) {
        List<String> out = new ArrayList<>();
        for (JsonValue n = room.get("nodes").child; n != null; n = n.next) {
            JsonValue extras = n.get("extras");
            if (extras != null && extras.has(key)) {
                out.add(extras.getString(key));
            }
        }
        return out;
    }

    @Test
    void configUsesTheToonShaderTheViewerSceneAndItsBindings() throws IOException {
        EngineConfig config = ViewerDemo.config(false);

        assertThat(config.defaultShader).isEqualTo("ember.toon");
        assertThat(config.firstScene.get()).isInstanceOf(ViewerScene.class);
        assertThat(config.components).isInstanceOf(ViewerComponents.class);
        assertThat(manifest()).containsKey(config.inputBindings);
        assertThat(ViewerDemo.config(true).debugOverlayVisibleAtStart).isTrue();
        config.validate();
    }

    @Test
    void theRoomHasPrefabPropsASpawnPointWaypointsScorchesAndLights() throws IOException {
        JsonValue room = json("levels/viewer-room.gltf");

        List<String> spawns = property(room, "spawn");
        assertThat(spawns).containsOnlyOnce("player");
        assertThat(spawns.stream().filter("waypoint"::equals).count()).isEqualTo(6);
        assertThat(spawns.stream().filter("scorch"::equals).count()).isEqualTo(3);
        assertThat(property(room, "prefab")).contains("prefab.crate", "prefab.barrel").hasSize(10);
        assertThat(manifest()).containsKeys("prefab.crate", "prefab.barrel", "prefab.pawn", "material.lamp",
                ViewerScene.LEVEL, ViewerScene.SCORCH);
        JsonValue lights = room.get("extensions").get("KHR_lights_punctual").get("lights");
        assertThat(lights.get(0).getString("type")).isEqualTo("directional");   // the sun casts the shadow
        assertThat(lights.size).isEqualTo(4);
        JsonValue materials = room.get("materials");
        boolean lamp = false;
        for (JsonValue m = materials.child; m != null; m = m.next) {
            lamp |= "lamp".equals(m.getString("name"));   // drawn with material.lamp (F3-011 naming)
        }
        assertThat(lamp).isTrue();
    }

    @Test
    void everyManifestPathExistsAndTheBindingsHaveTheSceneActions() throws IOException {
        for (String path : manifest().values()) {
            assertThat(Path.of("assets", path)).exists();
        }
        JsonValue actions = json("input.json").get("contexts").get("gameplay").get("actions");
        assertThat(actions.get("scorch").asStringArray()).containsExactly("TAP");   // a desktop click is a TAP too
        assertThat(actions.get("shake").asStringArray()).contains("X");
        assertThat(actions.get("sky").asStringArray()).contains("E");
        assertThat(actions.get("air").asStringArray()).contains("W");
        assertThat(ViewerScene.AIR).hasSameSizeAs(ViewerScene.AMOUNTS);
        for (String environment : ViewerScene.ENVIRONMENTS) {
            assertThat(environment == null || manifest().containsKey(environment)).as(environment).isTrue();
        }
    }
}
