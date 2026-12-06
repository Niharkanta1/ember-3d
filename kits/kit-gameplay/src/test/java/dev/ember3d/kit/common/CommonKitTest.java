package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The common kit (F3-008; ported from Ember2D's F-021 tests): damage, lifetime, spawners, pools, data and hit-flash
 * timing. Ember2D's four hit-box and trigger-zone cases come back with Phase 2's planar collision.
 */
class CommonKitTest extends KitTestBase {

    // ---- damage ----

    @Test
    void theDamageMultiplierScalesEveryHit() {
        int victim = target(0f, 0f, 2);
        Health h = world.get(victim, Health.class);
        h.max = 20;   // five hearts counted in quarters
        h.current = 20;
        h.invulnerableSeconds = 0f;
        h.damageMultiplier = 2;
        assertThat(health.damage(victim, 1, World.NONE, 0f, 0f, 0f)).isTrue();
        assertThat(h.current).isEqualTo(18);
        assertThat(((Damaged) seen.get(0)).amount()).as("the event reports what was taken").isEqualTo(2);
        h.damageMultiplier = 0;
        assertThat(health.damage(victim, 1, World.NONE, 0f, 0f, 0f)).as("immune").isFalse();
        assertThat(h.current).isEqualTo(18);
    }

    @Test
    void deathFiresOnceAndCanDespawn() {
        int victim = target(5f, 0f, 2);
        world.get(victim, Health.class).invulnerableSeconds = 0f;
        world.get(victim, Health.class).destroyOnDeath = true;
        assertThat(health.damage(victim, 2, World.NONE, 0f, 0f, 0f)).isTrue();
        assertThat(health.damage(victim, 5, World.NONE, 0f, 0f, 0f)).isTrue();
        assertThat(health.damage(victim, 5, World.NONE, 0f, 0f, 0f)).isFalse();
        health.kill(victim, World.NONE);
        assertThat(count(Died.class)).isEqualTo(1);
        assertThat(world.isAlive(victim)).isFalse();
        assertThat(((Damaged) seen.get(1)).healthLeft()).isZero();

        int other = target(9f, 0f, 2);
        health.damage(other, 1, World.NONE, 0f, 0f, 0f);
        health.heal(other, 10);
        assertThat(world.get(other, Health.class).current).isEqualTo(3);
        assertThat(health.damage(other, 0, World.NONE, 0f, 0f, 0f)).isFalse();
    }

    // ---- lifetime, spawners, pools ----

    @Test
    void lifetimeDespawnsAndPooledEntitiesGoBack() {
        world.addSystem(new LifetimeSystem(world));
        assets.prefab("fx/spark", "{ \"version\": 1, \"components\": { \"Lifetime\": { \"seconds\": 0.5 } } }");
        EntityPool pool = EntityPool.ofPrefab(world, prefabs, "fx/spark", 2);
        int plain = body(0f, 0f);
        world.add(plain, new Lifetime()).seconds = 0.25f;
        int spark = pool.obtain(3f, 0f, 4f);
        assertThat(world.get(spark, Transform.class).position.x).isEqualTo(3f);
        frames(20);
        assertThat(world.isAlive(plain)).isFalse();
        assertThat(world.isAlive(spark)).isTrue();
        frames(15);
        assertThat(world.isAlive(spark)).as("pooled: kept alive").isTrue();
        assertThat(world.has(spark, Lifetime.class)).as("but out of play").isFalse();
        assertThat(pool.freeCount()).isEqualTo(2);
        assertThat(pool.inUse()).isZero();

        int again = pool.obtain(1f, 0f, 1f);
        assertThat(world.get(again, Lifetime.class).left).as("reset to the prefab").isEqualTo(-1f);
        Despawn.despawn(world, again);
        Despawn.despawn(world, again);   // twice is harmless
        assertThat(pool.freeCount()).isEqualTo(2);
        assertThatThrownBy(() -> pool.free(again)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aPoolReusesEntitiesAndComponentsAfterWarmUp() {
        assets.prefab("fx/boom", "{ \"version\": 1, \"components\": { \"Health\": { \"max\": 7 }, \"Team\": { \"id\": 2 } } }");
        EntityPool pool = EntityPool.ofPrefab(world, prefabs, "fx/boom", 3);
        int before = world.entityCount();
        List<Integer> ids = new ArrayList<>();
        List<Object> healths = new ArrayList<>();
        for (int round = 0; round < 5; round++) {
            int a = pool.obtain(round, 0f, 0f);
            int b = pool.obtain(round, 0f, 1f);
            Health h = world.get(a, Health.class);
            assertThat(h.max).isEqualTo(7);
            assertThat(h.current).as("reset").isEqualTo(-1);
            h.current = 1;   // changed during play
            world.get(a, Team.class).id = 9;
            ids.add(a);
            ids.add(b);
            healths.add(h);
            Despawn.despawn(world, a);
            Despawn.despawn(world, b);
        }
        assertThat(world.entityCount()).as("no new entities").isEqualTo(before);
        assertThat(ids.stream().distinct().count()).isLessThanOrEqualTo(3);
        assertThat(healths.stream().distinct().count()).as("no new component instances").isLessThanOrEqualTo(3);
        int c = pool.obtain(0f, 0f, 0f);
        assertThat(world.get(c, Team.class).id).isEqualTo(2);
        assertThat(pool.owns(c)).isTrue();
        assertThat(pool.owns(body(0f, 0f))).isFalse();
    }

    @Test
    void spawnersKeepIntervalBurstTotalAndCap() {
        world.addSystem(new SpawnerSystem(world, prefabs, events));
        assets.prefab("enemy", "{ \"version\": 1, \"components\": { \"Health\": {} } }");
        int spawner = body(10f, 0f);
        Spawner s = world.add(spawner, new Spawner());
        s.prefab = "enemy";
        s.interval = 1f;
        s.burst = 2;
        s.maxAlive = 3;
        s.total = 5;
        s.offset.set(0f, 2f, 0f);
        frames(1);
        assertThat(count(Spawned.class)).as("no delay: at once").isEqualTo(2);
        Spawned first = (Spawned) seen.get(0);
        assertThat(world.get(first.entity(), Transform.class).position.y).isEqualTo(2f);
        frames(62);
        assertThat(count(Spawned.class)).as("capped at 3 alive").isEqualTo(3);
        frames(120);
        assertThat(count(Spawned.class)).isEqualTo(3);
        seen.stream().filter(Spawned.class::isInstance).map(e -> ((Spawned) e).entity()).toList()
                .forEach(world::destroy);
        frames(1);
        assertThat(count(Spawned.class)).isEqualTo(5);
        assertThat(count(SpawnerFinished.class)).isEqualTo(1);
        frames(120);
        assertThat(count(Spawned.class)).as("total reached").isEqualTo(5);
    }

    @Test
    void aSpawnerCanWaitForAZone() {
        world.addSystem(new SpawnerSystem(world, prefabs, events));
        assets.prefab("enemy", "{ \"version\": 1, \"components\": {} }");
        Spawner s = world.add(body(0f, 0f), new Spawner());
        s.prefab = "enemy";
        s.waitFor = "gate";
        s.delay = 0.5f;
        frames(60);
        assertThat(count(Spawned.class)).isZero();
        events.publish(new ZoneEntered(World.NONE, World.NONE, "other"));
        frames(60);
        assertThat(count(Spawned.class)).isZero();
        events.publish(new ZoneEntered(World.NONE, World.NONE, "gate"));
        frames(20);
        assertThat(count(Spawned.class)).as("after the delay").isZero();
        frames(20);
        assertThat(count(Spawned.class)).isEqualTo(1);
    }

    // ---- data and feedback ----

    @Test
    void theComponentsAreUsableFromData() {
        assertThat(registry.names()).contains("Health", "Team", "Lifetime", "Spawner", "HitFlash", "Hitbox", "Hurtbox",
                "TriggerZone");   // the hit shapes and zones came back with F3-029
        assets.prefab("p", "{ \"version\": 1, \"components\": { \"Health\": { \"max\": 5, \"destroyOnDeath\": true }, "
                + "\"HitFlash\": { \"color\": \"#FF4040\" }, "
                + "\"Spawner\": { \"prefab\": \"q\", \"waitFor\": \"z\", \"offset\": [0, 0, 1.5] } } }");
        int e = prefabs.spawn(world, "p", 0f, 0f, 0f);
        assertThat(world.get(e, Health.class).max).isEqualTo(5);
        assertThat(world.get(e, HitFlash.class).color).isEqualTo(com.badlogic.gdx.graphics.Color.valueOf("FF4040"));
        assertThat(world.get(e, Spawner.class).waitFor).isEqualTo("z");
        assertThat(world.get(e, Spawner.class).offset).isEqualTo(new com.badlogic.gdx.math.Vector3(0f, 0f, 1.5f));
    }

    @Test
    void aHitFlashesForItsTime() {
        world.addSystem(new HitFlashSystem(world, events));
        int e = target(0f, 0f, 2);
        HitFlash flash = world.add(e, new HitFlash());
        flash.seconds = 0.1f;
        flash.color.set(com.badlogic.gdx.graphics.Color.RED);
        frames(1);
        assertThat(flash.strength).isZero();
        health.damage(e, 1, World.NONE, 0f, 0f, 0f);
        assertThat(flash.strength).as("on at once").isEqualTo(1f);
        frames(3);   // 0.05 s
        assertThat(flash.strength).isEqualTo(1f);
        frames(4);   // past 0.1 s
        assertThat(flash.strength).as("off after its time").isZero();
        assertThat(flash.left).isZero();
    }
}
