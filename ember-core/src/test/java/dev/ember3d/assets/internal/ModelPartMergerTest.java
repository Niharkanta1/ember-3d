package dev.ember3d.assets.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.Model;
import com.badlogic.gdx.graphics.g3d.model.Animation;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodeAnimation;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ArrayMap;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.HeadlessGdx;
import java.util.ArrayList;
import java.util.List;
import net.mgsx.gltf.data.GLTF;
import net.mgsx.gltf.data.GLTFExtras;
import net.mgsx.gltf.data.scene.GLTFNode;
import net.mgsx.gltf.scene3d.scene.SceneAsset;
import net.mgsx.gltf.scene3d.scene.SceneModel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Model part merging (F3-024) on models built in code. */
class ModelPartMergerTest {

    private static final VertexAttributes RIGID = new VertexAttributes(VertexAttribute.Position(),
            VertexAttribute.Normal());
    private static final VertexAttributes SKINNED = new VertexAttributes(VertexAttribute.Position(),
            VertexAttribute.Normal(), VertexAttribute.BoneWeight(0));

    private final Material material = new Material("m");
    private final Material other = new Material("other");
    private SceneAsset asset;
    private Node root;
    private Node joint0;
    private Node joint1;

    @BeforeEach
    void setUp() {
        HeadlessGdx.install();
        root = node("armature", null);
        joint0 = node("j0", root);
        joint1 = node("j1", joint0);
        joint1.translation.set(1f, 0f, 0f);
        Model model = new Model();
        model.nodes.add(root);
        SceneModel scene = new SceneModel();
        scene.model = model;
        asset = new SceneAsset();
        asset.scenes = Array.with(scene);
        asset.scene = scene;
        asset.meshes = new Array<>();
        asset.animations = new Array<>();
    }

    @AfterEach
    void tearDown() {
        HeadlessGdx.clear();
    }

    @Test
    void skinnedPartsWithTheSameMaterialAndSkinBecomeOne() {
        Node a = node("a", root);
        Node b = node("b", root);
        a.parts.add(skinned(triangle(0f), material));
        b.parts.add(skinned(triangle(5f), material));

        assertThat(ModelPartMerger.merge(asset, "test.glb")).isEqualTo(1);

        assertThat(parts()).hasSize(1);
        NodePart merged = a.parts.first();
        assertThat(b.parts.size).isZero();
        assertThat(merged.meshPart.mesh.getNumVertices()).isEqualTo(6);
        assertThat(merged.meshPart.size).isEqualTo(6);
        assertThat(merged.meshPart.primitiveType).isEqualTo(GL20.GL_TRIANGLES);
        assertThat(merged.bones).hasSize(2);
        assertThat(merged.invBoneBindTransforms.getKeyAt(1) == joint1).isTrue();
        assertThat(merged.material == material).isTrue();
        // the lists hold exactly the meshes and parts in use
        assertThat(asset.meshes).containsExactly(merged.meshPart.mesh);
        assertThat(asset.scene.model.meshes).containsExactly(merged.meshPart.mesh);
        assertThat(asset.scene.model.meshParts).containsExactly(merged.meshPart);
        assertThat(asset.scene.model.materials).containsExactly(material);
        // the second part's vertices follow the first's
        float[] v = vertices(merged.meshPart.mesh);
        assertThat(v[3 * 8]).isEqualTo(5f);
    }

    @Test
    void differentMaterialsSkinsOrNodesStaySeparate() {
        Node a = node("a", root);
        Node b = node("b", root);
        Node c = node("c", root);
        Node d = node("d", root);
        a.parts.add(skinned(triangle(0f), material));
        b.parts.add(skinned(triangle(1f), other));
        NodePart otherSkin = skinned(triangle(2f), material);
        otherSkin.invBoneBindTransforms.getValueAt(0).translate(1f, 0f, 0f);
        c.parts.add(otherSkin);
        Node e = node("e", null);
        asset.scene.model.nodes.add(e);
        d.parts.add(rigid(triangle(3f), material));
        e.parts.add(rigid(triangle(4f), material));

        assertThat(ModelPartMerger.merge(asset, "test.glb")).isZero();
        assertThat(parts()).hasSize(5);
    }

