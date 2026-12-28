package dev.ember3d.testing;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GarbageTest {

    private Object kept;
    private int calls;

    @Test
    void workThatAllocatesIsSeenInEveryBatch() {
        assertThat(Garbage.fewest(4, 1_000, () -> kept = new byte[16])).isGreaterThanOrEqualTo(16_000L);
        assertThat(kept).isNotNull();
    }

    @Test
    void whatIsMadeOnceIsNotCounted() {
        assertThat(Garbage.fewest(4, 100, () -> {
            if (calls++ == 150) {
                kept = new byte[1_000];
            }
        })).isZero();
        assertThat(calls).isEqualTo(400);
    }
}
