package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.procgen.PrefabFootprints.Footprint;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Footprints read from prefabs' bodies (F3-079). */
class PhysicsFootprintsTest {

    static final class JsonAssets implements Assets {
        final Map<String, JsonValue> files = new HashMap<>();

        void put(String id, String json) {
            files.put(id, new JsonReader().parse(json));
        }

        @Override
        public java.util.List<String> ids() {
            return files.keySet().stream().sorted().toList();
        }

        @Override
        public String type(String id) {
            return files.containsKey(id) ? "json" : null;
        }

        @Override
        public <T> T get(String id, Class<T> type) {
            return type.cast(files.get(id));
        }

        @Override
        public TextureRegion region(String id) {
            return null;
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            return null;
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String id) {
            return files.containsKey(id);
        }

        @Override
        public boolean contains(String id) {
            return files.containsKey(id);
        }

        @Override
        public String path(String id) {
            return "prefabs/" + id + ".json";
        }
    }

    final JsonAssets assets = new JsonAssets();
    final PhysicsFootprints footprints = new PhysicsFootprints(
            new PrefabLibrary(new ComponentRegistry(), assets, new DefaultEventBus(false)));

    static String prefab(String scale, String body) {
        return "{ \"version\": 1, \"components\": { \"Transform\": { \"scale\": " + scale + " }, \"RigidBody\": "
                + body + " } }";
    }

    @Test
    void aBoxTakesTheCircleRoundItsCornersAndLiftsByItsHalfHeight() {
        assets.put("crate", prefab("[0.6, 0.6, 0.6]", "{ \"shape\": \"BOX\", \"halfExtents\": [0.5, 0.5, 0.5] }"));
        Footprint f = footprints.footprint("crate");
        assertThat(f.radius()).isCloseTo(0.4243f, within(1e-4f));
        assertThat(f.height()).isCloseTo(0.6f, within(1e-5f));
        assertThat(f.lift()).isCloseTo(0.3f, within(1e-5f));
    }

    @Test
    void roundShapesTakeTheirRadiusAndAnOffsetMovesTheBottom() {
        assets.put("ball", prefab("[0.6, 0.6, 0.6]", "{ \"shape\": \"SPHERE\", \"radius\": 0.5 }"));
        assets.put("barrel", prefab("[1, 1, 1]", "{ \"shape\": \"CYLINDER\", \"radius\": 0.35, \"height\": 0.9,"
                + " \"offset\": [0, 0.45, 0] }"));
        assets.put("post", prefab("[2, 1, 2]", "{ \"shape\": \"CAPSULE\", \"radius\": 0.2, \"height\": 1.6 }"));
        assertThat(footprints.footprint("ball")).isEqualTo(new Footprint(0.3f, 0.6f, 0.3f));
        Footprint barrel = footprints.footprint("barrel");
        assertThat(barrel.radius()).isCloseTo(0.35f, within(1e-5f));
        assertThat(barrel.lift()).as("the body's bottom is at the entity's origin").isCloseTo(0f, within(1e-5f));
        Footprint post = footprints.footprint("post");
        assertThat(post.radius()).isCloseTo(0.4f, within(1e-5f));
        assertThat(post.lift()).isCloseTo(0.8f, within(1e-5f));
    }

    @Test
    void aShapeMadeFromAModelNeedsItsFootprintGiven() {
        assets.put("rock", prefab("[1, 1, 1]", "{ \"shape\": \"HULL\", \"model\": \"model.rock\" }"));
        assertThatThrownBy(() -> footprints.footprint("rock")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HULL body").hasMessageContaining("PhysicsFootprints.set");
        footprints.set("rock", new Footprint(0.8f, 1f, 0.5f));
        assertThat(footprints.footprint("rock")).isEqualTo(new Footprint(0.8f, 1f, 0.5f));
    }

    @Test
    void anUnknownPrefabOrOneWithoutABodyIsRefused() {
        assets.put("sign", "{ \"version\": 1, \"components\": { \"Transform\": {} } }");
        assertThatThrownBy(() -> footprints.footprint("ghost")).hasMessageContaining("\"ghost\" is not in the manifest");
        assertThatThrownBy(() -> footprints.footprint("sign")).hasMessageContaining("has no RigidBody");
    }
}
