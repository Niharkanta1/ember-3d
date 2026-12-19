package dev.ember3d.render;

import com.badlogic.gdx.math.collision.BoundingBox;
import dev.ember3d.core.PublicApi;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Many copies of one model drawn without an entity each (F3-080): ground cover such as grass. Each copy is a record of
 * {@value #RECORD_BYTES} bytes ({@link InstanceRecord}) relative to the entity's position: where it stands, its size,
 * turn, tint, sway and root colour. The world pass draws the component in one instanced draw per model part, with a
 * shader that reads the records ({@code ember.grass}), and culls it by {@link #bounds} as a whole. Copies cast no
 * shadow.
 *
 * <pre>{@code
 * ModelInstances grass = world.add(entity, new ModelInstances());
 * grass.model = "model.tuft-short";
 * grass.material = "material.grass";
 * ByteBuffer records = grass.records(count);
 * for (int i = 0; i < count; i++) {
 *     InstanceRecord.put(records, i, x, y, z, size, turn, tint, sway);
 * }
 * grass.bounds.set(min, max);
 * grass.changed();
 * }</pre>
 *
 * Not thread-safe; written on the game thread.
 */
@PublicApi
public final class ModelInstances {

    /** Bytes of one record. */
    public static final int RECORD_BYTES = 16;

    /** The model's asset id. */
    public String model;
    /** The material's asset id; its shader must list the feature {@code "instanced"} and read records. */
    public String material;
    /** Drawn or not. */
    public boolean visible = true;
    /**
     * Around every copy, relative to the entity's position; set by the writer. Culling uses it; empty (not
     * {@linkplain BoundingBox#isValid valid}) until set, and then the copies are never culled.
     */
    public final BoundingBox bounds = new BoundingBox().inf();

    private ByteBuffer records = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder());
    private int count;
    private int version;

    /**
     * Sets the number of records to {@code count} and returns the buffer to write them in ({@link InstanceRecord#put}),
     * {@value #RECORD_BYTES} bytes each. The buffer is kept while it is large enough, and grows to the next power of two
     * records when it is not; records already written are kept up to the smaller count.
     *
     * @throws IllegalArgumentException if {@code count} is negative
     */
    public ByteBuffer records(int count) {
        if (count < 0) {
            throw new IllegalArgumentException("A record count cannot be negative (was " + count + ")");
        }
        int bytes = count * RECORD_BYTES;
        if (records.capacity() < bytes) {
            int capacity = Integer.highestOneBit(Math.max(1, count - 1)) << 1;
            ByteBuffer grown = ByteBuffer.allocateDirect(capacity * RECORD_BYTES).order(ByteOrder.nativeOrder());
            records.clear().limit(this.count * RECORD_BYTES);
            grown.put(records);
            records = grown;
        }
        this.count = count;
        records.clear().limit(bytes);
        return records;
    }

    /** The number of records. */
    public int count() {
        return count;
    }

    /** How many records the buffer holds without growing, for tests and tools. */
    public int capacity() {
        return records.capacity() / RECORD_BYTES;
    }

    /** Marks the records written; they are uploaded before the next frame is drawn. */
    public void changed() {
        version++;
    }

    /** Goes up by one with each {@link #changed()}. */
    public int version() {
        return version;
    }

    /** The records as the renderer reads them (a duplicate, so the writer's position is untouched). */
    ByteBuffer written() {
        ByteBuffer view = records.duplicate().order(ByteOrder.nativeOrder());
        view.clear().limit(count * RECORD_BYTES);
        return view;
    }
}
