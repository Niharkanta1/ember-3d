package dev.ember3d.kit.character;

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
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Prefabs create the character kit's components (F3-028, criterion 9). */
class CharacterKitTest {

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
    void prefabsCreateTheMotorAndTheControl() {
        ComponentRegistry registry = new ComponentRegistry();
        CharacterKit.register(registry);
        assertThat(registry.names()).contains("CharacterMotor", "TwinStickControl");
        JsonValue json = new JsonReader().parse("""
                { "version": 1, "components": {
                    "Transform": {},
                    "CharacterMotor": { "speed": 7.5, "dodgeDistance": 3 },
                    "TwinStickControl": { "dodgeAction": "roll", "snapStrength": 0 } } }
                """);
        PrefabLibrary prefabs = new PrefabLibrary(registry, new OnePrefab("hero", json), new DefaultEventBus(false));
        World world = new World(false);
        int e = prefabs.spawn(world, "hero", 1f, 0f, 2f, Map.of());
        CharacterMotor m = world.get(e, CharacterMotor.class);
        assertThat(m.speed).isEqualTo(7.5f);
        assertThat(m.dodgeDistance).isEqualTo(3f);
        assertThat(m.dodgeSeconds).isEqualTo(0.25f);
        TwinStickControl c = world.get(e, TwinStickControl.class);
        assertThat(c.dodgeAction).isEqualTo("roll");
        assertThat(c.snapStrength).isZero();
        assertThat(c.moveAxis).isEqualTo("move");
    }
}