    @Test
    void rigidPartsInOneNodeWithOneMaterialMerge() {
        Node a = node("a", null);
        asset.scene.model.nodes.add(a);
        a.parts.add(rigid(triangle(0f), material));
        a.parts.add(rigid(triangle(1f), material));
        a.parts.add(rigid(triangle(2f), other));

        assertThat(ModelPartMerger.merge(asset, "test.glb")).isEqualTo(1);
        assertThat(a.parts.size).isEqualTo(2);
        assertThat(a.parts.get(0).meshPart.mesh.getNumVertices()).isEqualTo(6);
        assertThat(a.parts.get(0).bones).isNull();
        assertThat(a.parts.get(1).material == other).isTrue();
    }

    @Test
    void aRigidPartUnderAJointJoinsTheSkinWithWeightOne() {
        Node body = node("body", root);
        body.parts.add(skinned(triangle(0f), material));
        Node helmet = node("helmet", joint1);
        helmet.translation.set(0f, 2f, 0f);
        helmet.parts.add(rigid(triangle(0f), material));

        assertThat(ModelPartMerger.merge(asset, "test.glb")).isEqualTo(1);

        assertThat(helmet.parts.size).isZero();
        NodePart merged = body.parts.first();
        float[] v = vertices(merged.meshPart.mesh);
        int stride = SKINNED.vertexSize / 4;
        // the helmet's first vertex (0, 0, 0) sat at joint1 (1, 0, 0) + (0, 2, 0); in bind space it is there
        int o = 3 * stride;
        assertThat(new Vector3(v[o], v[o + 1], v[o + 2])).isEqualTo(new Vector3(1f, 2f, 0f));
        assertThat(v[o + 6]).isEqualTo(1f);   // joint 1
        assertThat(v[o + 7]).isEqualTo(1f);   // weight 1
        // skinned with the rest pose (bone = joint global x inverse bind) it lands where the rigid part was drawn
        root.calculateTransforms(true);
        Matrix4 bone = new Matrix4(joint1.globalTransform).mul(merged.invBoneBindTransforms.getValueAt(1));
        Vector3 drawn = new Vector3(v[o], v[o + 1], v[o + 2]).mul(bone);
        Vector3 rigid = new Vector3(0f, 0f, 0f).mul(new Matrix4(joint1.globalTransform)
                .translate(0f, 2f, 0f));
        assertThat(drawn.dst(rigid)).isCloseTo(0f, within(1e-5f));
        assertThat(v[o + 5]).isCloseTo(1f, within(1e-5f));   // the normal (0, 0, 1) is unchanged
    }

    @Test
    void aRigidPartIsNotConvertedWhenItsPathIsAnimated() {
        Node body = node("body", root);
        body.parts.add(skinned(triangle(0f), material));
        Node helmet = node("helmet", joint1);
        helmet.parts.add(rigid(triangle(0f), material));
        Animation spin = new Animation();
        NodeAnimation na = new NodeAnimation();
        na.node = helmet;
        spin.nodeAnimations.add(na);
        asset.animations.add(spin);

        assertThat(ModelPartMerger.merge(asset, "test.glb")).isZero();
        assertThat(helmet.parts.size).isEqualTo(1);
    }

    @Test
    void keepPartsLeavesTheNodeAndItsChildrenAlone() {
        Node a = node("a", root);
        Node b = node("b", root);
        Node c = node("c", b);
        a.parts.add(skinned(triangle(0f), material));
        b.parts.add(skinned(triangle(1f), material));
        c.parts.add(skinned(triangle(2f), material));
        asset.data = new GLTF();
        asset.data.nodes = new Array<>();
        GLTFNode gb = new GLTFNode();
        gb.name = "b";
        gb.extras = new GLTFExtras();
        gb.extras.value = new JsonReader().parse("{\"keepParts\": true}");
        asset.data.nodes.add(gb);

        assertThat(ModelPartMerger.merge(asset, "test.glb")).isZero();
        assertThat(parts()).hasSize(3);
    }

