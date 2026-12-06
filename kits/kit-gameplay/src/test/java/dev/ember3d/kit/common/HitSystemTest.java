package dev.ember3d.kit.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** Hit boxes against hurt boxes on planar colliders (F3-029, criterion 1; Ember2D F-021's rules). */
class HitSystemTest extends KitTestBase {

    final Collision collision = new Collision(world, events);

    HitSystemTest() {
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(new HitSystem(world, health, collision));
    }

    /** A circle collider of radius 0.5 at (x, z) with a hitbox of the team. */
    Hitbox hitbox(int e, int team) {
        world.add(e, new Collider()).radius = 0.5f;
        world.add(e, new Team()).id = team;
        return world.add(e, new Hitbox());
    }

    /** A hurtable circle of radius 0.4 at (x, z): 3 health, no invulnerability window. */
    int hurtbox(float x, float z, int team) {
        int e = target(x, z, team);
        world.get(e, Health.class).invulnerableSeconds = 0f;
        world.add(e, new Collider()).radius = 0.4f;
        world.add(e, new Hurtbox());
        return e;
    }

    int hp(int e) {
        return world.get(e, Health.class).current;
    }

    @Test
    void anOverlappingHitboxDamagesOtherTeamsOncePerActivationWithKnockback() {
        Hitbox hb = hitbox(body(0f, 0f), 2);
        hb.knockback = 1.5f;
        int foe = hurtbox(0.8f, 0f, 1);
        int mate = hurtbox(-0.8f, 0f, 2);
        int far = hurtbox(3f, 0f, 1);
        frames(30);
        assertThat(hp(foe)).isEqualTo(2);
        assertThat(hp(mate)).isEqualTo(3);
        assertThat(hp(far)).isEqualTo(3);
        Damaged d = (Damaged) seen.stream().filter(Damaged.class::isInstance).findFirst().orElseThrow();
        assertThat(d.knockbackX()).isCloseTo(1.5f, within(1e-4f));
        assertThat(d.knockbackZ()).isCloseTo(0f, within(1e-4f));

        hb.restart();
        frames(1);
        assertThat(hp(foe)).isEqualTo(1);
        hb.active = false;
        frames(1);
        hb.active = true;   // turning it on again starts a new activation
        frames(1);
        assertThat(hp(foe)).isZero();
    }

    @Test
    void itNeverHurtsItselfAndRespectsHeights() {
        int both = body(0f, 0f);
        hitbox(both, 1);
        world.add(both, new Health()).invulnerableSeconds = 0f;
        world.add(both, new Hurtbox());
        int high = hurtbox(0.5f, 0f, 2);
        Collider c = world.get(high, Collider.class);
        c.minY = 3f;
        c.maxY = 4f;
        frames(10);
        assertThat(hp(both)).isEqualTo(3);
        assertThat(hp(high)).isEqualTo(3);
    }

    @Test
    void activeSecondsTurnsItOffAndDestroyOnHitDespawns() {
        Hitbox swing = hitbox(body(0f, 0f), 1);
        swing.activeSeconds = 0.1f;
        frames(7);   // 0.117 s
        assertThat(swing.active).isFalse();
        int foe = hurtbox(0.5f, 0f, 2);
        frames(5);
        assertThat(hp(foe)).isEqualTo(3);

        int shot = body(5f, 0f);
        hitbox(shot, 1).destroyOnHit = true;
        int other = hurtbox(5.5f, 0f, 2);
        frames(2);
        assertThat(hp(other)).isEqualTo(2);
        assertThat(world.isAlive(shot)).isFalse();
        assertThat(world.has(other, Transform.class)).isTrue();
    }
}
