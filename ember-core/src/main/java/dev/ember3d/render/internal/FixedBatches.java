package dev.ember3d.render.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.VertexAttributes.Usage;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.attributes.BlendingAttribute;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.IntMap;
import com.badlogic.gdx.utils.IntSet;
import dev.ember3d.core.Log;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.DetailLevels;
import dev.ember3d.render.MaterialParams;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.mgsx.gltf.scene3d.attributes.PBRVolumeAttribute;
import net.mgsx.gltf.scene3d.model.NodePartPlus;
import net.mgsx.gltf.scene3d.scene.Scene;

/**
 * Models that never move ({@code Model.fixed}), joined into one mesh for each material and cell of {@link #CELL} metres
 * (F3-159). The entities stay what they are; only their drawing is shared. One that changes after all is cut out of its
 * meshes and drawn by itself from then on.
 */
final class FixedBatches implements Disposable {

    private static final Log LOG = Log.get("render");

    static final float CELL = 16f;
    /** The most corners a part may have: a large one is worth a draw of its own. */
    static final int LARGE = 4096;
    private static final int MOST_VERTICES = 65535;

    /** Finds the asset, materials and shaders of a model as for any other; null when it cannot be drawn. */
    interface Templates {
        WorldPass.Drawn template(int entity, Model model);
    }

    /** The probe whose room a place is in, or null; things in different rooms are not joined. */
    interface Rooms {
        Object room(float x, float y, float z);
    }

    /** One mesh with its material. */
    static final class Batch {
        final WorldPass.Drawn drawn;
        final Mesh mesh;
        final Cell cell;
        final int layer;
        /** Where its first model is: in which room it is, for the light from around. */
        final Vector3 inside = new Vector3();
        private int members;

        Batch(WorldPass.Drawn drawn, Mesh mesh, Cell cell, int layer) {
            this.drawn = drawn;
            this.mesh = mesh;
            this.cell = cell;
            this.layer = layer;
        }
    }

    /** What a wall hides together. */
    static final class Cell {
        final BoundingBox box = new BoundingBox().inf();
        final HiddenThings.Thing thing = new HiddenThings.Thing();
    }

    private record Slice(Batch batch, int offset, int count) {
    }

    /** An entity whose model is in batches, and what it was like then. */
    private static final class Member {
        int entity;
        Model model;
        String asset;
        String material;
        String node;
        int layer;
        final Vector3 position = new Vector3();
        final com.badlogic.gdx.math.Quaternion rotation = new com.badlogic.gdx.math.Quaternion();
        final Vector3 scale = new Vector3();
        /** For one with a parent: where it was in the world. */
        Matrix4 place;
        final List<Slice> slices = new ArrayList<>(2);
        int seen;
    }

    /** One mesh part of a model that may be joined. */
    private static final class Piece {
        Candidate owner;
        NodePart part;
        final Matrix4 toWorld = new Matrix4();
        Group group;
    }

    private static final class Candidate {
        Member member;
        final Vector3 centre = new Vector3();
        final List<Piece> pieces = new ArrayList<>(2);
    }

    private record Key(int x, int y, int z, int layer, Object room, dev.ember3d.render.Material material, int layout) {
    }

    private static final class Group {
        final Key key;
        final Material material;
        final VertexAttributes attributes;
        final List<Piece> pieces = new ArrayList<>();
        int vertices;
        int indices;

        Group(Key key, Material material, VertexAttributes attributes) {
            this.key = key;
            this.material = material;
            this.attributes = attributes;
        }
    }

    /** A mesh's corners as they were loaded, read once for each build. */
    private static final class Source {
        final float[] vertices;
        final short[] indices;

        Source(Mesh mesh) {
            vertices = new float[mesh.getNumVertices() * mesh.getVertexSize() / 4];
            mesh.getVertices(vertices);
            indices = new short[mesh.getNumIndices()];
            if (indices.length > 0) {
                mesh.getIndices(indices);
            }
        }
    }

