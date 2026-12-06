package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** The 3D parts of the common kit (F3-008): knockback, pools, spawners in a hierarchy, flash, invulnerability. */
class CommonKit3dTest extends KitTestBase {

    @Test
    void damagedCarriesAThreeComponentKnockback() {
        int victim = target(0f, 0f, 2);

        assertThat(health.damage(victim, 1, World.NONE, 1f, 0.5f, -3f)).isTrue();

        Damaged d = (Damaged) seen.get(0);
        assertThat(new float[] {d.knockbackX(), d.knockbackY(), d.knockbackZ()}).containsExactly(1f, 0.5f, -3f);
        assertThat(world.get(victim, Transform.class).position).as("the kit only reports it")
                .isEqualTo(new Vector3());
    }

    @Test
    void obtainPlacesTheEntityInThreeDimensions() {
        assets.prefab("fx/spark", "{ \"version\": 1, \"components\": { \"Lifetime\": {} } }");
        EntityPool pool = EntityPool.ofPrefab(world, prefabs, "fx/spark", 1);

        int fresh = pool.obtain(1f, 2f, 3f);
        int extra = pool.obtain(4f, 5f, 6f);   // the pool is empty: a new entity

        assertThat(world.get(fresh, Transform.class).position).isEqualTo(new Vector3(1f, 2f, 3f));
        assertThat(world.get(extra, Transform.class).position).isEqualTo(new Vector3(4f, 5f, 6f));
    }

    @Test
    void aTurnedParentedSpawnerSpawnsAtItsWorldPositionPlusItsTurnedOffset() {
        world.addSystem(new SpawnerSystem(world, prefabs, events));
        assets.prefab("enemy", "{ \"version\": 1, \"components\": { \"Transform\": {} } }");
        int parent = body(10f, 0f);
        int spawner = body(0f, 0f);
        Transform local = world.get(spawner, Transform.class);
        local.position.set(4f, 0f, 2f);
        local.setRotation(90f, 0f, 0f);   // yaw 90: forward +Z turns to +X
        world.transforms().setParent(spawner, parent, false);   // keep the local values under the parent
        Spawner s = world.add(spawner, new Spawner());
        s.prefab = "enemy";
        s.offset.set(0f, 0f, 1.5f);

        frames(1);

        Spawned spawned = (Spawned) seen.stream().filter(Spawned.class::isInstance).findFirst().orElseThrow();
        Vector3 at = world.get(spawned.entity(), Transform.class).position;
        assertThat(at.x).as("parent 10 + local 4 + turned offset 1.5").isCloseTo(15.5f, within(1e-4f));
        assertThat(at.y).isCloseTo(0f, within(1e-4f));
        assertThat(at.z).isCloseTo(2f, within(1e-4f));
    }

    @Test
    void aSecondHitRestartsTheFlash() {
        world.addSystem(new HitFlashSystem(world, events));
        int e = target(0f, 0f, 2);
        world.get(e, Health.class).invulnerableSeconds = 0f;
        HitFlash flash = world.add(e, new HitFlash());
        flash.seconds = 0.1f;

        health.damage(e, 1, World.NONE, 0f, 0f, 0f);
        frames(4);   // 0.067 s
        health.damage(e, 1, World.NONE, 0f, 0f, 0f);
        frames(4);   // 0.067 s after the second hit

        assertThat(flash.strength).as("still on: the second hit restarted it").isEqualTo(1f);
        frames(3);
        assertThat(flash.strength).isZero();
    }

    @Test
    void theHitFlashShowsOnTheEntitysModel() {
        world.addSystem(new HitFlashSystem(world, events));
        int e = target(0f, 0f, 2);
        HitFlash flash = world.add(e, new HitFlash());
        flash.seconds = 0.1f;
        flash.color.set(1f, 0.25f, 0.25f, 1f);
        dev.ember3d.render.Model model = world.add(e, new dev.ember3d.render.Model("model.crate"));
        assertThat(model.flash.a).as("no flash before a hit").isZero();

        health.damage(e, 1, World.NONE, 0f, 0f, 0f);
        assertThat(model.flash).isEqualTo(new com.badlogic.gdx.graphics.Color(1f, 0.25f, 0.25f, 1f));
        frames(7);   // 0.117 s

        assertThat(model.flash.a).as("off after its time").isZero();
        assertThat(model.flash.r).isEqualTo(1f);
    }

    @Test
    void invulnerabilityBlocksRepeatsAndHealingStopsAtMax() {
        int victim = target(0f, 0f, 2);   // max 3, invulnerable 0.5 s
        Health h = world.get(victim, Health.class);

        assertThat(health.damage(victim, 1, World.NONE, 0f, 0f, 0f)).isTrue();
        assertThat(health.isInvulnerable(victim)).isTrue();
        assertThat(health.damage(victim, 1, World.NONE, 0f, 0f, 0f)).as("inside the window").isFalse();
        frames(31);   // past 0.5 s
        assertThat(health.isInvulnerable(victim)).isFalse();
        assertThat(health.damage(victim, 1, World.NONE, 0f, 0f, 0f)).isTrue();
        assertThat(h.current).isEqualTo(1);

        health.heal(victim, 10);
        assertThat(h.current).isEqualTo(3);
        health.kill(victim, World.NONE);
        health.heal(victim, 1);
        assertThat(h.current).as("the dead stay dead").isZero();
        assertThat(count(Died.class)).isEqualTo(1);
    }
}
