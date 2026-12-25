package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.Renderable;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ObjectIntMap;
import com.badlogic.gdx.utils.ObjectMap;
import com.badlogic.gdx.utils.Pool;
import dev.ember3d.assets.internal.BakedClips;
import dev.ember3d.assets.internal.ClipSet;

/**
 * The instanced models of one asset and material (F3-018): one template instance whose parts are resolved like any
 * model's, this frame's world matrices (16 floats each, column-major, as {@code a_i_world}), and an instanced copy
 * of each mesh the template draws, grown in powers of two.
 */
final class InstancedGroup implements Disposable {

    /** Floats per instance: one world matrix, the row of its pose and its tint (F3-143). */
    static final int FLOATS = 20;
    /** The per-instance attribute, a {@code mat4} in {@code ember/instancing.glsl}. */
    static final String ATTRIBUTE = "a_i_world";
    /** The pose's row and the tint, a {@code vec4} in {@code ember/poses.glsl}. */
    static final String UNIT = "a_i_unit";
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
    /** Those that cast a shadow, in view or not (F3-143). */
    float[] shadowData = new float[MIN_CAPACITY * FLOATS];
    int shadowCount;
    /** The passes each of those is drawn in (F3-155), and the ones of one pass. */
    private int[] shadowMasks = new int[MIN_CAPACITY];
    private float[] passData = new float[MIN_CAPACITY * FLOATS];
    private int passCount;
    /** For entities whose poses come from {@link #clips} (F3-143). */
    final boolean baked;
    /** For copies that are changing between two levels of detail, each with a share (F3-159). */
    boolean fading;
    /** The reflection probe all its copies are in (F3-154); null for the sky. */
    ProbeState probe;
    /** The model's baked clips; null for one that is not {@link #baked}, or has none. */
    BakedClips clips;
    private final Array<BakedPart> bakedParts = new Array<>(false, 4);
    /** What {@link #bakedParts} was made from. */
    private ModelInstance bakedFrom;
    private final ObjectMap<Mesh, Mesh> copies = new ObjectMap<>();
    private final ObjectIntMap<Mesh> capacities = new ObjectIntMap<>();
    /**
     * The shadow pass's own copies (F3-080). A copy keeps its vertex array between draws, and libGDX's unbind leaves
     * each attribute's divisor set, so a copy drawn by both the depth shader and the colour shader would read vertex
     * data per instance wherever their attribute locations differ; each copy meets one shader only.
     */
    private final ObjectMap<Mesh, Mesh> shadowCopies = new ObjectMap<>();
    private final ObjectIntMap<Mesh> shadowCapacities = new ObjectIntMap<>();
    /** The first pass's own copies (F3-157), for the same reason. */
    private final ObjectMap<Mesh, Mesh> firstCopies = new ObjectMap<>();
    private final ObjectIntMap<Mesh> firstCapacities = new ObjectIntMap<>();

    InstancedGroup(String asset, String material) {
        this(asset, material, false);
    }

    InstancedGroup(String asset, String material, boolean baked) {
        this.baked = baked;
        this.asset = asset;
        this.material = material;
    }

    /** Adds one instance's world matrix. */
    void add(Matrix4 world) {
        add(world, 0f, Color.WHITE);
    }

    void add(Matrix4 world, float row, Color tint) {
        data = put(data, count++, world, row, tint);
    }

    /** {@code fade}: from -1 to 1, 0 for none; the shader takes it from the tint's red, in fours. */
    void add(Matrix4 world, float row, Color tint, float fade) {
        add(world, row, tint);
        if (fade != 0f) {
            data[(count - 1) * FLOATS + 17] += 4f * (63 + Math.round(fade * 63f));
        }
    }

    void addShadow(Matrix4 world, float row, int mask) {
        if (shadowCount == shadowMasks.length) {
            shadowMasks = java.util.Arrays.copyOf(shadowMasks, shadowCount * 2);
        }
        shadowMasks[shadowCount] = mask;
        shadowData = put(shadowData, shadowCount++, world, row, Color.WHITE);
    }