    private final Templates templates;
    private final Rooms rooms;
    private final Array<Batch> batches = new Array<>(true, 64);
    private final IntMap<Member> members = new IntMap<>();
    /** Looked at and drawn by itself: alone in its cell, or nothing that can be joined. */
    private final IntSet alone = new IntSet();
    /** Taken out: they stay out. */
    private final IntSet out = new IntSet();
    private boolean due = true;
    private int had = -1;
    private int frame;
    private int seen;
    private final Matrix4 matrix = new Matrix4();

    FixedBatches(Templates templates, Rooms rooms) {
        this.templates = templates;
        this.rooms = rooms;
    }

    Array<Batch> batches() {
        return batches;
    }

    boolean contains(int entity) {
        return members.containsKey(entity);
    }

    /** Entities whose models are drawn in batches. */
    int members() {
        return members.size;
    }

    /** Before the models of a frame: joins the fixed ones that are new. Needs GL when there are any. */
    void beginFrame(World world, IntArray entities) {
        frame++;
        seen = 0;
        if (due || entities.size != had) {
            due = false;
            had = entities.size;
            join(world, entities);
        }
    }

    /**
     * Whether an entity is drawn in batches in this frame. One that is no longer as it was is taken out here, and drawn
     * by itself.
     */
    boolean holds(World world, int entity, Model model) {
        Member m = members.get(entity);
        if (m == null) {
            if (!due && !alone.contains(entity) && !out.contains(entity)) {
                due = true;   // it has become fixed; the next frame joins it
            }
            return false;
        }
        m.seen = frame;
        seen++;
        boolean moved = moved(world, m);
        if (!moved && model == m.model && model.fixed && model.visible && model.cull && !model.instanced
                && model.layer == m.layer && model.flash.a == 0f && plain(model)
                && Objects.equals(model.asset, m.asset) && Objects.equals(model.material, m.material)
                && Objects.equals(model.node, m.node) && !ownLook(world, entity)) {
            return true;
        }
        if (moved && model.fixed) {
            String name = world.name(entity);
            LOG.warn("Model on entity " + entity + (name == null ? "" : " ('" + name + "')") + " is fixed, but it "
                    + "moved; it is drawn by itself from now on. Leave Model.fixed off for what moves");
        }
        out.add(entity);
        remove(m);
        return false;
    }

    /** After the models of a frame: what is gone from the world goes from its batches. */
    void endFrame() {
        if (seen == members.size) {
            return;
        }
        List<Member> gone = new ArrayList<>();
        for (IntMap.Entry<Member> e : members) {
            if (e.value.seen != frame) {
                gone.add(e.value);
            }
        }
        gone.forEach(this::remove);
    }

    private static boolean plain(Model model) {
        return model.tint.r == 1f && model.tint.g == 1f && model.tint.b == 1f;
    }

    private static boolean ownLook(World world, int entity) {
        return world.has(entity, MaterialParams.class) || world.has(entity, Outline.class)
                || world.has(entity, DetailLevels.class);
    }

    private boolean moved(World world, Member m) {
        if (m.place != null) {
            return !Arrays.equals(world.transforms().getWorldMatrix(m.entity, matrix).val, m.place.val);
        }
        Transform t = world.get(m.entity, Transform.class);
        return !t.position.equals(m.position) || !t.rotation.equals(m.rotation) || !t.scale.equals(m.scale)
                || world.transforms().getParent(m.entity) != World.NONE;
    }

    /** Cuts a model out: its triangles become points. */
    private void remove(Member m) {
        members.remove(m.entity);
        for (Slice s : m.slices) {
            if (--s.batch.members == 0) {
                batches.removeValue(s.batch, true);
                s.batch.mesh.dispose();
                continue;
            }
            ShortBuffer indices = s.batch.mesh.getIndicesBuffer(true);
            for (int i = s.offset; i < s.offset + s.count; i++) {
                indices.put(i, (short) 0);
            }
        }
    }

    // ---- Joining ----

