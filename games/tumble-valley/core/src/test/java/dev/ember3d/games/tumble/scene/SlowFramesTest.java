package dev.ember3d.games.tumble.scene;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** F3-094's slowest frames: the five longest, each with its own counts, though its length is known a frame later. */
class SlowFramesTest {

    private final SlowFrames slow = new SlowFrames();

    /** One frame's counts, then the length of the frame before it. */
    private void frame(int enemies, float heap, float lengthOfTheOneBefore) {
        slow.current().enemies = enemies;
        slow.current().heapMb = heap;
        if (lengthOfTheOneBefore > 0f) {
            slow.ended(lengthOfTheOneBefore, lengthOfTheOneBefore - 1f);
        } else {
            slow.skip();
        }
    }

    @Test
    void aFramesLengthGoesWithItsOwnCounts() {
        frame(0, 100f, 0f);
        frame(24, 80f, 16f);   // the slow one: its length comes with the next
        slow.logicOfLast(50f);
        frame(23, 81f, 70f);
        frame(23, 82f, 17f);

        assertThat(slow.describe()).startsWith("at 0.0 s 70 ms (work 69.0: logic 50.0 with physics 0.0, drawing 19.0; "
                + "0 moving, 0 ragdolls, enemies 24 from 0; heap 100 -> 80 MB); at 0.0 s 17 ms")
                .contains("enemies 23 from 24");
    }

    @Test
    void theFiveLongestAreKeptLongestFirst() {
        frame(0, 0f, 0f);
        for (int i = 1; i <= 20; i++) {
            frame(i, 0f, 10f + i * 7 % 20);
        }
        String text = slow.describe();
        assertThat(text.split("; at ")).hasSize(SlowFrames.KEPT);
        assertThat(text).contains(" 29 ms ").contains(" 25 ms ").doesNotContain(" 24 ms ");
        assertThat(text.indexOf(" 29 ms ")).isLessThan(text.indexOf(" 25 ms "));
    }

    @Test
    void nothingMeasuredSaysSo() {
        assertThat(slow.describe()).isEqualTo("none");
    }
}
