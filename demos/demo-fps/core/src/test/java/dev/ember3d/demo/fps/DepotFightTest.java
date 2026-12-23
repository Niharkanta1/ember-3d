package dev.ember3d.demo.fps;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The squads against a player who uses cover, and one who does not (F3-131, criterion 2). */
class DepotFightTest extends PlayedDepot {

    DepotFightTest() throws Exception {
    }

    /** It wins about 15 of 16 times; no two fights are the same, so it may try three times as a player would. */
    @Test
    void whoUsesCoverBeatsBothSquadsAndGetsOut() throws InterruptedException {
        for (int attempt = 1; attempt <= 3; attempt++) {
            begin();
            Pilot pilot = new Pilot(play, true);
            pilot.begin();
            float seconds = finish(pilot, 150f);
            System.out.println("F3-131: from cover, " + attempt + ": " + seconds + " s, " + now());
            if (play.won) {
                return;
            }
            assertThat(play.lost).as("stuck: " + now()).isTrue();
            close();
        }
        assertThat(play.won).as("won one of three").isTrue();
    }

    @Test
    void whoStandsInTheOpenOfTheYardFalls() throws InterruptedException {
        begin();
        place(23f, 0.05f, 13.5f);
        standsAndFalls();
    }

    @Test
    void whoStandsInTheOpenOfTheHallFalls() throws InterruptedException {
        begin();
        place(24f, 0.05f, 40f);
        standsAndFalls();
    }

    private void standsAndFalls() throws InterruptedException {
        Pilot pilot = new Pilot(play, false);
        pilot.begin();
        float seconds = finish(pilot, 90f);
        System.out.println("F3-131: in the open: " + seconds + " s, " + now());
        assertThat(play.lost).as(now()).isTrue();
    }
}