    /** Whether there is a fixed model that was not looked at yet. */
    private boolean anyNew(World world, IntArray entities) {
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            if (world.get(entity, Model.class).fixed && !members.containsKey(entity) && !alone.contains(entity)
                    && !out.contains(entity)) {
                return true;
            }
        }
        return false;
    }

    private void join(World world, IntArray entities) {
        if (!anyNew(world, entities)) {
            return;
        }
        long start = System.nanoTime();
        alone.clear();
        Map<Key, List<Group>> groups = new java.util.LinkedHashMap<>();
        List<Candidate> candidates = new ArrayList<>();
        for (int i = 0; i < entities.size; i++) {
            int entity = entities.get(i);
            Model model = world.get(entity, Model.class);
            if (!model.fixed || members.containsKey(entity) || out.contains(entity)) {
                continue;
            }
            alone.add(entity);
            Candidate c = candidate(world, entity, model);
            if (c != null) {
                candidates.add(c);
                for (Piece p : c.pieces) {
                    p.group = group(groups, c, p, model.layer);
                    p.group.pieces.add(p);
                }
            }
        }
        // a model that shares nothing stays by itself; without it others may share nothing either
        boolean again = true;
        while (again) {
            again = candidates.removeIf(c -> {
                if (c.pieces.stream().anyMatch(p -> p.group.pieces.size() > 1)) {
                    return false;
                }
                c.pieces.forEach(p -> p.group.pieces.remove(p));
                return true;
            });
        }
        if (candidates.isEmpty()) {
            return;
        }
        Map<Mesh, Source> sources = new IdentityHashMap<>();
        Map<List<Object>, Cell> cells = new java.util.HashMap<>();
        int before = batches.size;
        for (List<Group> same : groups.values()) {
            for (Group g : same) {
                if (!g.pieces.isEmpty()) {
                    Key k = g.key;
                    build(g, cells.computeIfAbsent(Arrays.asList(k.x, k.y, k.z, k.room), key -> new Cell()), sources);
                }
            }
        }
        for (Candidate c : candidates) {
            c.member.seen = frame;
            members.put(c.member.entity, c.member);
            alone.remove(c.member.entity);
        }
        LOG.info("Joined " + candidates.size() + " fixed models into " + (batches.size - before) + " meshes in "
                + (System.nanoTime() - start) / 1_000_000 + " ms");
    }

    /** What can be joined of an entity, or null when not all of it can. */
    private Candidate candidate(World world, int entity, Model model) {
        if (model.asset == null || !model.visible || !model.cull || model.instanced || model.flash.a != 0f
                || !plain(model) || ownLook(world, entity)) {
            return null;
        }
        WorldPass.Drawn template = templates.template(entity, model);
        if (template == null || template.skinned || template.posed || template.scene.animationController != null
                || template.readsSceneDepth) {
            return null;
        }
        Candidate c = new Candidate();
        Matrix4 place = world.transforms().getWorldMatrix(entity, new Matrix4());
        c.centre.set(template.lights.localX, template.lights.localY, template.lights.localZ).mul(place);
        for (Node node : template.scene.modelInstance.nodes) {
            if (!pieces(c, node, place)) {
                return null;
            }
        }
        if (c.pieces.isEmpty()) {
            return null;
        }
        Member m = new Member();
        m.entity = entity;
        m.model = model;
        m.asset = model.asset;
        m.material = model.material;
        m.node = model.node;
        m.layer = model.layer;
        Transform t = world.get(entity, Transform.class);
        m.position.set(t.position);
        m.rotation.set(t.rotation);
        m.scale.set(t.scale);
        if (world.transforms().getParent(entity) != World.NONE) {
            m.place = place;
        }
        c.member = m;
        return c;
    }

    private static boolean pieces(Candidate c, Node node, Matrix4 place) {
        for (NodePart part : node.parts) {
            if (!part.enabled) {
                continue;
            }
            if (!joins(part)) {
                return false;
            }
            Piece p = new Piece();
            p.owner = c;
            p.part = part;
            p.toWorld.set(place).mul(node.globalTransform);
            c.pieces.add(p);
        }
        for (Node child : node.getChildren()) {
            if (!pieces(c, child, place)) {
                return false;
            }
        }
        return true;
    }

    private static boolean joins(NodePart part) {
        MeshPart mesh = part.meshPart;
        if (mesh.primitiveType != GL20.GL_TRIANGLES || part.bones != null || mesh.mesh.isInstanced()
                || mesh.mesh.getNumVertices() > LARGE
                || part instanceof NodePartPlus plus && plus.morphTargets != null) {
            return false;
        }
        for (VertexAttribute a : mesh.mesh.getVertexAttributes()) {
            boolean turned = a.usage == Usage.Position || a.usage == Usage.Normal || a.usage == Usage.Tangent;
            if (turned && (a.type != GL20.GL_FLOAT || a.numComponents < 3) || a.usage == Usage.BoneWeight) {
                return false;
            }
        }
        Material m = part.material;
        EmberMaterialAttribute a = (EmberMaterialAttribute) m.get(EmberMaterialAttribute.TYPE);
        BlendingAttribute blend = (BlendingAttribute) m.get(BlendingAttribute.Type);
        return a != null && a.entry != null && a.entry.joins && (blend == null || !blend.blended)
                && !m.has(PBRVolumeAttribute.Type);
    }

    private Group group(Map<Key, List<Group>> groups, Candidate c, Piece p, int layer) {
        Material material = p.part.material;
        VertexAttributes attributes = p.part.meshPart.mesh.getVertexAttributes();
        dev.ember3d.render.Material own = ((EmberMaterialAttribute) material.get(EmberMaterialAttribute.TYPE)).material;
        Key key = new Key((int) Math.floor(c.centre.x / CELL), (int) Math.floor(c.centre.y / CELL),
                (int) Math.floor(c.centre.z / CELL), layer, rooms.room(c.centre.x, c.centre.y, c.centre.z), own,
                attributes.hashCode());
        List<Group> same = groups.computeIfAbsent(key, k -> new ArrayList<>(1));
        int vertices = Math.min(p.part.meshPart.mesh.getNumVertices(), p.part.meshPart.size);
        for (Group g : same) {
            if (g.vertices + vertices <= MOST_VERTICES && g.attributes.equals(attributes)
                    && (g.material == material || g.material.same(material, true))) {
                g.vertices += vertices;
                g.indices += p.part.meshPart.size;
                return g;
            }
        }
        Group g = new Group(key, material, attributes);
        g.vertices = vertices;
        g.indices = p.part.meshPart.size;
        same.add(g);
        return g;
    }

    private void build(Group g, Cell cell, Map<Mesh, Source> sources) {
        // near its cell's corner, so that places far out keep their exactness
        Vector3 corner = new Vector3(g.key.x * CELL, g.key.y * CELL, g.key.z * CELL);
        int stride = g.attributes.vertexSize / 4;
        float[] vertices = new float[g.vertices * stride];
        short[] indices = new short[g.indices];
        int[] slices = new int[g.pieces.size() + 1];
        int corners = 0;
        int count = 0;
        BoundingBox box = new BoundingBox().inf();
        Vector3 v = new Vector3();
        Matrix4 to = new Matrix4();
        Matrix3 turn = new Matrix3();
        for (int i = 0; i < g.pieces.size(); i++) {
            Piece p = g.pieces.get(i);
            MeshPart part = p.part.meshPart;
            Source source = sources.computeIfAbsent(part.mesh, Source::new);
            to.setToTranslation(-corner.x, -corner.y, -corner.z).mul(p.toWorld);
            boolean mirrored = to.det3x3() < 0f;
            turn.set(to);
            if (Math.abs(turn.det()) > 1e-12f) {
                turn.inv().transpose();
            }
            int[] places = new int[source.vertices.length / stride];   // plus one; 0 for not copied yet
            for (int j = 0; j < part.size; j++) {
                // a mirrored model's triangles go the other way round
                int from = mirrored ? j - j % 3 + 2 - j % 3 : j;
                int old = source.indices.length == 0 ? part.offset + from
                        : source.indices[part.offset + from] & 0xffff;
                if (places[old] == 0) {
                    System.arraycopy(source.vertices, old * stride, vertices, corners * stride, stride);
                    turn(vertices, corners * stride, g.attributes, to, turn, mirrored, v, box);
                    places[old] = ++corners;
                }
                indices[count++] = (short) (places[old] - 1);
            }
            slices[i + 1] = count;
        }
        Mesh mesh = new Mesh(true, corners, count, g.attributes);
        mesh.setVertices(vertices, 0, corners * stride);
        mesh.setIndices(indices);

        NodePart joined = new NodePart(new MeshPart("fixed", mesh, 0, count, GL20.GL_TRIANGLES), g.material.copy());
        box.getCenter(joined.meshPart.center);
        box.getDimensions(joined.meshPart.halfExtents).scl(0.5f);
        joined.meshPart.radius = joined.meshPart.halfExtents.len();
        Node node = new Node();
        node.parts.add(joined);
        ModelInstance instance = new ModelInstance(new com.badlogic.gdx.graphics.g3d.Model());
        instance.nodes.add(node);
        instance.materials.add(joined.material);
        instance.transform.setToTranslation(corner);
        WorldPass.Drawn drawn = new WorldPass.Drawn(new Scene(instance, false));
        EmberMaterialAttribute a = (EmberMaterialAttribute) joined.material.get(EmberMaterialAttribute.TYPE);
        a.lights = drawn.lights;
        a.probes = null;
        a.overrides = null;
        a.flash = null;
        a.tint = null;
        a.thing = cell.thing;
        drawn.parts.add(a);
        drawn.partMaterials.add(joined.material);
        ModelLights ml = drawn.lights;
        ml.x = joined.meshPart.center.x + corner.x;
        ml.y = joined.meshPart.center.y + corner.y;
        ml.z = joined.meshPart.center.z + corner.z;
        ml.radius = joined.meshPart.radius;
        box.min.add(corner);
        box.max.add(corner);
        cell.box.ext(box);
        hide(cell);

        Batch batch = new Batch(drawn, mesh, cell, g.key.layer);
        batch.inside.set(g.pieces.get(0).owner.centre);
        batch.members = g.pieces.size();
        batches.add(batch);
        for (int i = 0; i < g.pieces.size(); i++) {
            g.pieces.get(i).owner.member.slices.add(new Slice(batch, slices[i], slices[i + 1] - slices[i]));
        }
    }

    /** The box to ask the GPU about, a little larger than what is in it. */
    private static void hide(Cell cell) {
        Vector3 half = cell.box.getDimensions(new Vector3()).scl(0.5f).add(WorldPass.BOX_MARGIN);
        Vector3 middle = cell.box.getCenter(new Vector3());
        cell.thing.box.setToTranslation(middle).scale(half.x, half.y, half.z);
    }

    private static void turn(float[] vertices, int at, VertexAttributes attributes, Matrix4 to, Matrix3 turn,
            boolean mirrored, Vector3 v, BoundingBox box) {
        for (int i = 0; i < attributes.size(); i++) {
            VertexAttribute a = attributes.get(i);
            int o = at + a.offset / 4;
            if (a.usage == Usage.Position) {
                v.set(vertices[o], vertices[o + 1], vertices[o + 2]).mul(to);
                box.ext(v);
            } else if (a.usage == Usage.Normal) {
                v.set(vertices[o], vertices[o + 1], vertices[o + 2]).mul(turn).nor();
            } else if (a.usage == Usage.Tangent) {
                v.set(vertices[o], vertices[o + 1], vertices[o + 2]).rot(to).nor();
                if (mirrored && a.numComponents == 4) {
                    vertices[o + 3] = -vertices[o + 3];
                }
            } else {
                continue;
            }
            vertices[o] = v.x;
            vertices[o + 1] = v.y;
            vertices[o + 2] = v.z;
        }
    }

    /** Takes all batches apart; the next frame joins again what is still fixed. */
    void clear() {
        for (int i = 0; i < batches.size; i++) {
            batches.get(i).mesh.dispose();
        }
        batches.clear();
        members.clear();
        alone.clear();
        due = true;
        had = -1;
    }

    /** For another world: what was taken out in the last one says nothing here. */
    void worldChanged() {
        clear();
        out.clear();
    }

    @Override
    public void dispose() {
        clear();
    }
}
