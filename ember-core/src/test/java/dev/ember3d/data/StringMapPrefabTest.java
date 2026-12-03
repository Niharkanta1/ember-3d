package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import org.junit.jupiter.api.Test;

/** Final {@code ObjectMap<String, String>} fields from prefabs (ported from Ember2D F-039 and I-1140). */
class StringMapPrefabTest {

    public static final class Labels {
        public final ObjectMap<String, String> names = new ObjectMap<>();
        public ObjectMap<String, String> notFinal = new ObjectMap<>();
        public final ObjectMap<String, Integer> numbers = new ObjectMap<>();
    }

    final ComponentRegistry registry = new ComponentRegistry().register(Labels.class, Labels::new);
    final PrefabLibraryTest.FakeAssets assets = new PrefabLibraryTest.FakeAssets();
    final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, new DefaultEventBus(false));
    final World world = new World(false);

    @Test
    void aPrefabFillsAMapOfStrings() {
        assets.put("sign", """
                { "version": 1, "components": { "Labels": { "names": { "winter": "sign_snow", "autumn": "sign_red" } } } }
                """);
        int e = prefabs.spawn(world, "sign", 0f, 0f, 0f);
        Labels labels = world.get(e, Labels.class);
        assertThat(labels.names.size).isEqualTo(2);
        assertThat(labels.names.get("winter")).isEqualTo("sign_snow");
        assertThat(labels.names.get("autumn")).isEqualTo("sign_red");
        assertThat(registry.fields("Labels")).extracting(f -> f.name()).containsExactly("names");
    }

    @Test
    void onlyStringsAreAccepted() {
        assets.put("bad", """
                { "version": 1, "components": { "Labels": { "names": { "winter": 3 } } } }
                """);
        assertThatThrownBy(() -> prefabs.spawn(world, "bad", 0f, 0f, 0f)).hasMessageContaining("\"winter\" must be a string");
        assets.put("worse", """
                { "version": 1, "components": { "Labels": { "names": ["a"] } } }
                """);
        assertThatThrownBy(() -> prefabs.spawn(world, "worse", 0f, 0f, 0f)).hasMessageContaining("names");
    }
}
