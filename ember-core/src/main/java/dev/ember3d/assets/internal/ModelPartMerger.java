package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ArrayMap;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Log;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.mgsx.gltf.data.scene.GLTFNode;
import net.mgsx.gltf.scene3d.model.NodePartPlus;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneModel;

/**
 * Merges the parts of a loaded glTF model that can be drawn together (F3-024): parts with the same material, vertex
 * layout and skin (or, without a skin, the same node) become one mesh, and rigid parts attached to a joint of a skin
 * join that skin with weight 1 when nothing on their path to the joint is animated. Nodes and animations stay; nodes
 * marked {@code "keepParts": true} in their glTF {@code extras}, and the nodes below them, are left alone.
 * Render thread (creates meshes).
 */
final class ModelPartMerger {

    private static final Log LOG = Log.get("assets");

    /** The most vertices a merged mesh may have (16-bit indices). */
    static final int MAX_VERTICES = 65535;

    private ModelPartMerger() {
    }

    /** One part to merge and where it comes from. */
    private static final class Entry {
        final Node node;
        final NodePart part;
        /** For a rigid part joining a skin: the joint index and the transform into the skin's bind space. */
        int joint = -1;
        Matrix4 toBind;
        int vertexCount;

        Entry(Node node, NodePart part) {
            this.node = node;
            this.part = part;
        }
    }

    /** Parts merged into one mesh. */
    private static final class Group {
        final Material material;
        final VertexAttributes attributes;
        /** The skinned part whose skin the group uses, or null for a rigid group. */
        final NodePart skin;
        /** The node of a rigid group. */
        final Node node;
        final List<Entry> entries = new ArrayList<>();
        int vertices;

        Group(Material material, VertexAttributes attributes, NodePart skin, Node node) {
            this.material = material;
            this.attributes = attributes;
            this.skin = skin;
            this.node = node;
        }
    }

    /** A mesh's vertices and indices, read once. */
    private static final class MeshData {
        final float[] vertices;
        final short[] indices;

        MeshData(Mesh mesh) {
            vertices = new float[mesh.getNumVertices() * mesh.getVertexSize() / 4];
            mesh.getVertices(vertices);
            indices = new short[mesh.getNumIndices()];
            if (indices.length > 0) {
                mesh.getIndices(indices);
            }
        }
    }

    /** Merges in place; returns how many parts were removed (0 when nothing changed). */
    static int merge(SceneAsset asset, String fileName) {
        if (asset == null || asset.scenes == null || asset.scenes.size == 0) {
            return 0;
        }
        List<Node> roots = new ArrayList<>();
        Set<Node> seenRoots = Collections.newSetFromMap(new IdentityHashMap<>());
        for (SceneModel scene : asset.scenes) {
            for (Node root : scene.model.nodes) {
                if (seenRoots.add(root)) {
                    roots.add(root);
                }
            }
        }
        Set<String> keep = keepParts(asset);
        Set<Node> animated = Collections.newSetFromMap(new IdentityHashMap<>());
        if (asset.animations != null) {
            for (Animation animation : asset.animations) {
                for (NodeAnimation na : animation.nodeAnimations) {
                    animated.add(na.node);
                }
            }
        }
        // the nodes and parts that may merge, depth first
        List<Entry> skinned = new ArrayList<>();
        List<Entry> rigid = new ArrayList<>();
        int before = 0;
        for (Node root : roots) {
            before += collect(root, keep, skinned, rigid);
        }
        Map<Mesh, MeshData> data = new IdentityHashMap<>();
        List<Group> groups = new ArrayList<>();
        for (Entry e : skinned) {
            e.vertexCount = vertexCount(e.part, data);
            Group g = find(groups, e, null);
            if (g == null) {
                g = new Group(e.part.material, e.part.meshPart.mesh.getVertexAttributes(), e.part, null);
                groups.add(g);
            }
            add(g, e);
        }
        List<Group> skinGroups = new ArrayList<>(groups);
        for (Entry e : rigid) {
            e.vertexCount = vertexCount(e.part, data);
            Group g = joinSkin(skinGroups, e, animated);
            if (g == null) {
                g = find(groups, e, e.node);
                if (g == null) {
                    g = new Group(e.part.material, e.part.meshPart.mesh.getVertexAttributes(), null, e.node);
                    groups.add(g);
                }
            }
            add(g, e);
        }
        int removed = 0;
        for (Group g : groups) {
            if (g.entries.size() < 2) {
                continue;
            }
            try {
                build(g, data, asset);
                removed += g.entries.size() - 1;
            } catch (RuntimeException ex) {
                LOG.warn("Could not merge model parts in " + fileName + " (" + ex.getMessage() + "); left as they are");
            }
        }
        if (removed > 0) {
            rebuildLists(asset, roots);
            LOG.info("Merged model parts in " + fileName + ": " + before + " parts -> " + (before - removed));
        }
        return removed;
    }

