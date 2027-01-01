package dev.ember3d.demo.levels;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** A level of greybox shapes alone (F3-170): through a door, up the stairs, onto the goal. */
class GreyboxWaysTest extends PlayedLevel {

    GreyboxWaysTest() throws Exception {
        begin("map.greybox", null);
    }

    @Test
    void itIsPlayedToTheGoalUpstairs() throws InterruptedException {
        finish("the greybox", 60f);
        assertThat(play.at(play.player).y).isBetween(2.9f, 3.2f);
    }

    @Test
    void theGuardWalksItsRound() {
        place(0f, 0.05f, 9f);
        float west = Float.MAX_VALUE;
        float east = -Float.MAX_VALUE;
        for (int i = 0; i < 30 * 60; i++) {
            step();
            west = Math.min(west, play.at(play.guards.get(0)).x);
            east = Math.max(east, play.at(play.guards.get(0)).x);
        }
        assertThat(west).isLessThan(-1f);
        assertThat(east).isGreaterThan(5f);
    }
}