    /** Takes the copies that cast into the passes {@code mask}; false when there are none. */
    boolean collect(int mask) {
        passCount = 0;
        if (passData.length < shadowData.length) {
            passData = new float[shadowData.length];
        }
        for (int i = 0; i < shadowCount; i++) {
            if ((shadowMasks[i] & mask) != 0) {
                System.arraycopy(shadowData, i * FLOATS, passData, passCount++ * FLOATS, FLOATS);
            }
        }
        return passCount > 0;
    }

    private static float[] put(float[] data, int index, Matrix4 world, float row, Color tint) {
        int at = index * FLOATS;
        float[] to = at + FLOATS > data.length ? java.util.Arrays.copyOf(data, data.length * 2) : data;
        System.arraycopy(world.val, 0, to, at, 16);
        to[at + 16] = row;
        to[at + 17] = tint.r;
        to[at + 18] = tint.g;
        to[at + 19] = tint.b;
        return to;
    }

    /** Which pass draws the copies; each has meshes of its own. */
    enum Pass { COLOURS, SHADOW, FIRST }

    /** Adds the parts of the template to draw all instances at once in a pass. */
    void renderables(Array<Renderable> renderables, Pool<Renderable> pool, Pass pass) {
        ModelInstance instance = template.scene.modelInstance;
        int start = renderables.size;
        if (clips == null) {
            instance.transform.idt();
            instance.getRenderables(renderables, pool);
        } else {
            if (bakedFrom != instance) {
                bakedFrom = instance;
                bakedParts.clear();
                int number = 0;
                for (Node node : ClipSet.nodesOf(instance.nodes)) {
                    for (NodePart part : node.parts) {
                        bakedParts.add(new BakedPart(clips, part, clips.firstBone(number++)));
                    }
                }
            }
            for (int i = 0; i < bakedParts.size; i++) {
                BakedPart b = bakedParts.get(i);
                if (b.part.enabled) {
                    Renderable r = b.part.setRenderable(pool.obtain());
                    r.worldTransform.idt();   // the node's place is in the pose
                    r.userData = b;
                    renderables.add(r);
                }
            }
        }
        for (int i = start; i < renderables.size; i++) {
            Renderable r = renderables.get(i);
            Mesh source = r.meshPart.mesh;
            r.meshPart.mesh = switch (pass) {
                case COLOURS -> mesh(source);
                case SHADOW -> shadowMesh(source);
                case FIRST -> copyOf(source, firstCopies, firstCapacities, data, count);
            };
        }
    }

    /**
     * The instanced copy of {@code source} holding this frame's instances, made or grown when needed. Needs GL.
     */
    Mesh mesh(Mesh source) {
        return copyOf(source, copies, capacities, data, count);
    }

    /** As {@link #mesh}, for the shadow pass: a copy of its own. Needs GL. */
    Mesh shadowMesh(Mesh source) {
        return copyOf(source, shadowCopies, shadowCapacities, passData, passCount);
    }

    private static Mesh copyOf(Mesh source, ObjectMap<Mesh, Mesh> copies, ObjectIntMap<Mesh> capacities, float[] data,
            int count) {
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
     * at the attribute's location plus the unit, which is how GL lays out a matrix attribute. The last attribute has a
     * usage that glTF meshes never have, as in {@link RecordBatch#attributes}.
     */
    static VertexAttribute[] attributes() {
        VertexAttribute[] a = new VertexAttribute[5];
        a[4] = new VertexAttribute(VertexAttributes.Usage.BiNormal, 4, UNIT);
        for (int i = 0; i < 4; i++) {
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
        clips = null;
        bakedFrom = null;
        bakedParts.clear();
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
        for (Mesh m : firstCopies.values()) {
            m.dispose();
        }
        firstCopies.clear();
        firstCapacities.clear();
    }
}
