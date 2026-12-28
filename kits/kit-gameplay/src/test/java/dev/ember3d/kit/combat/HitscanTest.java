package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Shots that hit at once (F3-129, criteria 1, 2 and 5) on planar collision. */
class HitscanTest extends CombatTestBase {

    private final int player = shooter(0f, 0f, 1);
    private final Weapon gun = weapon(player);
    private final List<HitscanHit> hits = new ArrayList<>();

    HitscanTest() {
        gun.projectile = "";
        gun.hitscan = true;
        gun.radius = 0f;
        gun.range = 50f;
        gun.damage = 1;
        gun.aimZ = 1f;
        events.onGlobal(HitscanHit.class, hits::add);
    }

    /** One volley, after the collision has seen what stands there. */
    private void shoot() {
        frames(1);
        gun.cooldownLeft = 0f;
        gun.firing = true;
        frames(1);
        gun.firing = false;
    }

    private int health(int e) {
        return healthOf(e).current < 0 ? healthOf(e).max : healthOf(e).current;
    }

    @Test
    void itHurtsInTheStepItIsFired() {
        int target = body(0f, 30f, 2);
        shoot();
        assertThat(health(target)).isEqualTo(2);
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).target()).isEqualTo(target);
        assertThat(hits.get(0).shooter()).isEqualTo(player);
        assertThat(hits.get(0).toZ()).isCloseTo(29.6f, within(0.01f));
        assertThat(projectiles.active()).isZero();
    }

    @Test
    void aWallStopsItAndKeepsAMark() {
        int target = body(0f, 30f, 2);
        int wall = wall(0f, 10f, 2f, 0.5f);
        gun.impactDecal = "scorch";
        shoot();
        assertThat(health(target)).isEqualTo(3);
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).target()).isEqualTo(wall);
        assertThat(hits.get(0).damage()).isZero();
        assertThat(decals.spawned).hasSize(1);
    }

    @Test
    void intoTheAirItEndsAtItsRange() {
        shoot();
        assertThat(hits).hasSize(1);
        assertThat(hits.get(0).target()).isEqualTo(World.NONE);
        assertThat(hits.get(0).toZ() - hits.get(0).fromZ()).isCloseTo(50f, within(0.01f));
    }

    @Test
    void itGoesThroughAsManyAsItMayAndNeverHurtsItsOwn() {
        int friend = body(0f, 3f, 1);
        int first = body(0f, 5f, 2);
        int second = body(0f, 8f, 2);
        int third = body(0f, 11f, 2);
        gun.pierce = 1;
        shoot();
        assertThat(List.of(health(friend), health(first), health(second), health(third))).containsExactly(3, 2, 2, 3);
        assertThat(hits).hasSize(2);
    }

    @Test
    void damageFallsWithTheDistance() {
        gun.falloffStart = 10f;
        gun.falloffEnd = 30f;
        gun.falloffDamage = 0.5f;
        assertThat(ProjectileSystem.falloff(gun, 5f)).isEqualTo(1f);
        assertThat(ProjectileSystem.falloff(gun, 10f)).isEqualTo(1f);
        assertThat(ProjectileSystem.falloff(gun, 20f)).isCloseTo(0.75f, within(1e-4f));
        assertThat(ProjectileSystem.falloff(gun, 40f)).isEqualTo(0.5f);
        int target = body(0f, 41f, 2);
        healthOf(target).max = 1000;
        gun.damage = 100;
        shoot();
        assertThat(health(target)).isEqualTo(950);
    }

    @Test
    void theHeadCountsTwice() {
        int target = body(0f, 5f, 2);
        healthOf(target).max = 1000;
        HitParts parts = world.add(target, new HitParts());
        parts.names = new String[] {"head"};
        parts.from = new float[] {1.45f};
        parts.to = new float[] {1.9f};
        parts.factors = new float[] {2f};
        gun.damage = 10;
        gun.muzzleHeight = 1f;
        shoot();
        gun.muzzleHeight = 1.6f;
        shoot();
        assertThat(hits.stream().map(HitscanHit::part)).containsExactly("", "head");
        assertThat(hits.stream().map(HitscanHit::damage)).containsExactly(10, 20);
        assertThat(health(target)).isEqualTo(970);
    }

    @Test
    void theSpreadIsAConeAroundTheAim() {
        MathUtils.random.setSeed(3);
        gun.spread = 5f;
        gun.count = 200;
        weapons.fireAt(player, new Vector3(0f, 1f, 0f), new Vector3(3f, 5f, 4f));
        frames(1);
        assertThat(hits).hasSize(200);
        Vector3 aim = new Vector3(3f, 4f, 4f).nor();
        Vector3 middle = new Vector3();
        double most = 0;
        for (HitscanHit h : hits) {
            Vector3 way = new Vector3(h.toX() - h.fromX(), h.toY() - h.fromY(), h.toZ() - h.fromZ()).nor();
            most = Math.max(most, Math.toDegrees(Math.acos(Math.min(1f, way.dot(aim)))));
            middle.add(way);
        }
        assertThat(most).isBetween(4.5, 5.05);
        assertThat(Math.toDegrees(Math.acos(Math.min(1f, middle.nor().dot(aim))))).isLessThan(0.7);
    }

    @Test
    @Tag("timing")
    void sixHundredShotsASecondCostLittle() {
        for (int i = 0; i < 60; i++) {
            Health h = healthOf(body(MathUtils.random(-13f, 13f), MathUtils.random(3f, 26f), 2));
            h.max = 1_000_000;
        }
        gun.count = 10;   // in every one of 60 steps a second
        gun.spread = 20f;
        gun.rate = 1000f;
        gun.firing = true;
        double best = Double.MAX_VALUE;
        for (int batch = 0; batch < 6; batch++) {
            long nanos = 0;
            for (int s = 0; s < 120; s++) {
                long start = System.nanoTime();
                world.runPhase(Phase.FIXED, time);
                nanos += System.nanoTime() - start;
                events.flush();
                hits.clear();
                seen.clear();
            }
            best = Math.min(best, nanos / 120 / 1e6);
        }
        System.out.printf("HitscanTest: 10 shots a step cost %.3f ms (best batch)%n", best);
        assertThat(best).isLessThan(0.2);
    }
}
