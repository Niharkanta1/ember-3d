package dev.ember3d.demo.coop;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.kit.common.Downed;
import dev.ember3d.kit.common.Health;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Scripted people play the whole game (F3-182, criterion 1 and 3): asked for an end, not for luck. */
class CoopRunTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4})
    void soManyPeoplePlayItToAnEnd(int people) {
        CoopWorld w = new CoopWorld(people, true, 1L);
        int[] downs = {0};
        w.events.onGlobal(dev.ember3d.kit.common.WentDown.class, e -> downs[0]++);
        CoopGame.State end = w.play(25f);
        System.out.printf("%d people: %s after %.0f s, wave %d, %d beaten, most %d, %d helped up of %d%n", people, end,
                w.game.seconds, w.game.waves.wave(), w.game.kills, w.game.most, w.game.helpedUp, downs[0]);
        assertThat(end).isNotEqualTo(CoopGame.State.PLAYING);
        assertThat(w.game.kills).isGreaterThan(20);
        assertThat(w.game.most).isLessThanOrEqualTo(CoopWaves.MOST_ALIVE);
    }

    @Test
    void withNobodyHelpingItCanBeLost() {
        boolean lost = false;
        for (long seed = 1L; seed <= 6L && !lost; seed++) {
            CoopWorld w = new CoopWorld(2, false, seed);
            for (int hero = 0; hero < 2; hero++) {   // tired people, so that it does not take the whole game
                w.world.get(w.game.heroes[hero], Health.class).max = 2;
            }
            lost = w.play(25f) == CoopGame.State.LOST;
            assertThat(w.game.helpedUp).isZero();
        }
        assertThat(lost).isTrue();
    }

    @Test
    void whoComesDuringAWaveWaitsForTheNextAndWhoLeavesIsGone() {
        CoopWorld w = new CoopWorld(2, true, 3L);
        while (!w.game.waves.on()) {
            w.frame();
        }
        w.game.join(2);
        assertThat(w.game.isIn(2)).isFalse();
        assertThat(w.game.isWaiting(2)).isTrue();
        for (int i = 0; i < 300; i++) {
            w.frame();
        }
        int gone = w.game.heroes[0];
        w.game.leave(0);
        for (int i = 0; i < 300; i++) {
            w.frame();
        }
        assertThat(w.world.isAlive(gone)).isFalse();
        assertThat(w.game.state()).isEqualTo(CoopGame.State.PLAYING);
        w.game.leave(2);
        assertThat(w.game.people()).isEqualTo(1);
        w.game.leave(1);
        for (int i = 0; i < 60; i++) {
            w.frame();
        }
        assertThat(w.game.state()).as("nobody is there: it waits").isEqualTo(CoopGame.State.PLAYING);
        w.game.join(0);
        w.play(25f);
        assertThat(w.game.state()).isNotEqualTo(CoopGame.State.PLAYING);
    }

    @Test
    void whoCouldNotBeHelpedStandsUpWithTheNextWave() {
        CoopWorld w = new CoopWorld(2, false, 5L);
        int hero = w.game.heroes[0];
        w.game.health.kill(hero, dev.ember3d.ecs.World.NONE);
        w.frame();
        w.frame();
        assertThat(w.world.get(hero, Downed.class).down).isTrue();
        while (!w.game.waves.on()) {
            w.frame();
        }
        assertThat(w.game.stands(0)).isTrue();
        assertThat(w.world.get(hero, Health.class).current).isEqualTo(4);
    }

    @Test
    void morePeopleMeetMoreEnemies() {
        com.badlogic.gdx.utils.JsonValue data = new com.badlogic.gdx.utils.JsonReader().parse(
                "{factors: [1, 1.6, 2.2, 2.8], mostAlive: 10, "
                        + "groupSeconds: 1, waves: [{chasers: 10, shooters: 5, spreaders: 0}]}");
        int[] expected = {15, 24, 33, 42};
        for (int people = 1; people <= 4; people++) {
            CoopWaves waves = new CoopWaves(data, 3);
            int[] spawned = {0};
            while (!waves.update(0.1f, 0, people, (kind, gate, slot) -> spawned[0]++)) {
                assertThat(waves.over()).isFalse();
            }
            while (waves.on()) {
                waves.update(0.1f, 0, people, (kind, gate, slot) -> spawned[0]++);
            }
            assertThat(spawned[0]).isEqualTo(expected[people - 1]);
            assertThat(waves.over()).isTrue();
        }
    }
}