    /** Names of nodes whose extras say {@code "keepParts": true}. */
    private static Set<String> keepParts(SceneAsset asset) {
        Set<String> names = new HashSet<>();
        if (asset.data == null || asset.data.nodes == null) {
            return names;
        }
        for (GLTFNode node : asset.data.nodes) {
            JsonValue extras = node.extras == null ? null : node.extras.value;
            if (node.name != null && extras != null && extras.getBoolean("keepParts", false)) {
                names.add(node.name);
            }
        }
        return names;
    }

    /** Collects mergeable parts below {@code node}; returns the number of parts there (merged or not). */
    private static int collect(Node node, Set<String> keep, List<Entry> skinned, List<Entry> rigid) {
        if (keep.contains(node.id)) {
            return countParts(node);
        }
        int count = node.parts.size;
        for (NodePart part : node.parts) {
            if (!mergeable(part)) {
                continue;
            }
            if (part.bones != null && part.invBoneBindTransforms != null) {
                skinned.add(new Entry(node, part));
            } else if (part.bones == null && part.invBoneBindTransforms == null) {
                rigid.add(new Entry(node, part));
            }
        }
        for (Node child : node.getChildren()) {
            count += collect(child, keep, skinned, rigid);
        }
        return count;
    }

    private static int countParts(Node node) {
        int n = node.parts.size;
        for (Node child : node.getChildren()) {
            n += countParts(child);
        }
        return n;
    }

    private static boolean mergeable(NodePart part) {
        if (part.material == null || part.meshPart == null || part.meshPart.mesh == null) {
            return false;
        }
        if (part.meshPart.primitiveType != GL20.GL_TRIANGLES) {
            return false;
        }
        return !(part instanceof NodePartPlus plus && plus.morphTargets != null);
    }

    /** Vertices the part uses (its index range, or its vertex range without indices). */
    private static int vertexCount(NodePart part, Map<Mesh, MeshData> data) {
        MeshPart mp = part.meshPart;
        MeshData d = data.computeIfAbsent(mp.mesh, MeshData::new);
        if (d.indices.length == 0) {
            return mp.size;
        }
        Set<Integer> used = new HashSet<>();
        for (int i = mp.offset; i < mp.offset + mp.size; i++) {
            used.add(d.indices[i] & 0xffff);
        }
        return used.size();
    }

    /** A group the entry can join as it is: same material, layout and skin (skinned) or node (rigid). */
    private static Group find(List<Group> groups, Entry e, Node node) {
        VertexAttributes attributes = e.part.meshPart.mesh.getVertexAttributes();
        for (int i = groups.size() - 1; i >= 0; i--) {
            Group g = groups.get(i);
            if (g.material != e.part.material || !g.attributes.equals(attributes)
                    || g.vertices + e.vertexCount > MAX_VERTICES) {
                continue;
            }
            if (node == null ? g.skin != null && sameSkin(g.skin, e.part) : g.node == node) {
                return g;
            }
        }
        return null;
    }

    private static void add(Group g, Entry e) {
        g.entries.add(e);
        g.vertices += e.vertexCount;
    }

