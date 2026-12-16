package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.assets.Assets;
import dev.ember3d.assets.ModelGeometry;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.mgsx.gltf.scene3d.scene.SceneAsset;

/** Copies the triangles of a loaded model out of its meshes (F3-060); the work behind {@link ModelGeometry}. */
public final class ModelTriangles {

    private final FloatArray vertices = new FloatArray();
    private final IntArray indices = new IntArray();
    private final Vector3 point = new Vector3();

    private ModelTriangles() {
    }

    /** @throws IllegalArgumentException if the asset is not a loaded model or its meshes cannot be read */
    public static ModelGeometry read(Assets assets, String modelId) {
        SceneAsset asset = ModelNodes.loaded(assets, modelId);
        ModelTriangles out = new ModelTriangles();
        try {
            for (Node root : asset.scene.model.nodes) {
                out.add(root, new Matrix4());
            }
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("The meshes of '" + modelId + "' cannot be read: " + e.getMessage(), e);
        }
        return out.geometry(null);
    }

    /** One node's own meshes in its own space. */
    public static ModelGeometry read(Assets assets, String modelId, String nodeName) {
        SceneAsset asset = ModelNodes.loaded(assets, modelId);
        List<String> names = new ArrayList<>();
        Node node = find(asset.scene.model.nodes, nodeName, names);
        if (node == null) {
            throw new IllegalArgumentException("'" + modelId + "' has no node \"" + nodeName + "\" with a mesh; it has "
                    + names);
        }
        ModelTriangles out = new ModelTriangles();
        try {
            out.parts(node, new Matrix4());
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("The meshes of '" + modelId + "', node \"" + nodeName
                    + "\" cannot be read: " + e.getMessage(), e);
        }
        if (out.indices.size == 0) {
            throw new IllegalArgumentException("'" + modelId + "', node \"" + nodeName + "\" has no triangles");
        }
        return out.geometry(nodeName);
    }

    /** Every node with triangles, each in the model's space. */
    public static List<ModelGeometry> readNodes(Assets assets, String modelId) {
        SceneAsset asset = ModelNodes.loaded(assets, modelId);
        List<ModelGeometry> out = new ArrayList<>();
        try {
            for (Node root : asset.scene.model.nodes) {
                each(root, new Matrix4(), out);
            }
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("The meshes of '" + modelId + "' cannot be read: " + e.getMessage(), e);
        }
        return out;
    }

    private static void each(Node node, Matrix4 parent, List<ModelGeometry> out) {
        Matrix4 world = pose(node, parent);
        ModelTriangles own = new ModelTriangles();
        own.parts(node, world);
        if (own.indices.size > 0) {
            out.add(own.geometry(node.id));
        }
        for (Node child : node.getChildren()) {
            each(child, world, out);
        }
    }

    /** The node of this name that has a mesh; {@code names} gets those passed on the way. */
    private static Node find(Iterable<Node> nodes, String name, List<String> names) {
        for (Node node : nodes) {
            if (node.parts.size > 0) {
                if (node.id.equals(name)) {
                    return node;
                }
                names.add(node.id);
            }
            Node found = find(node.getChildren(), name, names);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private ModelGeometry geometry(String node) {
        return new ModelGeometry(vertices.toArray(), indices.toArray(), node);
    }

    private static Matrix4 pose(Node node, Matrix4 parent) {
        return new Matrix4(parent).mul(new Matrix4().set(node.translation, node.rotation, node.scale));
    }

    private void add(Node node, Matrix4 parent) {
        Matrix4 world = pose(node, parent);
        parts(node, world);
        for (Node child : node.getChildren()) {
            add(child, world);
        }
    }

    private void parts(Node node, Matrix4 world) {
        for (NodePart part : node.parts) {
            // The vertices of a skinned part are in the skin's bind space; its node's transform does not apply.
            add(part.meshPart, part.invBoneBindTransforms == null ? world : new Matrix4());
        }
    }

    private void add(MeshPart part, Matrix4 transform) {
        if (part.primitiveType != GL20.GL_TRIANGLES) {
            return;   // lines and points have no surface
        }
        Mesh mesh = part.mesh;
        VertexAttribute position = mesh.getVertexAttribute(VertexAttributes.Usage.Position);
        int stride = mesh.getVertexSize() / 4;
        float[] data = new float[mesh.getNumVertices() * stride];
        mesh.getVertices(data);
        int[] used = new int[part.size];
        if (mesh.getNumIndices() > 0) {
            short[] source = new short[part.size];
            mesh.getIndices(part.offset, part.size, source, 0);
            for (int i = 0; i < used.length; i++) {
                used[i] = source[i] & 0xffff;
            }
        } else {
            for (int i = 0; i < used.length; i++) {
                used[i] = part.offset + i;
            }
        }
        int[] copied = new int[mesh.getNumVertices()];   // where a vertex went, so shared ones are copied once
        Arrays.fill(copied, -1);
        boolean mirrored = transform.det3x3() < 0f;
        for (int i = 0; i + 2 < used.length; i += 3) {
            for (int k = 0; k < 3; k++) {
                int v = used[i + (mirrored ? 2 - k : k)];
                if (copied[v] < 0) {
                    copied[v] = vertices.size / 3;
                    int o = v * stride + position.offset / 4;
                    point.set(data[o], data[o + 1], data[o + 2]).mul(transform);
                    vertices.add(point.x, point.y, point.z);
                }
                indices.add(copied[v]);
            }
        }
    }
}
