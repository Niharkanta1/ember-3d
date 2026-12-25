package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.kit.combat.AimHelp;
import dev.ember3d.kit.combat.HitscanHit;
import dev.ember3d.kit.combat.ShoulderAim;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.physics.RigidBody;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** A shot meets what the cross points at, or what the cross says that is in the way (F3-161, criteria 1 and 2). */
class ShoulderAimTest {

    private final Dolls d = new Dolls(0f, 0f, 0f);
    private final ShoulderAim aim = new ShoulderAim(new PhysicsShots(d.g.physics));
    private final Weapon gun = d.g.world.add(d.hero, new Weapon());
    private final Vector3 chest = new Vector3();
    private final Vector3 muzzle = new Vector3();

    @AfterEach
    void close() {
        d.close();
    }

    ShoulderAimTest() {
        gun.hitscan = true;
        gun.radius = 0f;
        gun.range = 100f;
        gun.rate = 60f;
        gun.spread = 0f;
        d.rig.aim = 1f;
        d.frame(Ground.STEP);
    }

    /** The barrel is to the right of the body and ahead, as a rifle's. */
    private void aim() {
        d.g.world.transforms().getInterpolatedWorldPosition(d.hero, d.time.alpha(), chest).add(0f, 1.35f, 0f);
        muzzle.set(chest).mulAdd(d.rig.ahead, 0.8f).add(-0.15f * d.rig.ahead.z, 0f, 0.15f * d.rig.ahead.x);
        aim.update(d.rig, d.hero, chest, muzzle, gun.mask);
    }

    private float fastest;
    private int shots;
    private final dev.ember3d.physics.CastHit between = new dev.ember3d.physics.CastHit();

    private HitscanHit shoot() {
        int before = d.g.sent(HitscanHit.class).size();
        d.shooting.weapons.fireAt(d.hero, aim.gun, aim.point);
        for (int i = 0; i < 3; i++) {
            d.frame(Ground.STEP * 1.01);
        }
        List<HitscanHit> hits = d.g.sent(HitscanHit.class);
        assertThat(hits.size()).isGreaterThan(before);
        return hits.get(before);
    }

    private void shootAtHundred(Runnable meanwhile) {
        Random r = new Random(161);
        for (int i = 0; shots < 100; i = (i + 1) % 100) {
            Vector3 feet = d.g.pos(d.hero);
            float far = 3f + 47f * i / 99f;
            double angle = r.nextDouble() * Math.PI * 2;
            float up = Math.min(far * 0.4f, 12f);
            Vector3 place = new Vector3(feet.x + (float) Math.sin(angle) * far, feet.y + 1f + r.nextFloat() * up,
                    feet.z + (float) Math.cos(angle) * far);
            int target = d.g.box(RigidBody.Type.STATIC, 0.12f, 0.12f, 0.12f, place.x, place.y, place.z);
            meanwhile.run();
            fastest = Math.max(fastest, d.g.walker(d.hero).velocity.len());
            d.frame(Ground.STEP * (1.05 + r.nextDouble()));
            if (d.g.physics.raycast(d.g.pos(d.hero).cpy().add(0f, 1.3f, 0f), place.cpy().sub(d.g.pos(d.hero))
                    .sub(0f, 1.3f, 0f), far - 0.5f, ~0, d.hero, between)) {   // the slope is before it
                d.g.world.destroy(target);
                continue;
            }
            shots++;
            d.lookAt(place);
            aim();
            Vector3 cross = new Vector3();
            assertThat(d.rig.point(cross)).as("shot " + i).isTrue();
            assertThat(aim.blocked).as("shot " + i).isFalse();
            assertThat(aim.entity).as("shot " + i).isEqualTo(target);
            HitscanHit hit = shoot();
            assertThat(cross.dst(hit.toX(), hit.toY(), hit.toZ())).as("shot " + i + " at " + far + " m")
                    .isLessThan(0.05f);
            d.g.world.destroy(target);
        }
    }

    @Test
    void standingAllHit() {
        shootAtHundred(() -> { });
    }

