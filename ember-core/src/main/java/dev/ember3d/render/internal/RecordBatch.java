package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ObjectIntMap;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.render.Model;
import dev.ember3d.render.ModelInstances;
import java.nio.ByteBuffer;

/**
 * The drawing of one {@link ModelInstances} (F3-080): its template model, resolved like any model's, and an instanced
 * copy of each mesh the template draws, holding the component's records as three per-instance attributes. Copies are
 * taken from and given back to a {@link Pool}, so an area's grass reuses the buffers of one that went away.
 */
final class RecordBatch {

    /** Record bytes 0–7: x and z in centimetres, y in millimetres, spare; read as four whole numbers. */
    static final String PLACE = "a_i_place";
    /** Record bytes 8–11: size, turn, tint and sway, each 0 to 255. */
    static final String LOOK = "a_i_look";
    /** Record bytes 12–15: the root colour and whether it is set, each 0 to 1. */
    static final String ROOT = "a_i_root";
    /** Floats one record fills in the instance buffer, bit for bit. */
    static final int FLOATS = ModelInstances.RECORD_BYTES / 4;
    private static final int MIN_CAPACITY = 64;

    /** Instanced mesh copies no batch uses, by the mesh they copy. */
    static final class Pool {
        private final ObjectMap<Mesh, Array<Mesh>> free = new ObjectMap<>();
        private final ObjectIntMap<Mesh> capacities = new ObjectIntMap<>();

        /** A copy of {@code source} with room for {@code count} records: a free one when one is large enough. */
        Mesh take(Mesh source, int count) {
            Array<Mesh> list = free.get(source);
            if (list != null) {
                for (int i = 0; i < list.size; i++) {
                    if (capacities.get(list.get(i), 0) >= count) {
                        return list.removeIndex(i);
                    }
                }
            }
            int capacity = Math.max(MIN_CAPACITY, Integer.highestOneBit(Math.max(1, count - 1)) << 1);
            Mesh copy = source.copy(true);
            copy.enableInstancedRendering(false, capacity, attributes());
            capacities.put(copy, capacity);
            return copy;
        }

        int capacity(Mesh copy) {
            return capacities.get(copy, 0);
        }

        void give(Mesh source, Mesh copy) {
            Array<Mesh> list = free.get(source);
            if (list == null) {
                list = new Array<>(false, 4);
                free.put(source, list);
            }
            list.add(copy);
        }

        /** Free copies kept (tests, debug). */
        int freeCount() {
            int n = 0;
            for (Array<Mesh> list : free.values()) {
                n += list.size;
            }
            return n;
        }

        void dispose() {
            for (Array<Mesh> list : free.values()) {
                for (Mesh m : list) {
                    m.dispose();
                }
            }
            free.clear();
            capacities.clear();
        }
    }

    final ModelInstances component;
    /** What {@link WorldPass#parts} reads: the component's model and material. */
    final Model model = new Model();
    /** The asset generation the template was made for. */
    int generation = Integer.MIN_VALUE;
    /** The asset reloads the template was made after. */
    int reloads = Integer.MIN_VALUE;
    /** The template's asset id. */
    String asset;
    WorldPass.Drawn template;
    /** The library stamp the shaders were checked for, and whether every part's shader can draw records. */
    int checkedStamp = Integer.MIN_VALUE;
    boolean drawable;
    /** The frame the batch was last seen; a batch not seen is given back. */
    int seen;
    /** The entity's world matrix, translation only. */
    final Matrix4 world = new Matrix4();
    private final ObjectMap<Mesh, Mesh> copies = new ObjectMap<>();
    private final ObjectIntMap<Mesh> versions = new ObjectIntMap<>();
    /** The first pass's own (F3-157), see {@link InstancedGroup}. */
    private final ObjectMap<Mesh, Mesh> firstCopies = new ObjectMap<>();
    private final ObjectIntMap<Mesh> firstVersions = new ObjectIntMap<>();

    RecordBatch(ModelInstances component) {
        this.component = component;
    }

    /**
     * The three per-instance attributes of one record, 16 bytes. libGDX's shaders key attribute locations by usage and
     * unit ({@code VertexAttribute.getKey}), so each has a usage of its own; the usages mean nothing else here, and the
     * unit stays 0, which libGDX would add to the location.
     */
    static VertexAttribute[] attributes() {
        return new VertexAttribute[] {
            new VertexAttribute(VertexAttributes.Usage.Generic, 4, GL20.GL_SHORT, false, PLACE),
            new VertexAttribute(VertexAttributes.Usage.Tangent, 4, GL20.GL_UNSIGNED_BYTE, false, LOOK),
            new VertexAttribute(VertexAttributes.Usage.BiNormal, 4, GL20.GL_UNSIGNED_BYTE, true, ROOT),
        };
    }

    /** The instanced copy of {@code source} with the component's records, uploaded when they changed. Needs GL. */
    Mesh mesh(Mesh source, Pool pool) {
        return mesh(source, pool, copies, versions);
    }

    /** As {@link #mesh}, for the first pass; {@code pool} has to be another one. */
    Mesh firstMesh(Mesh source, Pool pool) {
        return mesh(source, pool, firstCopies, firstVersions);
    }

    private Mesh mesh(Mesh source, Pool pool, ObjectMap<Mesh, Mesh> copies, ObjectIntMap<Mesh> versions) {
        int count = component.count();
        Mesh copy = copies.get(source);
        if (copy == null || pool.capacity(copy) < count) {
            if (copy != null) {
                pool.give(source, copy);
            }
            copy = pool.take(source, count);
            copies.put(source, copy);
            versions.put(source, component.version() - 1);
        }
        if (versions.get(source, 0) != component.version()) {
            ByteBuffer records = RenderAccess.hooks().records(component);
            copy.setInstanceData(records.asFloatBuffer(), count * FLOATS);
            versions.put(source, component.version());
        }
        return copy;
    }

    /** Gives every copy back to the pools and forgets the template (the entity went away, or the assets changed). */
    void release(Pool pool, Pool firstPool) {
        for (ObjectMap.Entry<Mesh, Mesh> e : copies) {
            pool.give(e.key, e.value);
        }
        copies.clear();
        versions.clear();
        for (ObjectMap.Entry<Mesh, Mesh> e : firstCopies) {
            firstPool.give(e.key, e.value);
        }
        firstCopies.clear();
        firstVersions.clear();
        template = null;
        asset = null;
        checkedStamp = Integer.MIN_VALUE;
        generation = Integer.MIN_VALUE;
    }

    /** Mesh copies held (tests, debug). */
    int meshCount() {
        return copies.size;
    }
}
