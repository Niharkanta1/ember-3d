package dev.ember3d.kit.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * Computer players against each other (F3-150, criteria 2 and 3). A short series with each build; the long one with the
 * environment variable {@code EMBER_LONG_SERIES} set to 1, after changes to the commander.
 */
class MatchSeriesTest {

    private static final boolean LONG = "1".equals(System.getenv("EMBER_LONG_SERIES"));

    @Test
    void matchesOfEqualsEnd() {
        int matches = LONG ? 20 : 4;
        int ended = 0;
        int first = 0;
        for (int seed = 1; seed <= matches; seed++) {
            MatchWorld m = new MatchWorld(seed, 2, 0.5f, 0.5f);
            int won = m.play(25f);
            System.out.println("equal " + seed + ": " + won + " after " + m.minutes() + " | " + m.players[1] + " | "
                    + m.players[2]);
            ended += won > 0 ? 1 : 0;
            first += won == 1 ? 1 : 0;
        }
        System.out.println("equals: " + ended + " of " + matches + " ended, the first won " + first);
        assertThat(ended).isGreaterThanOrEqualTo(LONG ? 18 : 3);
    }

    @Test
    void theBetterOneWins() {
        int matches = LONG ? 20 : 4;
        int won = 0;
        for (int seed = 1; seed <= matches; seed++) {
            int good = 1 + seed % 2;   // sides change
            MatchWorld m = new MatchWorld(100 + seed, 2, good == 1 ? 1f : 0f, good == 2 ? 1f : 0f);
            int winner = m.play(40f);
            System.out.println("better " + seed + ": " + (winner == good) + " after " + m.minutes() + " | "
                    + m.players[good] + " | " + m.players[3 - good]);
            won += winner == good ? 1 : 0;
        }
        System.out.println("better: " + won + " of " + matches);
        assertThat(won).isGreaterThanOrEqualTo(LONG ? 18 : 3);
    }
}
