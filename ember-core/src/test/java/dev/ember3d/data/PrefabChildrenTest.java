package dev.ember3d.data;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.data.PrefabLibraryTest.FakeAssets;
import dev.ember3d.data.TestComponents.Coin;
import dev.ember3d.data.TestComponents.Health;
import dev.ember3d.data.TestComponents.Walker;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Prefabs with children (F3-105, criteria 1 and 3). */
class PrefabChildrenTest {

    static final String POST = """
            { "version": 1, "components": { "Health": { "max": 3 }, "Transform": { "scale": [2, 2, 2] } },
              "children": [
                { "name": "arm", "position": [0, 3, 0], "rotation": [90, 0, 0], "children": [
                    { "name": "lamp", "position": [0, 0, 1], "scale": 0.5, "components": { "Walker": { "speed": 8 } } } ] },
                { "name": "sign", "position": [0, 2, 0.1], "prefab": "sign", "set": { "Coin.value": 7 } } ] }""";
    static final String SIGN = """
            { "version": 1, "components": { "Coin": { "value": 1 }, "Transform": { "rotation": [0, 90, 0] } },
              "children": [ { "name": "nail", "position": [1, 0, 0], "components": { "Coin": { "value": 2 } } } ] }""";

    final ComponentRegistry registry = new ComponentRegistry();
    final FakeAssets assets = new FakeAssets();
    final DefaultEventBus events = new DefaultEventBus(false);
    final PrefabLibrary prefabs = new PrefabLibrary(registry, assets, events);
    final World world = new World(false);

    PrefabChildrenTest() {
        new TestComponents.Setup().register(registry);
        assets.put("post", POST);
        assets.put("sign", SIGN);
    }

    private Vector3 at(int entity) {
        return world.transforms().getWorldPosition(entity, new Vector3());
    }

    private int child(int root, String path) {
        return prefabs.child(world, root, path);
    }

    @Test
    void childrenAtEveryDepthAreRealChildren() {
        int root = prefabs.spawn(world, "post", 10f, 0f, 0f);

        assertThat(world.entityCount()).isEqualTo(5);
        assertThat(prefabs.prefabChildren("post")).isEqualTo(4);
        assertThat(prefabs.prefabChildren("sign")).isEqualTo(1);
        int arm = child(root, "arm");
        int lamp = child(root, "arm/lamp");
        assertThat(world.transforms().getParent(lamp)).isEqualTo(arm);
        assertThat(world.transforms().getParent(arm)).isEqualTo(root);
        assertThat(world.transforms().getParent(child(root, "sign/nail"))).isEqualTo(child(root, "sign"));
        assertThat(world.get(lamp, Walker.class).speed).isEqualTo(8f);
        assertThat(world.get(child(root, "sign"), Coin.class).value).isEqualTo(7);
        assertThat(world.get(child(root, "sign/nail"), Coin.class).value).isEqualTo(2);
        // The post is twice as large; its arm is turned a quarter, so the lamp is to the side.
        assertThat(at(lamp).epsilonEquals(new Vector3(12f, 6f, 0f), 1e-4f)).as(at(lamp).toString()).isTrue();
        assertThat(world.get(lamp, Transform.class).scale).isEqualTo(new Vector3(0.5f, 0.5f, 0.5f));
        // The sign keeps the turn its own prefab has.
        assertThat(world.get(child(root, "sign"), Transform.class).rotation
                .equals(new Quaternion().setEulerAngles(0f, 90f, 0f))).isTrue();
    }

    @Test
    void theyMoveAndAreDestroyedWithTheRoot() {
        int root = prefabs.spawn(world, "post", 0f, 0f, 0f);
        int lamp = child(root, "arm/lamp");
        Vector3 before = at(lamp);
        world.get(root, Transform.class).position.add(5f, 0f, 1f);
        assertThat(at(lamp).epsilonEquals(before.add(5f, 0f, 1f), 1e-4f)).isTrue();

        world.destroy(child(root, "arm"));
        assertThat(child(root, "arm/lamp")).isEqualTo(World.NONE);
        assertThat(world.entityCount()).isEqualTo(3);
        world.destroy(root);
        assertThat(world.entityCount()).isZero();
        assertThat(child(root, "arm")).isEqualTo(World.NONE);
    }

