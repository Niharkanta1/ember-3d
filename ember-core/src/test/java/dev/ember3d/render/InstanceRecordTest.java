package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

/** Packing the 16-byte records of ground cover (F3-080). */
class InstanceRecordTest {

    @Test
    void aRecordComesBackWithinItsPackedSteps() {
        ByteBuffer b = new ModelInstances().records(3);
        InstanceRecord.put(b, 2, -12.345f, 3.21f, 250.004f, 1.25f, 90f, 5, 0.8f);

        assertThat(InstanceRecord.x(b, 2)).isCloseTo(-12.345f, within(0.0051f));
        assertThat(InstanceRecord.y(b, 2)).isCloseTo(3.21f, within(0.0006f));
        assertThat(InstanceRecord.z(b, 2)).isCloseTo(250f, within(0.006f));
        assertThat(InstanceRecord.size(b, 2)).isCloseTo(1.25f, within(0.5f / 255f));
        assertThat(InstanceRecord.turnDegrees(b, 2)).isEqualTo(90f);
        assertThat(InstanceRecord.tint(b, 2)).isEqualTo(5);
        assertThat(InstanceRecord.sway(b, 2)).isCloseTo(0.8f, within(0.5f / 255f));
        float[] root = new float[3];
        assertThat(InstanceRecord.root(b, 2, root)).as("no root colour yet").isFalse();
        InstanceRecord.putRoot(b, 2, 0.2f, 0.5f, 1.4f);
        assertThat(InstanceRecord.root(b, 2, root)).isTrue();
        assertThat(root).containsExactly(new float[] {51 / 255f, 128 / 255f, 1f}, within(1e-6f));
        assertThat(InstanceRecord.x(b, 0)).as("the other records untouched").isZero();
    }

    @Test
    void sizesAndSwaysAreClampedAndTurnsWrap() {
        ByteBuffer b = new ModelInstances().records(1);
        InstanceRecord.put(b, 0, 0f, 0f, 0f, 9f, 360f + 45f, 0, -1f);

        assertThat(InstanceRecord.size(b, 0)).isEqualTo(1.5f);
        assertThat(InstanceRecord.sway(b, 0)).isZero();
        assertThat(InstanceRecord.turnDegrees(b, 0)).isEqualTo(45f);
    }

    @Test
    void aCopyOutOfRangeOrABadTintIsRefused() {
        ByteBuffer b = new ModelInstances().records(1);
        assertThatThrownBy(() -> InstanceRecord.put(b, 0, 328f, 0f, 0f, 1f, 0f, 0, 1f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("327.67 m across");
        assertThatThrownBy(() -> InstanceRecord.put(b, 0, 0f, -33f, 0f, 1f, 0f, 0, 1f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("32.767 m up or down");
        assertThatThrownBy(() -> InstanceRecord.put(b, 0, Float.NaN, 0f, 0f, 1f, 0f, 0, 1f))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> InstanceRecord.put(b, 0, 0f, 0f, 0f, 1f, 0f, 8, 1f))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("A tint is 0 to 7 (was 8)");
    }
}
