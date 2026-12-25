package dev.ember3d.kit.combat;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.math.RandomXS128;
import com.badlogic.gdx.utils.ObjectMap;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reloading in steps that can be broken off, and parts that change the numbers (F3-163, criterion 4). */
class ReloadStepsTest extends CombatTestBase {

    private final int player = shooter(0f, 0f, 1);
    private final Weapon gun = weapon(player);
    private final Ammo ammo = world.add(player, new Ammo());
    private final ReloadSteps steps = world.add(player, new ReloadSteps());
    private final List<ReloadSteps.Step> told = new ArrayList<>();

    ReloadStepsTest() {
        gun.hitscan = true;
        gun.aimZ = 1f;
        gun.rate = 60f;
        events.onGlobal(ReloadStep.class, e -> told.add(e.step()));
    }

    private int rounds() {
        return ammo.loaded + ammo.reserve + gun.shots;
    }

    @Test
    void aRoundInTheBarrelStaysAndTheBoltIsNotPulled() {
        ammo.loaded = 12;
        ammo.reload = true;
        frames(1);
        assertThat(ammo.reloadLeft).isBetween(1.5f, 1.6f);
        frames(120);
        assertThat(told).containsExactly(ReloadSteps.Step.OUT, ReloadSteps.Step.IN);
        assertThat(ammo.loaded).isEqualTo(31);
        assertThat(ammo.reserve).isEqualTo(71);
        assertThat(ammo.reload).isFalse();
        assertThat(ammo.reloadLeft).isZero();
    }

    @Test
    void anEmptyOneNeedsTheBolt() {
        gun.firing = true;
        frames(30);
        assertThat(ammo.loaded).isZero();
        frames(2);
        frames(100);
        assertThat(told).containsExactly(ReloadSteps.Step.OUT, ReloadSteps.Step.IN, ReloadSteps.Step.BOLT);
        assertThat(gun.shots).as("not before the bolt is pulled").isEqualTo(30);
        frames(40);
        assertThat(gun.shots).isGreaterThan(30);
        assertThat(rounds()).isEqualTo(120);
    }

    @Test
    void brokenOffItGoesOnWithTheNewMagazine() {
        ammo.loaded = 12;
        ammo.reload = true;
        frames(50);   // the old one is out
        assertThat(steps.open).isTrue();
        assertThat(ammo.loaded).isEqualTo(1);
        ammo.reload = false;
        frames(60);
        assertThat(ammo.loaded).isEqualTo(1);
        assertThat(ammo.reserve).isEqualTo(101);
        gun.firing = true;
        frames(2);
        gun.firing = false;
        assertThat(gun.shots).as("the round in the barrel").isEqualTo(1);
        ammo.reload = false;
        frames(1);
        told.clear();
        ammo.reload = true;
        frames(120);
        assertThat(told).containsExactly(ReloadSteps.Step.IN, ReloadSteps.Step.BOLT);
        assertThat(ammo.loaded).isEqualTo(30);
        assertThat(rounds()).isEqualTo(102 + 0);
    }

    @Test
    void noRoundIsLostOrMadeWhateverOneDoes() {
        RandomXS128 random = new RandomXS128(163);
        ammo.reserve = 300;
        for (int i = 0; i < 4000; i++) {
            if (random.nextInt(25) == 0) {
                ammo.reload = !ammo.reload;
            }
            if (random.nextInt(10) == 0) {
                gun.firing = !gun.firing;
            }
            frames(1);
            assertThat(rounds()).as("frame " + i).isEqualTo(330);
            assertThat(ammo.loaded).isBetween(0, 31);
            assertThat(ammo.reserve).isNotNegative();
        }
        assertThat(gun.shots).isGreaterThan(100);
        gun.firing = false;
        ammo.reload = false;
        while (ammo.reserve + ammo.loaded > 0) {   // to the last round
            gun.firing = !gun.firing;
            frames(5);
        }
        assertThat(gun.shots).isEqualTo(330);
    }

    @Test
    void partsChangeTheNumbersAndComeOffAgain() {
        gun.spread = 1f;
        Recoil recoil = world.add(player, new Recoil());
        WeaponParts parts = new WeaponParts(gun, ammo, recoil);
        ObjectMap<String, WeaponPart> catalog = new ObjectMap<>();
        WeaponPart large = new WeaponPart("large");
        large.magazine = 45;
        large.reloadSeconds = 1.2f;
        WeaponPart quiet = new WeaponPart("quiet");
        quiet.loudness = 0.3f;
        quiet.recoil = 0.8f;
        catalog.put(large.name, large);
        catalog.put(quiet.name, quiet);
        float loud = gun.loudness;
        parts.fit("magazine", "large");
        parts.fit("barrel", "quiet");
        parts.apply(catalog);
        parts.apply(catalog);   // no second time
        assertThat(ammo.magazine).isEqualTo(45);
        assertThat(gun.loudness).isEqualTo(loud * 0.3f);
        assertThat(recoil.up).isEqualTo(0.6f * 0.8f);
        assertThat(parts.at("barrel")).isEqualTo("quiet");
        ammo.loaded = 40;
        ammo.reserve = 10;
        parts.fit("magazine", null);
        parts.fit("barrel", null);
        parts.apply(catalog);
        assertThat(ammo.magazine).isEqualTo(30);
        assertThat(ammo.loaded).isEqualTo(30);
        assertThat(ammo.reserve).isEqualTo(20);
        assertThat(gun.loudness).isEqualTo(loud);
        parts.fit("sight", "none such");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> parts.apply(catalog))
                .hasMessageContaining("none such").hasMessageContaining("quiet");
    }
}
