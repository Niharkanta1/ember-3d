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
        mostlyFalls(23f, 13.5f);
    }

    @Test
    void whoStandsInTheOpenOfTheHallFalls() throws InterruptedException {
        mostlyFalls(24f, 40f);
    }

    /**
     * Four of up to seven fights: by luck of the shots the player beats the nearest squad about once in twenty, and is
     * well again by the end, as the other squad stays at its post.
     */
    private void mostlyFalls(float x, float z) throws InterruptedException {
        int fallen = 0;
        int standing = 0;
        while (fallen < 4) {
            begin();
            place(x, 0.05f, z);
            Pilot pilot = new Pilot(play, false);
            pilot.begin();
            float seconds = finish(pilot, 40f);
            System.out.println("F3-131: in the open: " + seconds + " s, " + now());
            if (play.lost) {
                fallen++;
            } else {
                standing++;
            }
            assertThat(standing).as("fights the player outlived, against " + fallen + " lost; the last: " + now())
                    .isLessThan(4);
            close();
        }
    }
}
