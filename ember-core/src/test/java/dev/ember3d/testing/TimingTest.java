package dev.ember3d.testing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TimingTest {

    private int calls;

    @Test
    void theBestBatchCountsAndTheFirstIsForWarmingUp() {
        double ms = Timing.best(3, 2, () -> {
            calls++;
            if (calls != 5 && calls != 6) {   // all but the second batch that counts are slow
                sleep(30);
            }
        });
        assertThat(calls).isEqualTo(8);
        assertThat(ms).isLessThan(15.0);
    }

    @Test
    void oneCallIsGivenInMilliseconds() {
        assertThat(Timing.best(1, 2, () -> sleep(20))).isBetween(15.0, 2_000.0);
    }

    @Test
    void nothingToMeasureIsAMistake() {
        assertThatThrownBy(() -> Timing.best(0, 5, () -> { })).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Timing needs a batch and a call at least, not 0 batches of 5");
        assertThatThrownBy(() -> Timing.best(5, 0, () -> { })).isInstanceOf(IllegalArgumentException.class);
    }

    private static void sleep(int millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