    private static boolean sameSkin(NodePart a, NodePart b) {
        ArrayMap<Node, Matrix4> x = a.invBoneBindTransforms;
        ArrayMap<Node, Matrix4> y = b.invBoneBindTransforms;
        if (x.size != y.size) {
            return false;
        }
        for (int i = 0; i < x.size; i++) {
            if (x.getKeyAt(i) != y.getKeyAt(i) || !Arrays.equals(x.getValueAt(i).val, y.getValueAt(i).val)) {
                return false;
            }
        }
        return true;
    }

    /**
     * A skin group a rigid part can join: the part's node is (under) one of the skin's joints, nothing from the joint
     * down to the node is animated, and its layout is the group's without the bone weights.
     */
    private static Group joinSkin(List<Group> skinGroups, Entry e, Set<Node> animated) {
        for (Group g : skinGroups) {
            if (g.material != e.part.material || g.vertices + e.vertexCount > MAX_VERTICES
                    || !compatible(e.part.meshPart.mesh.getVertexAttributes(), g.attributes)) {
                continue;
            }
            ArrayMap<Node, Matrix4> joints = g.skin.invBoneBindTransforms;
            Matrix4 path = new Matrix4();
            Node n = e.node;
            int joint = -1;
            boolean blocked = false;
            while (n != null) {
                int index = joints.indexOfKey(n);
                if (index >= 0) {
                    joint = index;
                    break;
                }
                if (animated.contains(n)) {
                    blocked = true;
                    break;
                }
                path.mulLeft(new Matrix4().set(n.translation, n.rotation, n.scale));
                n = n.getParent();
            }
            if (blocked || joint < 0) {
                continue;
            }
            e.joint = joint;
            e.toBind = new Matrix4(joints.getValueAt(joint)).inv().mul(path);
            return g;
        }
        return null;
    }

    /** Whether {@code rigid} is {@code skinned} without its bone weights, attribute for attribute. */
    private static boolean compatible(VertexAttributes rigid, VertexAttributes skinned) {
        int wanted = 0;
        for (VertexAttribute a : skinned) {
            if (a.usage == VertexAttributes.Usage.BoneWeight) {
                continue;
            }
            wanted++;
            VertexAttribute b = match(rigid, a);
            if (b == null) {
                return false;
            }
        }
        if (wanted != rigid.size()) {
            return false;
        }
        VertexAttribute position = rigid.findByUsage(VertexAttributes.Usage.Position);
        return position != null && position.type == GL20.GL_FLOAT && position.numComponents >= 3
                && skinned.findByUsage(VertexAttributes.Usage.BoneWeight) != null;
    }

    private static VertexAttribute match(VertexAttributes in, VertexAttribute a) {
        for (VertexAttribute b : in) {
            if (b.usage == a.usage && b.unit == a.unit && b.type == a.type && b.numComponents == a.numComponents
                    && b.normalized == a.normalized) {
                return b;
            }
        }
        return null;
    }

    /** Builds the group's mesh, puts it on a copy of the first part and removes the other parts. */
    private static void build(Group g, Map<Mesh, MeshData> data, SceneAsset asset) {
        VertexAttributes attributes = g.attributes;
        int stride = attributes.vertexSize / 4;
        float[] vertices = new float[g.vertices * stride];
        int indexCount = 0;
        for (Entry e : g.entries) {
            indexCount += e.part.meshPart.size;
        }
        short[] indices = new short[indexCount];
        int vertexBase = 0;
        int indexAt = 0;
        for (Entry e : g.entries) {
            MeshPart mp = e.part.meshPart;
            MeshData d = data.get(mp.mesh);
            VertexAttributes source = mp.mesh.getVertexAttributes();
            int sourceStride = source.vertexSize / 4;
            Map<Integer, Integer> remap = new HashMap<>();
            for (int i = 0; i < mp.size; i++) {
                int old = d.indices.length == 0 ? mp.offset + i : d.indices[mp.offset + i] & 0xffff;
                Integer now = remap.get(old);
                if (now == null) {
                    now = vertexBase + remap.size();
                    remap.put(old, now);
                    if (e.toBind == null) {
                        System.arraycopy(d.vertices, old * sourceStride, vertices, now * stride, stride);
                    } else {
                        convert(d.vertices, old * sourceStride, source, vertices, now * stride, attributes, e);
                    }
                }
                indices[indexAt++] = (short) (int) now;
            }
            vertexBase += remap.size();
        }
        Mesh mesh = new Mesh(true, vertexBase, indexCount, attributes);
        mesh.setVertices(vertices, 0, vertexBase * stride);
        mesh.setIndices(indices);
        asset.meshes.add(mesh);
        Entry first = g.entries.get(0);
        NodePart merged = first.part.copy();
        merged.meshPart = new MeshPart(first.part.meshPart.id, mesh, 0, indexCount, GL20.GL_TRIANGLES);
        int at = first.node.parts.indexOf(first.part, true);
        first.node.parts.set(at, merged);
        for (int i = 1; i < g.entries.size(); i++) {
            Entry e = g.entries.get(i);
            e.node.parts.removeValue(e.part, true);
        }
    }

