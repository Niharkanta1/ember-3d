package dev.ember3d.render;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.render.internal.RenderAccess;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;

/** The ground cover component without GL (F3-080): its buffer, bounds and dirty flag. */
class ModelInstancesTest {

    @Test
    void theBufferIsKeptWhileLargeEnoughAndGrowsKeepingItsRecords() {
        ModelInstances m = new ModelInstances();
        ByteBuffer first = m.records(100);
        InstanceRecord.put(first, 99, 1f, 2f, 3f, 1f, 0f, 1, 0.5f);

        assertThat(m.capacity()).isEqualTo(128);
        assertThat(m.records(20)).as("shrinking keeps the buffer").isSameAs(first);
        assertThat(m.records(128)).as("up to its capacity too").isSameAs(first);
        ByteBuffer grown = m.records(129);
        assertThat(grown).isNotSameAs(first);
        assertThat(m.capacity()).isEqualTo(256);
        assertThat(InstanceRecord.x(grown, 99)).as("records written before are kept").isEqualTo(1f);
        assertThat(m.count()).isEqualTo(129);
        assertThat(grown.limit()).isEqualTo(129 * ModelInstances.RECORD_BYTES);
    }

    @Test
    void growingOneRecordAtATimeKeepsEveryRecord() {
        ModelInstances m = new ModelInstances();
        for (int i = 0; i < 300; i++) {
            InstanceRecord.put(m.records(i + 1), i, i * 0.5f, 0f, 0f, 1f, 0f, i % 8, 1f);
        }
        ByteBuffer b = m.records(300);
        for (int i = 0; i < 300; i++) {
            assertThat(InstanceRecord.x(b, i)).isEqualTo(i * 0.5f);
            assertThat(InstanceRecord.tint(b, i)).isEqualTo(i % 8);
        }
    }

    @Test
    void changedIsTheOnlyWayToUploadAndTheRendererSeesTheWrittenRecordsOnly() {
        ModelInstances m = new ModelInstances();
        ByteBuffer b = m.records(5);
        b.position(3);   // the writer's position does not matter
        int before = m.version();
        assertThat(m.version()).isEqualTo(before);
        m.changed();

        assertThat(m.version()).isEqualTo(before + 1);
        ByteBuffer seen = RenderAccess.hooks().records(m);
        assertThat(seen.position()).isZero();
        assertThat(seen.limit()).isEqualTo(5 * ModelInstances.RECORD_BYTES);
        assertThat(seen.isDirect()).as("uploaded without a copy into the heap").isTrue();
    }

    @Test
    void boundsAreTheWritersAndANegativeCountIsRefused() {
        ModelInstances m = new ModelInstances();
        assertThat(m.bounds.isValid()).as("empty until set").isFalse();
        m.bounds.ext(0f, 0f, 0f).ext(4f, 1f, 2f);
        assertThat(m.bounds.getCenter(new Vector3())).isEqualTo(new Vector3(2f, 0.5f, 1f));
        assertThatThrownBy(() -> m.records(-1)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("A record count cannot be negative (was -1)");
    }
}
