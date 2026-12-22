package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.assets.Assets;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;

/** Bodies on a prefab's children (F3-105). */
class PrefabChildBodyTest {

    private final World world = new World(false);

    @SuppressWarnings("unchecked")
    private static <T> T none(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, method, args) ->
                method.getReturnType() == int.class ? 0 : method.getReturnType() == boolean.class ? false : null);
    }

    private int spawn(String body) {
        ComponentRegistry registry = new ComponentRegistry();
        new PhysicsComponents().register(registry);
        PrefabLibrary prefabs = new PrefabLibrary(registry, none(Assets.class), none(EventBus.class));
        return prefabs.spawnData(world, "car", new JsonReader().parse("{ \"version\": 1, \"components\": {"
                + " \"RigidBody\": { \"type\": \"DYNAMIC\" } }, \"children\": [ { \"name\": \"door\","
                + " \"components\": { \"RigidBody\": " + body + " } } ] }"), 0f, 0f, 0f);
    }

    @Test
    void onlyKinematicBodiesAndTriggersMayBeOnChildren() {
        spawn("{ \"type\": \"KINEMATIC\" }");
        spawn("{ \"trigger\": true }");
        assertThat(world.entityCount()).isEqualTo(4);
        assertThatThrownBy(() -> spawn("{ \"type\": \"DYNAMIC\" }")).hasMessageContaining("door")
                .hasMessageContaining("KINEMATIC or a trigger");
        assertThat(world.entityCount()).as("nothing half made").isEqualTo(4);
    }
}
