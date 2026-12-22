package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.data.TestComponents.Coin;
import dev.ember3d.data.TestComponents.Health;
import dev.ember3d.data.TestComponents.Walker;
import dev.ember3d.ecs.Transform;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Overrides that reach a prefab's children by path (F3-105). */
class PrefabOverridePathTest extends PrefabTestWorld {

    @Test
    void aPathReachesAChildAtAnyDepth() {
        int root = prefabs.spawn(world, "post", 0f, 0f, 0f, Map.of("arm/lamp.Walker.speed", 6f, "sign/nail.value", 4,
                "Health.max", 5, "arm.Transform.position", new Vector3(0f, 1f, 0f)));

        assertThat(world.get(prefabs.child(world, root, "arm/lamp"), Walker.class).speed).isEqualTo(6f);
        assertThat(world.get(prefabs.child(world, root, "sign/nail"), Coin.class).value).isEqualTo(4);
        assertThat(world.get(root, Health.class).max).isEqualTo(5);
        assertThat(world.get(prefabs.child(world, root, "arm"), Transform.class).position)
                .isEqualTo(new Vector3(0f, 1f, 0f));
    }

    @Test
    void theOuterPrefabWinsOverTheInner() {
        assets.put("street", """
                { "version": 1, "components": {}, "children": [
                    { "name": "a", "prefab": "post", "scale": 3, "set": { "sign.Coin.value": 70, "sign/nail.Coin.value": 71,
                      "sign.Transform.scale": [4, 4, 4], "Transform.scale": [5, 5, 5] } } ] }""");
        int root = prefabs.spawn(world, "street", 0f, 0f, 0f, Map.of("a/sign/nail.Coin.value", 72));
        assertThat(world.get(prefabs.child(world, root, "a/sign"), Coin.class).value).isEqualTo(70);
        assertThat(world.get(prefabs.child(world, root, "a/sign/nail"), Coin.class).value).isEqualTo(72);
        assertThat(world.get(prefabs.child(world, root, "a/sign"), Transform.class).scale.x).isEqualTo(4f);
        assertThat(world.get(prefabs.child(world, root, "a"), Transform.class).scale.x).isEqualTo(15f);
        int post = prefabs.spawn(world, "post", 0f, 0f, 0f);   // the inner one is as it was
        assertThat(world.get(prefabs.child(world, post, "sign"), Coin.class).value).isEqualTo(7);
    }

    @Test
    void mistakesNameTheKeyAndNothingIsMade() {
        PrefabException e = catchThrowableOfType(PrefabException.class, () -> prefabs.spawn(world, "post", 0f, 0f, 0f,
                new java.util.TreeMap<>(Map.of("arm/bulb.Walker.speed", 1f, "sign.Walker.speed", 1f,
                        "sign.Coin.worth", 1))));
        assertThat(e.problems()).containsExactly(
                "override \"arm/bulb.Walker.speed\": prefab \"post\" has no child \"arm/bulb\" "
                        + "(it has [arm, arm/lamp, sign, sign/nail])",
                "override \"sign.Coin.worth\": unknown field \"worth\" of Coin (fields: [value])",
                "override \"sign.Walker.speed\": child \"sign\" of prefab \"post\" has no component \"Walker\" "
                        + "(it has [Coin, Transform])");
        assertThat(world.entityCount()).isZero();
    }
}
