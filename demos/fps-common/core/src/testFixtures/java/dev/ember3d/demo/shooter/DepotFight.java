package dev.ember3d.demo.shooter;

import dev.ember3d.data.ComponentSetup;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The squads against a player who uses cover, and one who does not (F3-131, criterion 2). */
public abstract class DepotFight extends PlayedLevel {

    public DepotFight(ComponentSetup components) throws Exception {
        super(components, "map.depot");
    }

    /** It wins about two of three; no two fights are the same, so it may try eight times. */
    @Test
    void whoUsesCoverBeatsBothSquadsAndGetsOut() throws InterruptedException {
        for (int attempt = 1; attempt <= 8; attempt++) {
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
        assertThat(play.won).as("won one of eight").isTrue();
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
     * Four of up to seven fights: by luck of the shots the player beats the nearest squad about once in thirty, and is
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