    /** Copies one rigid vertex into the skinned layout, moved into bind space, with weight 1 on its joint. */
    private static void convert(float[] in, int from, VertexAttributes source, float[] out, int to,
            VertexAttributes target, Entry e) {
        Matrix4 m = e.toBind;
        Matrix3 normalMatrix = new Matrix3().set(m).inv().transpose();
        Vector3 v = new Vector3();
        for (VertexAttribute a : target) {
            int o = to + a.offset / 4;
            if (a.usage == VertexAttributes.Usage.BoneWeight) {
                out[o] = a.unit == 0 ? e.joint : 0f;
                out[o + 1] = a.unit == 0 ? 1f : 0f;
                continue;
            }
            VertexAttribute b = match(source, a);
            int i = from + b.offset / 4;
            System.arraycopy(in, i, out, o, a.getSizeInBytes() / 4);
            if (a.type != GL20.GL_FLOAT || a.numComponents < 3) {
                continue;
            }
            if (a.usage == VertexAttributes.Usage.Position) {
                v.set(in[i], in[i + 1], in[i + 2]).mul(m);
            } else if (a.usage == VertexAttributes.Usage.Normal) {
                v.set(in[i], in[i + 1], in[i + 2]).mul(normalMatrix).nor();
            } else if (a.usage == VertexAttributes.Usage.Tangent) {
                v.set(in[i], in[i + 1], in[i + 2]).rot(m).nor();
            } else {
                continue;
            }
            out[o] = v.x;
            out[o + 1] = v.y;
            out[o + 2] = v.z;
        }
    }

    /** Rebuilds the scene models' and the asset's mesh lists from the nodes; disposes meshes no part uses. */
    private static void rebuildLists(SceneAsset asset, List<Node> roots) {
        Set<Mesh> used = Collections.newSetFromMap(new IdentityHashMap<>());
        for (SceneModel scene : asset.scenes) {
            Array<Mesh> meshes = scene.model.meshes;
            Array<MeshPart> meshParts = scene.model.meshParts;
            Array<Material> materials = scene.model.materials;
            meshes.clear();
            meshParts.clear();
            materials.clear();
            for (Node root : scene.model.nodes) {
                gather(root, meshes, meshParts, materials);
            }
            for (Mesh mesh : meshes) {
                used.add(mesh);
            }
        }
        Array<Mesh> kept = new Array<>();
        for (Mesh mesh : asset.meshes) {
            if (used.contains(mesh)) {
                if (!kept.contains(mesh, true)) {
                    kept.add(mesh);
                }
            } else {
                mesh.dispose();
            }
        }
        asset.meshes = kept;
    }

    private static void gather(Node node, Array<Mesh> meshes, Array<MeshPart> meshParts, Array<Material> materials) {
        for (NodePart part : node.parts) {
            if (!meshes.contains(part.meshPart.mesh, true)) {
                meshes.add(part.meshPart.mesh);
            }
            if (!meshParts.contains(part.meshPart, true)) {
                meshParts.add(part.meshPart);
            }
            if (part.material != null && !materials.contains(part.material, true)) {
                materials.add(part.material);
            }
        }
        for (Node child : node.getChildren()) {
            gather(child, meshes, meshParts, materials);
        }
    }
}
