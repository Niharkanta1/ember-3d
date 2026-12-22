package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix3;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelCopy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneModel;

/**
 * Makes one model of many placed ones (F3-109): one mesh for each material and vertex layout, more where 16-bit indices
 * end. Materials with the same values count as one, though each file has its own. Render thread (creates meshes).
 */
final class MergedModels {

    /** One part of a source model, in the model's own space. */
    private record Piece(float[] vertices, int[] indices, VertexAttributes layout, Material material) {
        int count() {
            return vertices.length / (layout.vertexSize / 4);
        }
    }

    /** What becomes one mesh. */
    private static final class Group {
        final VertexAttributes layout;
        final Material material;
        final List<Piece> pieces = new ArrayList<>();
        final List<Matrix4> poses = new ArrayList<>();
        int vertices;
        int indices;

        Group(Piece first) {
            layout = first.layout;
            material = first.material;
        }
    }

    private record Merged(SceneAsset asset, Model model) implements Made {
        @Override
        public void dispose() {
            model.dispose();
        }
    }

    /** Models read so far; a reloaded one is another key. */
    private final Map<SceneAsset, List<Piece>> read = new WeakHashMap<>();

    /** @param oneMaterial do not part the meshes by material: the {@code Model} component will name one for all */
    Made make(Assets assets, String id, List<ModelCopy> copies, boolean oneMaterial) {
        List<Group> groups = new ArrayList<>();
        for (ModelCopy copy : copies) {
            for (Piece piece : pieces(assets, copy.model())) {
                Group group = find(groups, piece, oneMaterial);
                group.pieces.add(piece);
                group.poses.add(copy.pose());
                group.vertices += piece.count();
                group.indices += piece.indices.length;
            }
        }
        if (groups.isEmpty()) {
            throw new IllegalArgumentException("Model \"" + id + "\": nothing to merge has triangles");
        }
        Model model = new Model();
        Node node = new Node();
        node.id = id;
        for (Group group : groups) {
            MeshPart part = mesh(id + "." + node.parts.size, group);
            model.meshes.add(part.mesh);
            model.manageDisposable(part.mesh);
            model.meshParts.add(part);
            if (!model.materials.contains(group.material, true)) {
                model.materials.add(group.material);
            }
            node.parts.add(new NodePart(part, group.material));
        }
        model.nodes.add(node);
        model.calculateTransforms();
        SceneModel scene = new SceneModel();
        scene.name = id;
        scene.model = model;
        SceneAsset asset = new SceneAsset();
        asset.scene = scene;
        asset.scenes = new Array<>(new SceneModel[] {scene});
        asset.animations = new Array<>();
        return new Merged(asset, model);
    }

    private static Group find(List<Group> groups, Piece piece, boolean oneMaterial) {
        for (int i = groups.size() - 1; i >= 0; i--) {
            Group g = groups.get(i);
            if (g.vertices + piece.count() <= ModelPartMerger.MAX_VERTICES && g.layout.equals(piece.layout)
                    && (oneMaterial || same(g.material, piece.material))) {
                return g;
            }
        }
        Group made = new Group(piece);
        groups.add(made);
        return made;
    }

    private static boolean same(Material a, Material b) {
        return a == b || a.size() == b.size() && a.compareTo(b) == 0;
    }

    private List<Piece> pieces(Assets assets, String id) {
        SceneAsset asset = ModelNodes.loaded(assets, id);
        List<Piece> pieces = read.get(asset);
        if (pieces == null) {
            pieces = new ArrayList<>();
            for (Node root : asset.scene.model.nodes) {
                read(id, root, new Matrix4(), pieces);
            }
            read.put(asset, pieces);
        }
        return pieces;
    }

