package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.AsyncLoad;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.common.Intent;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Prefabs create the AI kit's components and the common Intent (F3-030, criterion 7). */
class AiKitTest {

    /** One prefab served from memory. */
    record OnePrefab(String id, JsonValue json) implements Assets {
        @Override
        public <T> T get(String asset, Class<T> type) {
            return type.cast(json);
        }

        @Override
        public TextureRegion region(String asset) {
            throw new UnsupportedOperationException();
        }

        @Override
        public AsyncLoad loadGroup(String group) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void unloadGroup(String group) {
        }

        @Override
        public boolean isLoaded(String asset) {
            return id.equals(asset);
        }

        @Override
        public boolean contains(String asset) {
            return id.equals(asset);
        }
    }

    @Test
    void prefabsCreateSensesBrainsSwarmsAndIntents() {
        ComponentRegistry registry = new ComponentRegistry();
        CommonKit.register(registry);
        AiKit.register(registry);
        assertThat(registry.names()).contains("Senses", "Brain", "Swarm", "Walker", "Intent");
        JsonValue json = new JsonReader().parse("""
                { "version": 1, "components": {
                    "Transform": {},
                    "Senses": { "range": 14, "fieldOfView": 120 },
                    "Brain": { "state": "wait" },
                    "Swarm": { "stopDistance": 1.2 },
                    "Intent": {} } }
                """);
        PrefabLibrary prefabs = new PrefabLibrary(registry, new OnePrefab("grunt", json), new DefaultEventBus(false));
        World world = new World(false);
        int e = prefabs.spawn(world, "grunt", 1f, 0f, 2f, Map.of());
        Senses s = world.get(e, Senses.class);
        assertThat(s.range).isEqualTo(14f);
        assertThat(s.fieldOfView).isEqualTo(120f);
        assertThat(s.memorySeconds).isEqualTo(3f);
        assertThat(s.target).isEqualTo(World.NONE);
        assertThat(world.get(e, Brain.class).state).isEqualTo("wait");
        Swarm sw = world.get(e, Swarm.class);
        assertThat(sw.stopDistance).isEqualTo(1.2f);
        assertThat(sw.active).isTrue();
        assertThat(world.has(e, Intent.class)).isTrue();
    }
}
