package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Mover;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Damaged;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.internal.ParticlePool;
import org.junit.jupiter.api.Test;

/** Projectiles (F3-029), criteria 4-6, fired along +Z at 18 m/s from (0, 1, 0) unless a test says otherwise. */
class ProjectileSystemTest extends CombatTestBase {

    static final float EPS = 1e-3f;

    final int player = shooter(0f, -1f, 1);
    final Weapon gun = weapon(player);

    int fire() {
        return projectiles.fire(gun, player, 0f, 1f, 0f, 0f, 1f);
    }

    @Test
    void aProjectileFliesAndEndsAtItsRangeBackInThePool() {   // criterion 4
        gun.range = 3f;
        int e = fire();
        frames(1);
        assertThat(transform(e).position.z).isCloseTo(0.3f, within(EPS));
        assertThat(transform(e).position.y).isCloseTo(1f, within(EPS));
        assertThat(projectiles.active()).isEqualTo(1);
        frames(9);   // 10 steps of 0.3 m
        assertThat(projectiles.active()).isZero();
        assertThat(world.has(e, Transform.class)).isFalse();   // back in the pool
        assertThat(fire()).isEqualTo(e);   // reused
        assertThat(seen(ProjectileImpact.class)).isEmpty();
    }

    @Test
    void itHurtsTheFirstTargetOfAnotherTeamWithKnockbackAlongItsFlight() {   // criterion 5
        int mate = body(0f, 2f, 1);
        int bystander = world.create();   // a mover without a hurtbox
        world.add(bystander, new Transform()).teleport(0f, 0f, 3f);
        world.add(bystander, new Collider()).radius = 0.4f;
        world.add(bystander, new Mover());
        int foe = body(0f, 5f, 2);
        int behind = body(0f, 7f, 2);
        fire();
        frames(30);
        assertThat(healthOf(mate).current).isEqualTo(3);
        assertThat(healthOf(foe).current).isEqualTo(2);
        assertThat(healthOf(behind).current).isEqualTo(3);
        Damaged d = seen(Damaged.class).get(0);
        assertThat(d.target()).isEqualTo(foe);
        assertThat(d.source()).isEqualTo(player);
        assertThat(d.knockbackZ()).isCloseTo(0.5f, within(EPS));
        assertThat(d.knockbackX()).isCloseTo(0f, within(EPS));
        ProjectileImpact hit = seen(ProjectileImpact.class).get(0);
        assertThat(hit.target()).isEqualTo(foe);
        assertThat(hit.normalZ()).isCloseTo(-1f, within(EPS));
        assertThat(projectiles.active()).isZero();
        assertThat(decals.spawned).isEmpty();
    }

    @Test
    void invulnerableTargetsArePassedAndPierceHitsEachTargetOnce() {   // criterion 5
        int dodging = body(0f, 2f, 2);
        healthOf(dodging).invulnerableLeft = 10f;
        int a = body(0f, 4f, 2);
        int b = body(0f, 6f, 2);
        int c = body(0f, 8f, 2);
        gun.pierce = 1;
        fire();
        frames(40);
        assertThat(healthOf(dodging).current).isEqualTo(3);
        assertThat(healthOf(a).current).isEqualTo(2);
        assertThat(healthOf(b).current).isEqualTo(2);
        assertThat(healthOf(c).current).isEqualTo(3);

        gun.pierce = 5;   // a slow projectile overlaps one target for many steps: still one hit
        gun.speed = 1f;
        int d = body(5f, 1f, 2);
        projectiles.fire(gun, player, 5f, 1f, 0f, 0f, 1f);
        frames(120);
        assertThat(healthOf(d).current).isEqualTo(2);
    }

    @Test
    void aWallEndsItAtTheSurfaceWithADecalFacingOut() {   // criterion 6
        int w = wall(0f, 5f, 2f, 0.5f);   // its near face is at z = 4.5
        gun.impactDecal = "scorch";
        gun.radius = 0.1f;
        fire();
        frames(30);
        assertThat(projectiles.active()).isZero();
        assertThat(decals.spawned).hasSize(1);
        float[] mark = decals.spawned.get(0);
        assertThat(mark[2]).isCloseTo(4.5f, within(0.01f));
        assertThat(mark[1]).isCloseTo(1f, within(EPS));
        assertThat(mark[4]).isCloseTo(-1f, within(EPS));   // the normal faces back out
        assertThat(decals.styles.get(0)).isSameAs(scorch);
        ProjectileImpact impact = seen(ProjectileImpact.class).get(0);
        assertThat(impact.target()).isEqualTo(w);
        assertThat(impact.z()).isCloseTo(4.5f, within(0.01f));

        gun.impactDecal = "nothing";   // unknown: logged, no decal
        fire();
        frames(30);
        assertThat(decals.spawned).hasSize(1);
        assertThat(seen(ProjectileImpact.class)).hasSize(2);
    }

    @Test
    void aWeaponFiresFromItsMuzzleThroughThePool() {   // criteria 4 and the weapon's link
        int foe = body(0f, 6f, 2);
        transform(player).teleport(0f, 0f, 0f);
        gun.aimZ = 1f;
        gun.firing = true;
        frames(1);
        gun.firing = false;
        assertThat(projectiles.active()).isEqualTo(1);
        frames(30);
        assertThat(healthOf(foe).current).isEqualTo(2);
    }

    @Test
    void particleEffectsBurstAtTheMuzzleAndWhereProjectilesHit() {   // F3-031, criterion 5
        ParticlePool pool = new ParticlePool();
        ParticleEffect one = new ParticleEffect().setSpeed(1f, 1f).setLifetime(10f, 10f);
        one.count = 1;
        one.spread = 0f;
        pool.define("flash", one);
        pool.define("sparks", one);
        projectiles.particles(pool);
        gun.muzzleEffect = "flash";
        gun.impactEffect = "sparks";
        wall(0f, 5f, 2f, 0.5f);   // near face at z = 4.5
        fire();
        float[] p = new float[3];
        float[] v = new float[3];
        assertThat(pool.count()).isEqualTo(1);
        pool.position(0, p);
        assertThat(p).containsExactly(new float[] {0f, 1f, 0f}, within(EPS));
        pool.velocity(0, v);
        assertThat(v).containsExactly(new float[] {0f, 0f, 1f}, within(EPS));   // along the shot
        frames(30);
        assertThat(pool.count()).isEqualTo(2);
        pool.position(1, p);
        assertThat(p[2]).isCloseTo(4.5f, within(0.01f));
        pool.velocity(1, v);
        assertThat(v).containsExactly(new float[] {0f, 0f, -1f}, within(EPS));   // off the wall

        int foe = body(3f, 3f, 2);
        projectiles.fire(gun, player, 3f, 1f, 0f, 0f, 1f);
        frames(30);
        assertThat(healthOf(foe).current).isEqualTo(2);
        assertThat(pool.count()).isEqualTo(4);
        pool.velocity(3, v);
        assertThat(v).containsExactly(new float[] {0f, 0f, -1f}, within(EPS));   // back along the flight

        gun.impactEffect = null;
        gun.muzzleEffect = "";
        fire();
        frames(30);
        assertThat(pool.count()).isEqualTo(4);
    }
}