    @Test
    void aGroupIsSplitBeforeItGoesOver65535Vertices() {
        Node a = node("a", null);
        asset.scene.model.nodes.add(a);
        a.parts.add(rigid(soup(39999), material));
        a.parts.add(rigid(soup(39999), material));
        a.parts.add(rigid(triangle(0f), material));

        assertThat(ModelPartMerger.merge(asset, "test.glb")).isEqualTo(1);
        assertThat(a.parts.size).isEqualTo(2);
        for (NodePart part : a.parts) {
            assertThat(part.meshPart.mesh.getNumVertices()).isLessThanOrEqualTo(ModelPartMerger.MAX_VERTICES);
        }
    }

    // --- helpers

    private static Node node(String id, Node parent) {
        Node n = new Node();
        n.id = id;
        if (parent != null) {
            parent.addChild(n);
        }
        return n;
    }

    /** One triangle at x = {@code x}: positions and normals (0, 0, 1), indexed. */
    private static float[] triangle(float x) {
        return new float[] {x, 0, 0, 0, 0, 1, x + 1, 0, 0, 0, 0, 1, x, 1, 0, 0, 0, 1};
    }

    /** {@code count} unindexed vertices (count / 3 triangles). */
    private static float[] soup(int count) {
        float[] v = new float[count * 6];
        for (int i = 0; i < count; i++) {
            v[i * 6] = i;
            v[i * 6 + 5] = 1f;
        }
        return v;
    }

    private NodePart rigid(float[] positionsAndNormals, Material m) {
        int count = positionsAndNormals.length / 6;
        Mesh mesh;
        if (count == 3) {
            mesh = new Mesh(true, 3, 3, RIGID);
            mesh.setVertices(positionsAndNormals);
            mesh.setIndices(new short[] {0, 1, 2});
        } else {
            mesh = new Mesh(true, count, 0, RIGID);
            mesh.setVertices(positionsAndNormals);
        }
        asset.meshes.add(mesh);
        NodePart part = new NodePart(new MeshPart("p" + asset.meshes.size, mesh, 0, count, GL20.GL_TRIANGLES), m);
        return part;
    }

    /** A skinned triangle on joint 0, with the default skin (j0, j1; identity inverse binds except j1's). */
    private NodePart skinned(float[] positionsAndNormals, Material m) {
        float[] v = new float[3 * 8];
        for (int i = 0; i < 3; i++) {
            System.arraycopy(positionsAndNormals, i * 6, v, i * 8, 6);
            v[i * 8 + 7] = 1f;
        }
        Mesh mesh = new Mesh(true, 3, 3, SKINNED);
        mesh.setVertices(v);
        mesh.setIndices(new short[] {0, 1, 2});
        asset.meshes.add(mesh);
        NodePart part = new NodePart(new MeshPart("s" + asset.meshes.size, mesh, 0, 3, GL20.GL_TRIANGLES), m);
        part.invBoneBindTransforms = new ArrayMap<>();
        part.invBoneBindTransforms.put(joint0, new Matrix4());
        part.invBoneBindTransforms.put(joint1, new Matrix4().setToTranslation(-1f, 0f, 0f));
        part.bones = new Matrix4[] {new Matrix4(), new Matrix4()};
        return part;
    }

    private List<NodePart> parts() {
        List<NodePart> out = new ArrayList<>();
        for (Node n : asset.scene.model.nodes) {
            collect(n, out);
        }
        return out;
    }

    private static void collect(Node n, List<NodePart> out) {
        for (NodePart p : n.parts) {
            out.add(p);
        }
        for (Node c : n.getChildren()) {
            collect(c, out);
        }
    }

    private static float[] vertices(Mesh mesh) {
        float[] v = new float[mesh.getNumVertices() * mesh.getVertexSize() / 4];
        mesh.getVertices(v);
        return v;
    }
}
