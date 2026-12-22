package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.PointLight;
import java.lang.management.ManagementFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Pooled prefabs with children (F3-105, criteria 3 and 5). */
class EntityPoolChildrenTest extends KitTestBase {

    private EntityPool pool;

    @BeforeEach
    void lamps() {
        assets.prefab("lamp", """
                { "version": 1, "components": { "Health": { "max": 3 } }, "children": [
                    { "name": "post", "position": [0, 2, 0], "components": { "Team": { "id": 4 } }, "children": [
                        { "name": "bulb", "position": [0, 1, 0], "components": { "PointLight": { "range": 8 } },
                          "children": [ { "name": "glow", "components": { "Lifetime": { "seconds": 9 } } } ] } ] },
                    { "name": "foot", "scale": 2, "components": { "Team": { "id": 5 } } } ] }""");
        pool = EntityPool.ofPrefab(world, prefabs, "lamp", 1);
    }

    private int child(int root, String path) {
        return prefabs.child(world, root, path);
    }

    private Vector3 at(int entity) {
        return world.transforms().getWorldPosition(entity, new Vector3());
    }

    @Test
    void childrenComeBackAsThePrefabHasThem() {
        int entities = world.entityCount();
        int lamp = pool.obtain(5f, 0f, 0f);
        int bulb = child(lamp, "post/bulb");
        assertThat(at(bulb)).isEqualTo(new Vector3(5f, 3f, 0f));
        PointLight light = world.get(bulb, PointLight.class);
        light.range = 1f;
        world.get(bulb, Transform.class).position.set(9f, 9f, 9f);
        world.remove(child(lamp, "foot"), Team.class);
        world.add(child(lamp, "foot"), new Health());

        Despawn.despawn(world, lamp);
        assertThat(world.isAlive(bulb)).isTrue();
        assertThat(world.has(bulb, PointLight.class)).isFalse();
        assertThat(world.has(bulb, Transform.class)).isFalse();

        assertThat(pool.obtain(1f, 0f, 0f)).isEqualTo(lamp);
        assertThat(child(lamp, "post/bulb")).isEqualTo(bulb);
        assertThat(world.get(bulb, PointLight.class)).isSameAs(light);
        assertThat(light.range).isEqualTo(8f);
        assertThat(at(bulb)).isEqualTo(new Vector3(1f, 3f, 0f));
        assertThat(world.transforms().isAncestor(child(lamp, "post"), bulb)).isTrue();
        assertThat(world.get(child(lamp, "foot"), Team.class).id).isEqualTo(5);
        assertThat(world.has(child(lamp, "foot"), Health.class)).isFalse();
        assertThat(world.entityCount()).isEqualTo(entities);
    }

    @Test
    void aDestroyedChildIsMadeAgain() {
        int entities = world.entityCount();
        int lamp = pool.obtain(5f, 0f, 0f);
        world.destroy(child(lamp, "post"));
        assertThat(child(lamp, "post/bulb/glow")).isEqualTo(World.NONE);
        Despawn.despawn(world, lamp);
        pool.obtain(2f, 0f, 0f);
        assertThat(at(child(lamp, "post/bulb/glow"))).isEqualTo(new Vector3(2f, 3f, 0f));
        assertThat(world.entityCount()).isEqualTo(entities);
    }

    @Test
    void freedAndUsedAgainInsideOneSystem() {
        int lamp = pool.obtain(5f, 0f, 0f);
        world.addSystem(new EntitySystem(Phase.FIXED, world.family(Pooled.class)) {
            @Override
            protected void begin() {
                pool.free(lamp);
                pool.obtain(7f, 0f, 0f);
            }

            @Override
            protected void process(int entity, float delta) {
            }
        });
        world.runPhase(Phase.FIXED, time);
        assertThat(at(child(lamp, "post/bulb"))).isEqualTo(new Vector3(7f, 3f, 0f));
        assertThat(world.transforms().getChildCount(lamp)).isEqualTo(2);
    }

    @Test
    void aWarmPoolMakesNoGarbage() {
        world.addSystem(new EntitySystem(Phase.FIXED, world.family(Pooled.class)) {
            private int lamp = World.NONE;

            @Override
            protected void begin() {
                if (lamp != World.NONE) {
                    Despawn.despawn(world, lamp);
                }
                lamp = pool.obtain(1f, 0f, 0f);
                if (child(lamp, "post/bulb") == lamp) {
                    throw new IllegalStateException();
                }
            }

            @Override
            protected void process(int entity, float delta) {
            }
        });
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long allocated = 0;
        for (int i = 0; i < 30_000; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            world.runPhase(Phase.FIXED, time);
            if (i >= 29_000) {
                allocated += threads.getThreadAllocatedBytes(id) - before;
            }
        }
        assertThat(allocated).as("bytes allocated over 1,000 steps").isLessThan(1_000L);
    }
}
