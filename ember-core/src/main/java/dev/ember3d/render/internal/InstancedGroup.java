package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ObjectIntMap;
import com.badlogic.gdx.utils.ObjectMap;

/**
 * The instanced models of one asset and material (F3-018): one template instance whose parts are resolved like any
 * model's, this frame's world matrices (16 floats each, column-major, as {@code a_i_world}), and an instanced copy
 * of each mesh the template draws, grown in powers of two.
 */
final class InstancedGroup implements Disposable {

    /** Floats per instance: one world matrix. */
    static final int FLOATS = 16;
    /** The per-instance attribute, a {@code mat4} in {@code ember/instancing.glsl}. */
    static final String ATTRIBUTE = "a_i_world";
    private static final int MIN_CAPACITY = 16;

    final String asset;
    final String material;
    /** The asset generation the template was made for. */
    int generation = Integer.MIN_VALUE;
    /** The asset reloads the template was made after. */
    int reloads = Integer.MIN_VALUE;
    /** The template instance; null until the first entity of the group is drawn. */
    WorldPass.Drawn template;
    /** Drawn one entity at a time instead (skinned asset, or a shader without "instanced"); decided per stamp. */
    boolean perEntity;
    /** The library stamp {@link #perEntity} was decided for. */
    int checkedStamp = Integer.MIN_VALUE;
    float[] data = new float[MIN_CAPACITY * FLOATS];
    int count;
    private final ObjectMap<Mesh, Mesh> copies = new ObjectMap<>();
    private final ObjectIntMap<Mesh> capacities = new ObjectIntMap<>();
    /**
     * The shadow pass's own copies (F3-080). A copy keeps its vertex array between draws, and libGDX's unbind leaves
     * each attribute's divisor set, so a copy drawn by both the depth shader and the colour shader would read vertex
     * data per instance wherever their attribute locations differ; each copy meets one shader only.
     */
    private final ObjectMap<Mesh, Mesh> shadowCopies = new ObjectMap<>();
    private final ObjectIntMap<Mesh> shadowCapacities = new ObjectIntMap<>();

    InstancedGroup(String asset, String material) {
        this.asset = asset;
        this.material = material;
    }

    /** Adds one instance's world matrix. */
    void add(Matrix4 world) {
        int at = count * FLOATS;
        if (at + FLOATS > data.length) {
            data = java.util.Arrays.copyOf(data, data.length * 2);
        }
        System.arraycopy(world.val, 0, data, at, FLOATS);
        count++;
    }

    /**
     * The instanced copy of {@code source} holding this frame's instances, made or grown when needed. Needs GL.
     */
    Mesh mesh(Mesh source) {
        return copyOf(source, copies, capacities);
    }

    /** As {@link #mesh}, for the shadow pass: a copy of its own. Needs GL. */
    Mesh shadowMesh(Mesh source) {
        return copyOf(source, shadowCopies, shadowCapacities);
    }

    private Mesh copyOf(Mesh source, ObjectMap<Mesh, Mesh> copies, ObjectIntMap<Mesh> capacities) {
        Mesh copy = copies.get(source);
        int capacity = capacities.get(source, 0);
        if (copy == null || capacity < count) {
            if (copy != null) {
                copy.dispose();
            }
            capacity = Math.max(MIN_CAPACITY, Integer.highestOneBit(Math.max(1, count - 1)) << 1);
            copy = source.copy(true);
            copy.enableInstancedRendering(false, capacity, attributes());
            copies.put(source, copy);
            capacities.put(source, capacity);
        }
        copy.setInstanceData(data, 0, count * FLOATS);
        return copy;
    }

    /**
     * The four columns of the world matrix: one {@code mat4} attribute, units 0 to 3. libGDX binds column {@code unit}
     * at the attribute's location plus the unit, which is how GL lays out a matrix attribute.
     */
    static VertexAttribute[] attributes() {
        VertexAttribute[] a = new VertexAttribute[4];
        for (int i = 0; i < a.length; i++) {
            a[i] = new VertexAttribute(VertexAttributes.Usage.Generic, 4, ATTRIBUTE, i);
        }
        return a;
    }

    /** Instanced mesh copies alive (tests, debug). */
    int meshCount() {
        return copies.size;
    }

    /** Drops the template and the mesh copies (asset reload, world change). */
    void reset() {
        dispose();
        template = null;
        perEntity = false;
        checkedStamp = Integer.MIN_VALUE;
        generation = Integer.MIN_VALUE;
    }

    @Override
    public void dispose() {
        for (Mesh m : copies.values()) {
            m.dispose();
        }
        copies.clear();
        capacities.clear();
        for (Mesh m : shadowCopies.values()) {
            m.dispose();
        }
        shadowCopies.clear();
        shadowCapacities.clear();
    }
}
