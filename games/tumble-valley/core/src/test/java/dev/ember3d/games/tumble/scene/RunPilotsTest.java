package dev.ember3d.games.tumble.scene;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import dev.ember3d.games.tumble.enemy.HeadlessFight;
import dev.ember3d.kit.common.Health;
import org.junit.jupiter.api.Test;

/** F3-094's pilots on a headless valley: each run reaches its end, and counts only its own part. */
class RunPilotsTest {

    private static final long SEED = 7L;
    /** Frames a run may take here at most. */
    private static final int MOST_FRAMES = 60 * 300;

    private static int run(HeadlessSalvager s, RunPilot pilot) {
        int measured = 0;
        for (int i = 0; i < MOST_FRAMES; i++) {
            s.f.step();
            boolean ended = pilot.update(HeadlessFight.STEP);
            if (pilot.measuring()) {
                measured++;
            }
            if (ended) {
                return measured;
            }
        }
        throw new AssertionError("the run did not end: " + pilot.outcome());
    }

    @Test
    void theFightsBringTheEnemyLimitAndEnd() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            int[] most = {0};
            FightPilot pilot = new FightPilot(s.f.h.world, s.f.valley, s.f.enemies, s.arsenal(), s.f.player, 0f);
            int measured = 0;
            for (int i = 0; i < MOST_FRAMES; i++) {
                s.f.step();
                boolean ended = pilot.update(HeadlessFight.STEP);
                most[0] = Math.max(most[0], s.f.enemies.fights().alive());
                measured += pilot.measuring() ? 1 : 0;
                if (ended) {
                    break;
                }
            }
            System.out.println(pilot.outcome() + "; at most " + most[0] + " alive, " + measured + " frames counted");
            assertThat(pilot.outcome()).startsWith("3 fights");
            assertThat(most[0]).as("the enemy limit at once").isGreaterThanOrEqualTo(20).isLessThanOrEqualTo(24);
            assertThat(s.arsenal().thrown()).as("grenades in the fights").isPositive();
            Health h = s.f.health(s.f.player);
            assertThat(h.dead).isFalse();
            assertThat(measured).isPositive();
        }
    }

    @Test
    void theBossRunBeatsTheForeman() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            BossPilot pilot = new BossPilot(s.f.h.world, s.f.boss, s.arsenal(), s.f.player);
            int measured = run(s, pilot);
            System.out.println(pilot.outcome() + ", " + measured + " frames counted");
            assertThat(pilot.outcome()).contains("the Foreman beaten");
            assertThat(s.f.boss.racks().released()).isPositive();
        }
    }

    @Test
    void standingStillIsBehindATreeInTheForest() throws Exception {
        try (HeadlessSalvager s = new HeadlessSalvager(SEED)) {
            PerspectiveCamera camera = new PerspectiveCamera(60f, 16f, 9f);
            camera.position.set(0f, 30f, 0f);
            StillPilot pilot = new StillPilot(s.f.h.world, s.f.valley, camera, s.f.player, 0.1f);
            int measured = run(s, pilot);
            System.out.println(pilot.outcome() + ", " + measured + " frames counted");
            assertThat(measured).as("six seconds standing").isBetween(355, 365);
            assertThat(s.f.valley.currentArea().theme().id()).isEqualTo(StillPilot.FOREST);
        }
    }
}
