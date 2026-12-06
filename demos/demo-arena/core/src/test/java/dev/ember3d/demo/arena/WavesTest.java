package dev.ember3d.demo.arena;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The wave rules (F3-033): sizes, groups at the gates, the cap and the pause. */
class WavesTest {

    static final float DT = 1f / 60f;

    /** One spawn: when, what, where. */
    record Spawned(float time, int archetype, int gate, int slot) {
    }

    final Waves waves = new Waves(4);
    final List<Spawned> spawned = new ArrayList<>();
    float clock;
    int alive;

    void run(float seconds) {
        for (int i = Math.round(seconds / DT); i > 0; i--) {
            clock += DT;
            waves.update(DT, alive, (archetype, gate, slot) -> {
                spawned.add(new Spawned(clock, archetype, gate, slot));
                alive++;
            });
        }
    }

    @Test
    void waveSizesFollowTheRule() {
        assertThat(new int[] {Waves.chasers(1), Waves.shooters(1), Waves.spreaders(1)}).containsExactly(3, 0, 0);
        assertThat(new int[] {Waves.chasers(2), Waves.shooters(2), Waves.spreaders(2)}).containsExactly(4, 1, 0);
        assertThat(new int[] {Waves.chasers(3), Waves.shooters(3), Waves.spreaders(3)}).containsExactly(5, 1, 1);
        assertThat(new int[] {Waves.chasers(8), Waves.shooters(8), Waves.spreaders(8)}).containsExactly(10, 4, 3);
    }

    @Test
    void theFirstWaveComesAfterThreeSecondsAsOneGroupAtTheFirstGate() {
        run(2.9f);
        assertThat(spawned).isEmpty();
        assertThat(waves.wave()).isZero();

        run(0.2f);

        assertThat(waves.wave()).isEqualTo(1);
        assertThat(spawned).hasSize(3);
        assertThat(spawned).allSatisfy(s -> {
            assertThat(s.archetype()).isEqualTo(Waves.CHASER);
            assertThat(s.gate()).isZero();
            assertThat(s.time()).isCloseTo(3f, within(2 * DT));
        });
        assertThat(spawned.stream().map(Spawned::slot).toList()).containsExactly(0, 1, 2);
        assertThat(waves.left()).isEqualTo(3);
    }

    @Test
    void theNextWaveStartsThreeSecondsAfterTheLastEnemyDiesInGroupsAtTheNextGates() {
        run(3.1f);
        run(10f);
        assertThat(spawned).hasSize(3);   // nothing while the wave is alive
        assertThat(waves.untilNext()).isZero();

        alive = 0;   // the wave is cleared
        float cleared = clock;
        run(1f);
        assertThat(waves.untilNext()).isCloseTo(2f, within(2 * DT));
        run(3f);

        List<Spawned> wave2 = spawned.subList(3, spawned.size());
        assertThat(waves.wave()).isEqualTo(2);
        assertThat(wave2).hasSize(5);   // four chasers, one shooter
        assertThat(wave2.get(0).time() - cleared).isCloseTo(3f, within(3 * DT));
        assertThat(wave2.stream().map(Spawned::gate).toList()).containsExactly(1, 1, 1, 2, 2);
        assertThat(wave2.get(3).time() - wave2.get(0).time()).isCloseTo(Waves.GROUP_SECONDS, within(2 * DT));
        assertThat(wave2.stream().map(Spawned::archetype).toList())
                .containsExactly(Waves.CHASER, Waves.CHASER, Waves.CHASER, Waves.CHASER, Waves.SHOOTER);
    }

    @Test
    void neverMoreThanTwentyFourAlive() {
        run(3.1f);
        alive = 0;
        int most = 0;
        for (int wave = 2; wave <= 30; wave++) {
            run(8f);
            most = Math.max(most, alive);
            assertThat(alive).isLessThanOrEqualTo(Waves.MAX_ALIVE);
            if (waves.left() > alive) {
                alive = Math.max(0, alive - 5);   // some die; the rest come in as room frees up
                continue;
            }
            alive = 0;
        }
        assertThat(most).isEqualTo(Waves.MAX_ALIVE);
        assertThat(waves.wave()).isGreaterThan(10);
    }

    @Test
    void groupsShrinkToTheRoomLeftUnderTheCap() {
        Waves w = new Waves(4);
        List<Integer> slots = new ArrayList<>();
        while (w.wave() == 0 || slots.isEmpty()) {
            w.update(DT, 0, (a, g, s) -> slots.add(s));
        }
        slots.clear();
        // wave 1 is out; clear it, then report 23 alive while wave 2 spawns: one place left
        for (int i = 0; i < 4 * 60; i++) {
            w.update(DT, 0, (a, g, s) -> slots.add(s));
            if (!slots.isEmpty()) {
                break;
            }
        }
        assertThat(slots).hasSize(3);
        slots.clear();
        for (int i = 0; i < 60; i++) {
            w.update(DT, Waves.MAX_ALIVE - 1, (a, g, s) -> slots.add(s));
        }
        assertThat(slots).containsExactly(0);
        slots.clear();
        for (int i = 0; i < 60; i++) {
            w.update(DT, Waves.MAX_ALIVE, (a, g, s) -> slots.add(s));
        }
        assertThat(slots).isEmpty();
    }

    @Test
    void rejectsNoGates() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new Waves(0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