    private static void read(String id, Node node, Matrix4 parent, List<Piece> out) {
        Matrix4 pose = new Matrix4(parent).mul(new Matrix4().set(node.translation, node.rotation, node.scale));
        for (NodePart part : node.parts) {
            if (part.invBoneBindTransforms != null) {
                throw new IllegalArgumentException("'" + id + "' has a skeleton and cannot be merged with others");
            }
            if (part.meshPart.primitiveType == GL20.GL_TRIANGLES && part.meshPart.size > 0) {
                out.add(piece(part, pose));
            }
        }
        for (Node child : node.getChildren()) {
            read(id, child, pose, out);
        }
    }

    private static Piece piece(NodePart part, Matrix4 pose) {
        Mesh mesh = part.meshPart.mesh;
        VertexAttributes layout = mesh.getVertexAttributes();
        int stride = layout.vertexSize / 4;
        float[] all = new float[mesh.getNumVertices() * stride];
        mesh.getVertices(all);
        int size = part.meshPart.size;
        short[] numbers = null;
        if (mesh.getNumIndices() > 0) {
            numbers = new short[size];
            mesh.getIndices(part.meshPart.offset, size, numbers, 0);
        }
        int[] now = new int[mesh.getNumVertices()];
        Arrays.fill(now, -1);
        float[] vertices = new float[Math.min(size, mesh.getNumVertices()) * stride];
        int[] indices = new int[size];
        int count = 0;
        boolean mirrored = pose.det3x3() < 0f;
        for (int i = 0; i < size; i++) {
            int from = mirrored ? i - i % 3 + 2 - i % 3 : i;
            int old = numbers == null ? part.meshPart.offset + from : numbers[from] & 0xffff;
            if (now[old] < 0) {
                System.arraycopy(all, old * stride, vertices, count * stride, stride);
                now[old] = count++;
            }
            indices[i] = now[old];
        }
        vertices = Arrays.copyOf(vertices, count * stride);
        move(vertices, 0, count, layout, pose);
        return new Piece(vertices, indices, layout, part.material);
    }

    /** Moves positions, and turns normals and tangents, of {@code count} vertices. */
    private static void move(float[] vertices, int first, int count, VertexAttributes layout, Matrix4 pose) {
        int stride = layout.vertexSize / 4;
        Matrix3 normals = new Matrix3().set(pose).inv().transpose();
        Vector3 v = new Vector3();
        for (VertexAttribute a : layout) {
            boolean position = a.usage == VertexAttributes.Usage.Position;
            boolean normal = a.usage == VertexAttributes.Usage.Normal;
            if (a.type != GL20.GL_FLOAT || a.numComponents < 3
                    || !position && !normal && a.usage != VertexAttributes.Usage.Tangent) {
                continue;
            }
            for (int i = 0, o = first * stride + a.offset / 4; i < count; i++, o += stride) {
                v.set(vertices[o], vertices[o + 1], vertices[o + 2]);
                if (position) {
                    v.mul(pose);
                } else if (normal) {
                    v.mul(normals).nor();
                } else {
                    v.rot(pose).nor();
                }
                vertices[o] = v.x;
                vertices[o + 1] = v.y;
                vertices[o + 2] = v.z;
            }
        }
    }

    private static MeshPart mesh(String id, Group group) {
        int stride = group.layout.vertexSize / 4;
        float[] vertices = new float[group.vertices * stride];
        short[] indices = new short[group.indices];
        int vertex = 0;
        int index = 0;
        for (int i = 0; i < group.pieces.size(); i++) {
            Piece piece = group.pieces.get(i);
            System.arraycopy(piece.vertices, 0, vertices, vertex * stride, piece.vertices.length);
            move(vertices, vertex, piece.count(), group.layout, group.poses.get(i));
            for (int number : piece.indices) {
                indices[index++] = (short) (vertex + number);
            }
            vertex += piece.count();
        }
        Mesh mesh = new Mesh(true, group.vertices, group.indices, group.layout);
        mesh.setVertices(vertices);
        mesh.setIndices(indices);
        MeshPart part = new MeshPart(id, mesh, 0, group.indices, GL20.GL_TRIANGLES);
        MadeModel.bounds(part, vertices, group.vertices, stride,
                group.layout.findByUsage(VertexAttributes.Usage.Position).offset / 4);
        return part;
    }
}
