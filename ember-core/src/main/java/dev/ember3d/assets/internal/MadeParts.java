package dev.ember3d.assets.internal;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.MeshData;
import java.util.List;
import net.mgsx.gltf.data.GLTF;
import net.mgsx.gltf.data.GLTFExtras;
import net.mgsx.gltf.data.material.GLTFMaterial;
import net.mgsx.gltf.scene3d.attributes.PBRFloatAttribute;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneModel;

/** A model made from code that does not change (F3-170): one GL mesh with a part for each material. */
final class MadeParts implements Made {

    private final SceneAsset asset = new SceneAsset();
    private final Model model = new Model();

    MadeParts(String id, List<MeshData> parts) {
        if (parts.isEmpty()) {
            throw new IllegalArgumentException("Model \"" + id + "\" needs at least one mesh");
        }
        int vertices = 0;
        int indices = 0;
        for (MeshData part : parts) {
            part.check(id);
            vertices += part.vertexCount;
            indices += part.indexCount;
        }
        if (vertices > 65_536) {
            throw new IllegalArgumentException("Model \"" + id + "\" has " + vertices + " vertices, more than 65,536");
        }
        Mesh mesh = new Mesh(true, vertices, indices, VertexAttribute.Position(), VertexAttribute.Normal(),
                VertexAttribute.ColorUnpacked(), VertexAttribute.TexCoords(0));
        int stride = mesh.getVertexSize() / 4;
        float[] v = new float[vertices * stride];
        short[] n = new short[indices];
        model.meshes.add(mesh);
        model.manageDisposable(mesh);
        Node node = new Node();
        node.id = id;
        model.nodes.add(node);
        GLTF data = new GLTF();
        data.materials = new Array<>();
        int vertex = 0;
        int index = 0;
        for (int i = 0; i < parts.size(); i++) {
            MeshData part = parts.get(i);
            for (int j = 0; j < part.vertexCount; j++) {
                int o = (vertex + j) * stride;
                System.arraycopy(part.positions, j * 3, v, o, 3);
                System.arraycopy(part.normals, j * 3, v, o + 3, 3);
                System.arraycopy(part.colours, j * 4, v, o + 6, 4);
                if (part.uvs != null) {
                    System.arraycopy(part.uvs, j * 2, v, o + 10, 2);
                }
            }
            for (int j = 0; j < part.indexCount; j++) {
                n[index + j] = (short) (vertex + (part.indices[j] & 0xffff));
            }
            Material material = new Material(id + " " + i);
            material.set(PBRFloatAttribute.createMetallic(0f), PBRFloatAttribute.createRoughness(1f));
            model.materials.add(material);
            data.materials.add(named(material.id, part.material));
            MeshPart drawn = new MeshPart(material.id, mesh, index, part.indexCount, GL20.GL_TRIANGLES);
            MadeModel.bounds(drawn, part.positions, part.vertexCount, 3, 0);
            model.meshParts.add(drawn);
            node.parts.add(new NodePart(drawn, material));
            vertex += part.vertexCount;
            index += part.indexCount;
        }
        mesh.setVertices(v);
        mesh.setIndices(n);
        model.calculateTransforms();
        SceneModel scene = new SceneModel();
        scene.name = id;
        scene.model = model;
        asset.scene = scene;
        asset.scenes = new Array<>(new SceneModel[] {scene});
        asset.animations = new Array<>();
        asset.data = data;
    }

    /** What a file's material says to name one of the project's: {@code {"ember": {"material": ...}}}. */
    private static GLTFMaterial named(String name, String material) {
        GLTFMaterial out = new GLTFMaterial();
        out.name = name;
        if (material != null) {
            JsonValue ember = new JsonValue(JsonValue.ValueType.object);
            ember.addChild("material", new JsonValue(material));
            out.extras = new GLTFExtras();
            out.extras.value = new JsonValue(JsonValue.ValueType.object);
            out.extras.value.addChild("ember", ember);
        }
        return out;
    }

    @Override
    public SceneAsset asset() {
        return asset;
    }

    @Override
    public void dispose() {
        model.dispose();
    }
}
