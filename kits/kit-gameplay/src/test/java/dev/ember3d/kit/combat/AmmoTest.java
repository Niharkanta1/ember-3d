package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Magazines and recoil (F3-129, criterion 3). */
class AmmoTest extends CombatTestBase {

    private final int player = shooter(0f, 0f, 1);
    private final Weapon gun = weapon(player);
    private final Ammo ammo = world.add(player, new Ammo());
    private final List<Object> told = new ArrayList<>();

    AmmoTest() {
        gun.hitscan = true;
        gun.aimZ = 1f;
        gun.rate = 60f;
        events.onGlobal(Reloading.class, told::add);
        events.onGlobal(Reloaded.class, told::add);
        events.onGlobal(MagazineEmpty.class, told::add);
    }

    @Test
    void thirtyShotsEmptyItAndItReloadsInItsTime() {
        ammo.reserve = 40;
        gun.firing = true;
        frames(30);
        assertThat(gun.shots).isEqualTo(30);
        assertThat(ammo.loaded).isZero();
        frames(2);   // pulls on nothing, then begins
        assertThat(told).containsExactly(new MagazineEmpty(player), new Reloading(player, 1.8f));
        frames(100);
        assertThat(gun.shots).as("none while it reloads").isEqualTo(30);
        frames(10);
        assertThat(gun.shots).isGreaterThan(30);
        assertThat(told).contains(new Reloaded(player, 30));
        assertThat(ammo.reserve).isEqualTo(10);
        gun.firing = false;
        frames(2);
        int all = ammo.loaded + ammo.reserve + gun.shots;
        assertThat(all).as("no rounds from nowhere").isEqualTo(70);
    }

    @Test
    void takingItBackStopsIt() {
        ammo.loaded = 5;
        ammo.reload = true;
        frames(60);
        assertThat(ammo.reloadLeft).isCloseTo(0.8f, within(0.05f));
        ammo.reload = false;
        frames(120);
        assertThat(ammo.loaded).isEqualTo(5);
        assertThat(ammo.reserve).isEqualTo(90);
        assertThat(ammo.reloadLeft).isZero();
    }

    @Test
    void oneByOneAndAShotStopsIt() {
        ammo.magazine = 6;
        ammo.loaded = 0;
        ammo.singly = true;
        ammo.reloadSeconds = 0.5f;
        ammo.reload = true;
        frames(65);
        assertThat(ammo.loaded).isEqualTo(2);
        gun.firing = true;
        frames(1);
        gun.firing = false;
        frames(90);
        assertThat(ammo.loaded).isEqualTo(1);
        assertThat(ammo.reserve).isEqualTo(88);
    }

    @Test
    void withNothingLeftItStaysEmptyAndSaysSoOncePerPull() {
        ammo.loaded = 0;
        ammo.reserve = 0;
        gun.firing = true;
        frames(60);
        assertThat(told).containsExactly(new MagazineEmpty(player));
        gun.firing = false;
        frames(1);
        gun.firing = true;
        frames(5);
        assertThat(told).hasSize(2);
        assertThat(gun.shots).isZero();
    }

    @Test
    void aFullMagazineDoesNotReload() {
        ammo.reload = true;
        frames(2);
        assertThat(ammo.reload).isFalse();
        assertThat(told).isEmpty();
    }

    @Test
    void recoilWidensTheSpreadAndItFallsAgain() {
        Recoil recoil = world.add(player, new Recoil());
        List<Recoiled> kicks = new ArrayList<>();
        events.onGlobal(Recoiled.class, kicks::add);
        gun.firing = true;
        gun.rate = 1000f;
        frames(29);
        gun.firing = false;
        assertThat(kicks).hasSize(29);
        assertThat(kicks.get(0).up()).isEqualTo(0.6f);
        assertThat(kicks).allSatisfy(k -> assertThat(Math.abs(k.right())).isLessThanOrEqualTo(0.25f));
        assertThat(recoil.spread).isBetween(3.5f, 4f);
        frames(60);
        assertThat(recoil.spread).isZero();
        recoil.aimed = true;
        gun.firing = true;
        frames(1);
        assertThat(kicks.get(29).up()).isCloseTo(0.3f, within(1e-4f));
    }
}
