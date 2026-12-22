package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.data.TestComponents.Coin;
import dev.ember3d.data.TestComponents.Health;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** Prefabs of one entity are what they were before children existed (F3-105, criterion 1). */
class PrefabGoldenTest extends PrefabTestWorld {

    @Test
    void onePrefabIsOneEntityWithItsOwnComponentsOnly() {
        assets.put("coin", "{ \"version\": 1, \"components\": { \"Coin\": { \"value\": 5 }, \"Health\": { \"max\": 3 },"
                + " \"Transform\": { \"position\": [1, 1, 1], \"rotation\": [90, 0, 0], \"scale\": [2, 3, 4] } } }");
        int e = prefabs.spawn(world, "coin", 7f, 8f, 9f);

        assertThat(world.entityCount()).isEqualTo(1);
        assertThat(prefabs.prefabChildren("coin")).isZero();
        assertThat(world.has(e, PrefabParts.class)).isFalse();
        assertThat(world.get(e, Coin.class).value).isEqualTo(5);
        assertThat(world.get(e, Health.class).max).isEqualTo(3);
        Transform t = world.get(e, Transform.class);
        assertThat(t.position.epsilonEquals(7f, 8f, 9f)).as("the place it is spawned at").isTrue();
        assertThat(t.rotation.getYaw()).isBetween(89.9f, 90.1f);
        assertThat(t.scale.epsilonEquals(2f, 3f, 4f)).isTrue();
        assertThat(world.transforms().getParent(e)).isEqualTo(World.NONE);
    }
}
