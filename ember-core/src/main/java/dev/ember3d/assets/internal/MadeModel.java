package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import dev.ember3d.assets.MeshData;
import net.mgsx.gltf.scene3d.attributes.PBRFloatAttribute;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneModel;

/**
 * A model made from code (F3-078): one node with one part over one dynamic GL mesh of positions, normals, colours and
 * optional texture coordinates, wrapped as a {@link SceneAsset} so the render pass draws it like a loaded model. Its
 * own material is matte (metallic 0, roughness 1): glTF's defaults are fully metallic, which draws black without a sky
 * picture to reflect.
 */
final class MadeModel implements Made {

    /** GL meshes made since start; tests count them to see that a pool is reused. */
    private static int meshesMade;

    final SceneAsset asset;
    private final Model model;
    private final Mesh mesh;
    private final MeshPart part;
    private final float[] vertices;
    private final int vertexCount;
    private final int indexCount;
    private final boolean uvs;
    private final int stride;

    MadeModel(String id, MeshData data) {
        data.check(id);
        vertexCount = data.vertexCount;
        indexCount = data.indexCount;
        uvs = data.uvs != null;
        mesh = uvs
                ? new Mesh(false, vertexCount, indexCount, VertexAttribute.Position(), VertexAttribute.Normal(),
                        VertexAttribute.ColorUnpacked(), VertexAttribute.TexCoords(0))
                : new Mesh(false, vertexCount, indexCount, VertexAttribute.Position(), VertexAttribute.Normal(),
                        VertexAttribute.ColorUnpacked());
        meshesMade++;
        stride = mesh.getVertexSize() / 4;
        vertices = new float[vertexCount * stride];
        model = new Model();
        model.meshes.add(mesh);
        model.manageDisposable(mesh);
        part = new MeshPart(id, mesh, 0, indexCount, GL20.GL_TRIANGLES);
        model.meshParts.add(part);
        Material material = new Material(id);
        material.set(PBRFloatAttribute.createMetallic(0f), PBRFloatAttribute.createRoughness(1f));
        model.materials.add(material);
        Node node = new Node();
        node.id = id;
        node.parts.add(new NodePart(part, material));
        model.nodes.add(node);
        model.calculateTransforms();
        write(data);
        SceneModel scene = new SceneModel();
        scene.name = id;
        scene.model = model;
        asset = new SceneAsset();
        asset.scene = scene;
        asset.scenes = new com.badlogic.gdx.utils.Array<>(new SceneModel[] {scene});
        asset.animations = new com.badlogic.gdx.utils.Array<>();
    }

    /** Whether {@code data} has the made counts and attributes. */
    String mismatch(MeshData data) {
        if (data.vertexCount != vertexCount || data.indexCount != indexCount) {
            return "made with " + vertexCount + " vertices and " + indexCount + " indices, given " + data.vertexCount
                    + " and " + data.indexCount;
        }
        if ((data.uvs != null) != uvs) {
            return uvs ? "made with texture coordinates, given none" : "made without texture coordinates, given some";
        }
        return null;
    }

    /** Interleaves {@code data} and uploads it; allocates nothing. */
    void write(MeshData data) {
        float[] p = data.positions;
        float[] n = data.normals;
        float[] c = data.colours;
        float[] t = data.uvs;
        for (int i = 0, o = 0; i < vertexCount; i++, o += stride) {
            vertices[o] = p[i * 3];
            vertices[o + 1] = p[i * 3 + 1];
            vertices[o + 2] = p[i * 3 + 2];
            vertices[o + 3] = n[i * 3];
            vertices[o + 4] = n[i * 3 + 1];
            vertices[o + 5] = n[i * 3 + 2];
            vertices[o + 6] = c[i * 4];
            vertices[o + 7] = c[i * 4 + 1];
            vertices[o + 8] = c[i * 4 + 2];
            vertices[o + 9] = c[i * 4 + 3];
            if (t != null) {
                vertices[o + 10] = t[i * 2];
                vertices[o + 11] = t[i * 2 + 1];
            }
        }
        mesh.setVertices(vertices, 0, vertexCount * stride);
        mesh.setIndices(data.indices, 0, indexCount);
        bounds(part, p, vertexCount, 3, 0);
    }

    /**
     * The part's bounds from the positions. {@code MeshPart.update()} would read them back from the GL buffer through
     * every index, which took tens of milliseconds for a ground area on the phone.
     */
    static void bounds(MeshPart part, float[] p, int count, int stride, int offset) {
        float minX = Float.POSITIVE_INFINITY;
        float minY = Float.POSITIVE_INFINITY;
        float minZ = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY;
        float maxY = Float.NEGATIVE_INFINITY;
        float maxZ = Float.NEGATIVE_INFINITY;
        for (int i = offset; i < count * stride; i += stride) {
            minX = Math.min(minX, p[i]);
            maxX = Math.max(maxX, p[i]);
            minY = Math.min(minY, p[i + 1]);
            maxY = Math.max(maxY, p[i + 1]);
            minZ = Math.min(minZ, p[i + 2]);
            maxZ = Math.max(maxZ, p[i + 2]);
        }
        part.center.set((minX + maxX) / 2f, (minY + maxY) / 2f, (minZ + maxZ) / 2f);
        part.halfExtents.set((maxX - minX) / 2f, (maxY - minY) / 2f, (maxZ - minZ) / 2f);
        part.radius = part.halfExtents.len();
    }

    @Override
    public SceneAsset asset() {
        return asset;
    }

    @Override
    public void dispose() {
        model.dispose();
    }

    static int meshesMade() {
        return meshesMade;
    }
}