    @Test
    void oneEventForTheRootAfterItsChildren() {
        List<String> seen = new ArrayList<>();
        events.onGlobal(EntitySpawned.class, e -> seen.add(e.prefab() + " "
                + (world.get(prefabs.child(world, e.entity(), "arm/lamp"), Walker.class) != null)));
        prefabs.spawn(world, "post", 0f, 0f, 0f);
        assertThat(seen).containsExactly("post true");
    }

    @Test
    void spawningInsideASystemLinksThemAfterIt() {
        int trigger = world.create();
        world.add(trigger, new Health());
        int[] made = {World.NONE};
        world.addSystem(new EntitySystem(Phase.FIXED, world.family(Health.class)) {
            @Override
            protected void process(int entity, float delta) {
                if (made[0] == World.NONE) {
                    made[0] = prefabs.spawn(world, "post", 1f, 0f, 0f);
                    assertThat(child(made[0], "arm")).isEqualTo(World.NONE);   // not there yet
                }
            }
        });
        world.runPhase(Phase.FIXED, new TimeState(1f / 60f));
        int lamp = child(made[0], "arm/lamp");
        assertThat(world.transforms().isAncestor(made[0], lamp)).isTrue();
        assertThat(at(lamp).epsilonEquals(new Vector3(3f, 6f, 0f), 1e-4f)).as(at(lamp).toString()).isTrue();
    }

    @Test
    void aPrefabWithoutChildrenHasNone() {
        assets.put("coin", "{ 'version': 1, 'components': { 'Coin': {} } }".replace('\'', '"'));
        int coin = prefabs.spawn(world, "coin", 0f, 0f, 0f);
        assertThat(prefabs.prefabChildren("coin")).isZero();
        assertThat(child(coin, "arm")).isEqualTo(World.NONE);
        assertThat(world.has(coin, PrefabParts.class)).isFalse();
    }

    @Test
    void anUnknownPathIsNamed() {
        int root = prefabs.spawn(world, "post", 0f, 0f, 0f);
        assertThatThrownBy(() -> child(root, "arm/lam")).isInstanceOf(IllegalArgumentException.class).hasMessage(
                "prefabs/post.json: prefab \"post\" has no child \"arm/lam\" (it has [arm, arm/lamp, sign, sign/nail])");
    }

    @Test
    void aChangedNestedPrefabIsUsedByTheNextSpawn() {
        prefabs.spawn(world, "post", 0f, 0f, 0f);
        assets.put("sign", "{ \"version\": 1, \"components\": { \"Coin\": {}, \"Health\": { \"max\": 9 } } }");
        assets.generation++;
        int root = prefabs.spawn(world, "post", 0f, 0f, 0f);
        assertThat(world.get(child(root, "sign"), Health.class).max).isEqualTo(9);
        assertThat(prefabs.prefabChildren("post")).isEqualTo(3);
    }

    @Test
    void dataOfTheEditorMakesChildrenToo() {
        int root = prefabs.spawnData(world, "draft", new JsonReader().parse(POST), 0f, 0f, 0f);
        IntArray below = new IntArray();
        world.transforms().getChildren(root, below);
        assertThat(below.size).isEqualTo(2);
        assertThat(world.get(child(root, "sign"), Coin.class).value).isEqualTo(7);
    }

    @Test
    void componentsMayRefuseToBeOnAChild() {
        registry.registerChildRule(Health.class, h -> h.max > 1 ? "too healthy" : null);
        prefabs.spawn(world, "post", 0f, 0f, 0f);   // the root may
        assets.put("bad", "{ \"version\": 1, \"components\": {}, \"children\": [ { \"name\": \"a\", "
                + "\"components\": { \"Health\": { \"max\": 2 } } } ] }");
        assertThatThrownBy(() -> prefabs.spawn(world, "bad", 0f, 0f, 0f)).isInstanceOf(PrefabException.class)
                .hasMessageContaining("child \"a\" of prefab \"bad\": too healthy");
        assertThatThrownBy(() -> registry.registerChildRule(Health.class, h -> null))
                .hasMessageContaining("already has a rule");
    }
}