    @Test
    void runningAllHit() {
        d.g.world.get(d.hero, dev.ember3d.kit.character.CharacterControls.class).locked = false;
        int[] n = {0};
        shootAtHundred(() -> {
            int[] keys = {com.badlogic.gdx.Input.Keys.W, com.badlogic.gdx.Input.Keys.A, com.badlogic.gdx.Input.Keys.S,
                com.badlogic.gdx.Input.Keys.D};
            d.input.source().keyUp(keys[(n[0] + 3) % 4]);
            d.input.source().keyDown(keys[n[0]++ % 4]);
            d.frame(0.2);
        });
        assertThat(fastest).isGreaterThan(2.5f);
    }

    @Test
    void onASlopeAllHit() {
        d.g.ramp(25f);
        d.g.at(d.hero).teleport(0f, 2.9f, 9f);
        for (int i = 0; i < 60; i++) {
            d.frame(Ground.STEP);
        }
        assertThat(d.g.pos(d.hero).y).isGreaterThan(1f);
        shootAtHundred(() -> { });
    }

    @Test
    void aPillarBeforeTheMuzzleIsHitAndTheCrossSaysSo() {
        int target = d.g.box(RigidBody.Type.STATIC, 0.5f, 0.5f, 0.1f, -0.6f, 1.5f, 20f);
        // before the barrel, and left of what the camera looks past
        int pillar = d.g.box(RigidBody.Type.STATIC, 0.1f, 1.5f, 0.1f, -0.1f, 1.5f, 1.6f);
        d.frame(Ground.STEP * 2);
        d.lookAt(new Vector3(-0.6f, 1.5f, 19.9f));
        aim();
        assertThat(aim.entity).isEqualTo(pillar);
        assertThat(aim.blocked).isTrue();
        Vector3 cross = new Vector3();
        d.rig.point(cross);
        assertThat(cross.z).as("the cross itself is on the target").isGreaterThan(19f);
        HitscanHit hit = shoot();
        assertThat(aim.place.dst(hit.toX(), hit.toY(), hit.toZ())).isLessThan(0.05f);
        d.g.world.destroy(pillar);
        d.frame(Ground.STEP);
        aim();
        assertThat(aim.blocked).isFalse();
        assertThat(aim.entity).isEqualTo(target);
    }

    @Test
    void aBarrelInAWallShootsTheWall() {
        int wall = d.g.box(RigidBody.Type.STATIC, 3f, 2f, 0.1f, 0f, 2f, 0.6f);
        d.frame(Ground.STEP * 2);
        aim();
        assertThat(aim.gun).isEqualTo(chest);
        assertThat(aim.entity).isEqualTo(wall);
    }

    @Test
    void theStickTurnsSlowerOverAnEnemyAndTheMouseDoesNot() {
        int enemy = d.shooting.target(0f, 0f, 12f, 2);
        d.g.world.add(d.hero, new dev.ember3d.kit.common.Team()).id = 1;
        AimHelp help = new AimHelp(d.g.world, new PhysicsShots(d.g.physics));
        for (int i = 0; i < 60; i++) {
            d.frame(Ground.STEP);
            d.lookAt(new Vector3(0f, 1.2f, 12f));
            help.update(d.rig, d.hero, ~0, Ground.STEP);
        }
        assertThat(help.over).isEqualTo(enemy);
        assertThat(d.rig.lookShare).isLessThan(0.55f);
        float yaw = d.rig.yaw;
        d.input.source().keyDown(com.badlogic.gdx.Input.Keys.RIGHT);
        d.frame(0.1);
        float over = yaw - d.rig.yaw;
        d.rig.lookShare = 1f;
        yaw = d.rig.yaw;
        d.frame(0.1);
        assertThat(over).isLessThan((yaw - d.rig.yaw) * 0.6f).isPositive();
        d.rig.yaw = 90f;
        d.input.source().keyUp(com.badlogic.gdx.Input.Keys.RIGHT);
        for (int i = 0; i < 60; i++) {
            d.frame(Ground.STEP);
            help.update(d.rig, d.hero, ~0, Ground.STEP);
        }
        assertThat(d.rig.lookShare).isGreaterThan(0.98f);
    }
}
