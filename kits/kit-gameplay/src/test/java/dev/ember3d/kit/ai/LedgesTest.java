package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** Edges in the ground ahead (F3-085). */
class LedgesTest {

    private static final float FAR = 5f;

    private static float ahead(GroundProbe ground, float reach) {
        return new Ledges(ground).ahead(0f, 0f, 1f, 0f, reach);
    }

    @Test
    void itMeasuresStepsAndSteepSlopesWhole() {
        assertThat(ahead((x, z) -> x > 1f ? 1f : 0f, FAR)).isEqualTo(1f);
        assertThat(ahead((x, z) -> x > 1f ? -3f : 0f, FAR)).isEqualTo(-3f);
        assertThat(ahead((x, z) -> x < 1f ? 0f : Math.max(-3f, (1f - x) * 2f), FAR)).isCloseTo(-3f, within(1e-4f));
        assertThat(ahead((x, z) -> x > 1f ? 1f : 0f, 0.75f)).as("too far away").isZero();
    }

    @Test
    void slopesThatCanBeWalkedAreNone() {
        assertThat(ahead((x, z) -> x, FAR)).isZero();
        assertThat(ahead((x, z) -> -x * 1.15f, FAR)).isZero();
    }

    @Test
    void unknownGroundIsAnEndlessDropAndAnEndlessSlopeEnds() {
        assertThat(ahead((x, z) -> x > 1f ? Float.NaN : 0f, FAR)).isEqualTo(Float.NEGATIVE_INFINITY);
        assertThat(ahead((x, z) -> x > 1f ? Float.NaN : 0f, 0.5f)).isZero();
        assertThat(ahead((x, z) -> -x * 3f, FAR)).isLessThan(-50f);
    }

    @Test
    void aWayIsClearIfEveryEdgeOnItIsLow() {
        Ledges steps = new Ledges((x, z) -> x < 1f ? 0f : x < 2f ? 1f : x < 3f ? 2f : 0f);
        assertThat(steps.clear(0f, 0f, 1f, 0f, 4f, 2f, 1f)).isTrue();
        assertThat(steps.clear(0f, 0f, 1f, 0f, 4f, 1.5f, 1f)).as("the drop at 3 m").isFalse();
        assertThat(steps.clear(0f, 0f, 1f, 0f, 4f, 2f, 0.5f)).as("the step at 1 m").isFalse();
        assertThat(steps.clear(0f, 0f, 1f, 0f, 2.5f, 1.5f, 1f)).as("the drop is behind the end").isTrue();
    }
}
