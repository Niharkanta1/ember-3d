package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Pooled;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Weapons (F3-029), criterion 3: rate, bursts, patterns, spin and facing. */
class WeaponSystemTest extends CombatTestBase {

    /** Pooled entities with a Transform: projectiles in flight (a free one keeps only its Pooled marker). */
    final Family bullets = world.family(Pooled.class, Transform.class);

    /**
     * Flight angles in whole degrees within [0, 360) (0 = +Z, 90 = +X) of the projectiles in flight within 5 m of the
     * muzzle at (mx, mz), sorted. Sines come from libGDX's table, so angles are rounded.
     */
    List<Float> angles(float mx, float mz) {
        List<Float> out = new ArrayList<>();
        IntArray e = bullets.entities();
        for (int i = 0; i < e.size; i++) {
            Transform t = transform(e.get(i));
            float dx = t.position.x - mx;
            float dz = t.position.z - mz;
            if (dx * dx + dz * dz > 25f) {
                continue;
            }
            float a = (float) Math.toDegrees(Math.atan2(dx, dz));
            out.add((float) (((Math.round(a) % 360) + 360) % 360));
        }
        out.sort(null);
        return out;
    }

    @Test
    void firesAtItsRateWhileFiring() {
        Weapon w = weapon(shooter(0f, 0f, 1));
        w.aimZ = 1f;
        w.firing = true;
        frames(60);
        assertThat(w.shots).isEqualTo(6);   // 6 volleys per second, one every 10 steps
        w.firing = false;
        frames(30);
        assertThat(w.shots).isEqualTo(6);
        w.rate = 0f;
        w.firing = true;
        frames(30);
        assertThat(w.shots).isEqualTo(6);
    }

    @Test
    void aBurstFiresItsShotsApartEvenWhenReleased() {
        Weapon w = weapon(shooter(0f, 0f, 1));
        w.aimZ = 1f;
        w.burst = 3;
        w.burstInterval = 0.05f;   // 3 steps
        w.rate = 1f;
        w.firing = true;
        frames(1);
        w.firing = false;
        assertThat(w.shots).isEqualTo(1);
        frames(2);
        assertThat(w.shots).isEqualTo(1);
        frames(1);
        assertThat(w.shots).isEqualTo(2);
        frames(3);
        assertThat(w.shots).isEqualTo(3);
        frames(30);
        assertThat(w.shots).isEqualTo(3);
        assertThat(projectiles.active()).isEqualTo(3);
    }

    @Test
    void countSpreadsOverTheArcAndAFullArcMakesARing() {
        Weapon w = weapon(shooter(0f, 0f, 1));
        w.aimZ = 1f;
        w.count = 3;
        w.arc = 90f;
        w.firing = true;
        frames(1);
        assertThat(angles(0f, 0.6f)).containsExactly(0f, 45f, 315f);

        Weapon ring = weapon(shooter(10f, 0f, 1));
        ring.aimZ = 1f;
        ring.count = 4;
        ring.arc = 360f;
        ring.muzzleDistance = 0f;
        ring.firing = true;
        w.firing = false;
        frames(8);   // the first volley's projectiles are far by now
        assertThat(angles(10f, 0f)).containsExactly(0f, 90f, 180f, 270f);
    }

    @Test
    void spinTurnsEachShotAndAZeroAimUsesTheFacing() {
        int e = shooter(0f, 0f, 1);
        Weapon w = weapon(e);
        transform(e).setRotation(90f, 0f, 0f);   // faces +X
        w.spin = 15f;
        w.rate = 60f;   // one shot per step
        w.muzzleDistance = 0f;
        w.speed = 6f;
        w.firing = true;
        frames(1);
        assertThat(angles(0f, 0f)).containsExactly(90f);
        frames(1);
        assertThat(angles(0f, 0f)).containsExactly(90f, 105f);
        assertThat(w.cooldownLeft).isCloseTo(1f / 60f, within(1e-4f));
    }

    @Test
    void anIntentAimsAndFiresTheWeapon() {   // F3-030, criterion 1
        int e = shooter(0f, 0f, 1);
        Weapon w = weapon(e);
        w.muzzleDistance = 0f;
        Intent in = world.add(e, new Intent());
        in.aimX = 1f;
        in.firing = true;
        frames(1);
        assertThat(w.firing).isTrue();
        assertThat(w.shots).isEqualTo(1);
        assertThat(angles(0f, 0f)).containsExactly(90f);
        in.firing = false;
        frames(20);
        assertThat(w.firing).isFalse();
        assertThat(w.shots).isEqualTo(1);
    }
}
