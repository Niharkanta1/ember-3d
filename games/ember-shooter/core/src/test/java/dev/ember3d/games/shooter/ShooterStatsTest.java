package dev.ember3d.games.shooter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.stats.Modifier;
import dev.ember3d.kit.stats.Stats;
import org.junit.jupiter.api.Test;

/** The player's attributes (F3-045): each binding drives its field; max health heals the new hearts. */
class ShooterStatsTest {

    @Test
    void everyAttributeDrivesThePlayersField() {
        HeadlessRun run = new HeadlessRun(3, null);
        Stats s = run.stats();
        run.frame();
        Weapon w = run.world.get(run.player, Weapon.class);
        CharacterMotor m = run.world.get(run.player, CharacterMotor.class);
        assertThat(s.base(ShooterStats.WEAPON_RATE)).as("from the prefab").isEqualTo(6f);
        assertThat(s.base(ShooterStats.MOVE_SPEED)).isEqualTo(6f);

        s.add(Modifier.multiply(ShooterStats.WEAPON_RATE, 0.2f, "quick-hands"));
        s.add(Modifier.add(ShooterStats.WEAPON_DAMAGE, 1f, "heavy-rounds"));
        s.add(Modifier.multiply(ShooterStats.WEAPON_RANGE, 0.25f, "long-barrel"));
        s.add(Modifier.add(ShooterStats.WEAPON_PIERCE, 1f, "piercing"));
        s.add(Modifier.add(ShooterStats.WEAPON_COUNT, 1f, "twin-shot"));
        s.add(Modifier.add(ShooterStats.WEAPON_ARC, 8f, "twin-shot"));
        s.add(Modifier.multiply(ShooterStats.MOVE_SPEED, 0.1f, "fleet-foot"));
        s.add(Modifier.multiply(ShooterStats.DODGE_COOLDOWN, -0.25f, "quick-dodge"));
        run.frame();
        assertThat(w.rate).isCloseTo(7.2f, within(1e-4f));
        assertThat(w.damage).isEqualTo(2);
        assertThat(w.range).isCloseTo(22.5f, within(1e-4f));
        assertThat(w.pierce).isEqualTo(1);
        assertThat(w.count).isEqualTo(2);
        assertThat(w.arc).isEqualTo(8f);
        assertThat(m.speed).isCloseTo(6.6f, within(1e-4f));
        assertThat(m.dodgeCooldown).isCloseTo(0.45f, within(1e-4f));
    }

    @Test
    void moreMaxHealthComesFullAndLessCapsIt() {
        HeadlessRun run = new HeadlessRun(3, null);
        run.frame();
        Health h = run.world.get(run.player, Health.class);
        h.current = 4;
        run.stats().add(Modifier.add(ShooterStats.HEALTH_MAX, 2f, "vitality"));
        run.frame();
        assertThat(h.max).isEqualTo(8);
        assertThat(h.current).as("4 of 6, plus the two new hearts").isEqualTo(6);
        run.stats().remove("vitality");
        run.frame();
        assertThat(h.max).isEqualTo(6);
        assertThat(h.current).isEqualTo(6);
    }

    @Test
    void anotherWeaponKeepsTheUpgradesOnItsOwnValues() {
        HeadlessRun run = new HeadlessRun(3, null);
        Stats s = run.stats();
        s.add(Modifier.multiply(ShooterStats.WEAPON_RATE, 0.2f, "quick-hands"));
        run.frame();
        Weapon w = run.world.get(run.player, Weapon.class);
        w.rate = 11f;   // the rifle's rate (F3-048 sets every weapon field)
        for (String a : ShooterStats.WEAPON) {
            s.rebase(a);
        }
        run.frame();
        assertThat(w.rate).isCloseTo(13.2f, within(1e-4f));
    }
}
