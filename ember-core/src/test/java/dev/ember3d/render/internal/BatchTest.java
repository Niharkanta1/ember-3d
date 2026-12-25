package dev.ember3d.render.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.g3d.Material;
import com.badlogic.gdx.graphics.g3d.ModelInstance;
import com.badlogic.gdx.graphics.g3d.model.MeshPart;
import com.badlogic.gdx.graphics.g3d.model.Node;
import com.badlogic.gdx.graphics.g3d.model.NodePart;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.HeadlessGdx;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.render.Model;
import dev.ember3d.render.Outline;
import dev.ember3d.render.QualityTier;
import java.util.HashMap;
import java.util.Map;
import net.mgsx.gltf.scene3d.scene.Scene;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Fixed models joined into one mesh (F3-159, criteria 4 and 5). */
class BatchTest {

    private final World world = new World(true);
    private final IntArray entities = new IntArray();
    private final Map<String, WorldPass.Drawn> templates = new HashMap<>();
    private Object room;
    private MaterialLibrary library;
    private FixedBatches batches;

    @BeforeEach
    void setUp() {
        HeadlessGdx.install();
        library = new MaterialLibrary(QualityTier.SEMIREALISTIC, false);
        batches = new FixedBatches((entity, model) -> templates.computeIfAbsent(model.asset, this::triangle),
                (x, y, z) -> x > 4f ? room : null);
    }

    @AfterEach
    void tearDown() {
        HeadlessGdx.clear();
    }

    /** One triangle in the plane of X and Y, facing Z. */
    private WorldPass.Drawn triangle(String asset) {
        Mesh mesh = new Mesh(true, 3, 3, VertexAttribute.Position(), VertexAttribute.Normal());
        mesh.setVertices(new float[] {0f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 0f, 1f});
        mesh.setIndices(new short[] {0, 1, 2});
        Material material = new Material(asset);
        EmberMaterialAttribute a = new EmberMaterialAttribute();
        a.entry = library.entry(asset.equals("model.grass") ? "ember.grass"
                : asset.equals("model.b") ? "ember.unlit" : "ember.pbr");
        material.set(a);
        Node node = new Node();
        node.parts.add(new NodePart(new MeshPart("part", mesh, 0, 3, GL20.GL_TRIANGLES), material));
        ModelInstance instance = new ModelInstance(new com.badlogic.gdx.graphics.g3d.Model());
        instance.nodes.add(node);
        return new WorldPass.Drawn(new Scene(instance, false));
    }

    private int fixed(String asset, float x, float y, float z) {
        int e = world.create();
        Transform t = new Transform();
        t.position.set(x, y, z);
        world.add(e, t);
        Model m = new Model(asset);
        m.fixed = true;
        world.add(e, m);
        entities.add(e);
        return e;
    }

    /** One frame; how many of the entities are drawn by themselves. */
    private int frame() {
        batches.beginFrame(world, entities);
        int single = 0;
        for (int i = 0; i < entities.size; i++) {
            Model m = world.get(entities.get(i), Model.class);
            single += m.fixed && batches.holds(world, entities.get(i), m) ? 0 : 1;
        }
        batches.endFrame();
        return single;
    }

    private Vector3 corner(int batch, int index) {
        FixedBatches.Batch b = batches.batches().get(batch);
        short[] indices = new short[b.mesh.getNumIndices()];
        b.mesh.getIndices(indices);
        float[] v = new float[3];
        b.mesh.getVertices((indices[index] & 0xffff) * 6, 3, v);
        return new Vector3(v).mul(b.drawn.scene.modelInstance.transform);
    }

    @Test
    void modelsOfOneMaterialInOneCellBecomeOneMesh() {
        fixed("model.a", 1f, 0f, 1f);
        int second = fixed("model.a", 3f, 2f, 1f);
        world.get(second, Transform.class).scale.set(2f, 2f, 2f);
        fixed("model.a", 100f, 0f, 0f);   // alone in its cell
        fixed("model.b", 1f, 0f, 2f);     // alone with its material

        assertThat(frame()).isEqualTo(2);

        assertThat(batches.batches().size).isEqualTo(1);
        assertThat(batches.members()).isEqualTo(2);
        assertThat(corner(0, 1)).isEqualTo(new Vector3(2f, 0f, 1f));
        assertThat(corner(0, 4)).isEqualTo(new Vector3(5f, 2f, 1f));
        ModelLights sphere = batches.batches().first().drawn.lights;
        assertThat(sphere.x).isCloseTo(3f, within(1e-4f));
        assertThat(sphere.radius).isCloseTo((float) Math.sqrt(4f + 4f), within(1e-3f));
    }

    @Test
    void aMirroredModelKeepsItsFrontOutside() {
        fixed("model.a", 0f, 0f, 0f);
        world.get(fixed("model.a", 5f, 0f, 0f), Transform.class).scale.x = -1f;
        frame();
        Vector3 a = corner(0, 3);
        Vector3 facing = corner(0, 4).sub(a).crs(corner(0, 5).sub(a));
        assertThat(facing.z).as("counter-clockwise from the front, as before").isPositive();
    }

    @Test
    void oneThatMovesLeavesItsMeshAndStaysOut() {
        fixed("model.a", 0f, 0f, 0f);
        int mover = fixed("model.a", 1f, 0f, 0f);
        fixed("model.a", 2f, 0f, 0f);
        assertThat(frame()).isZero();

        world.get(mover, Transform.class).position.x = 1.5f;

        assertThat(frame()).as("drawn by itself in the same frame").isEqualTo(1);
        assertThat(corner(0, 3)).as("its triangle is a point now").isEqualTo(corner(0, 4)).isEqualTo(corner(0, 5));
        assertThat(corner(0, 6).x).as("the others stay").isEqualTo(2f);
        assertThat(frame()).as("and it is not joined again").isEqualTo(1);
        assertThat(batches.members()).isEqualTo(2);
    }

    @Test
    void whatIsHiddenChangedOrDestroyedLeavesToo() {
        int hidden = fixed("model.a", 0f, 0f, 0f);
        int outlined = fixed("model.a", 1f, 0f, 0f);
        int gone = fixed("model.a", 2f, 0f, 0f);
        fixed("model.a", 3f, 0f, 0f);
        frame();
        world.get(hidden, Model.class).visible = false;
        world.add(outlined, new Outline());
        world.destroy(gone);
        entities.removeValue(gone);

        assertThat(frame()).isEqualTo(2);
        assertThat(batches.members()).isEqualTo(1);
        assertThat(batches.batches().size).isEqualTo(1);
    }

    @Test
    void whatComesLaterIsJoinedToo() {
        fixed("model.a", 0f, 0f, 0f);
        assertThat(frame()).isEqualTo(1);
        int later = fixed("model.a", 1f, 0f, 0f);
        world.get(later, Model.class).fixed = false;
        assertThat(frame()).isEqualTo(2);
        world.get(later, Model.class).fixed = true;
        frame();   // it is seen here
        assertThat(frame()).isZero();
    }

    @Test
    void whatNeedsADrawOfItsOwnIsLeftAlone() {
        room = "a room";
        fixed("model.a", 3f, 0f, 0f);
        fixed("model.a", 5f, 0f, 0f);         // in the room
        fixed("model.grass", 0f, 0f, 0f);     // its corners move by their place in the model
        fixed("model.grass", 1f, 0f, 0f);
        world.get(fixed("model.a", 2f, 0f, 0f), Model.class).tint.r = 0.5f;
        assertThat(frame()).isEqualTo(5);
        assertThat(batches.batches().size).isZero();
    }
}
