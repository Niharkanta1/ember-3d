package dev.ember3d.devtools.internal.editor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.ecs.Transform;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What greybox shapes become in the end (F3-170). */
class ShapeFinishTest {

    private final MapDocument map = new MapDocument("map.a", MapDocumentTest.json("{ \"version\": 6, \"objects\": ["
            + "{ \"name\": \"table\", \"position\": [3, 1, 2], \"rotation\": [90, 0, 0],"
            + " \"shape\": { \"kind\": \"box\", \"size\": [2, 1, 4] }, \"collider\": \"none\" },"
            + "{ \"name\": \"cup\", \"parent\": \"table\", \"position\": [0.5, 1, 1], \"model\": \"model.cup\" } ] }"));
    private final int table = map.state().items().get(0).number();
    /** One metre each way, its origin in its middle. */
    private final BoundingBox box = new BoundingBox(new Vector3(-0.5f, -0.5f, -0.5f), new Vector3(0.5f, 0.5f, 0.5f));

    private static Transform pose(MapDocument.State state, int index) {
        return new MapTree(state).pose(state.items().get(index), new Transform());
    }

    @Test
    void aModelTakesTheShapesPlaceSizeNameAndChildren() {
        Vector3 cup = new Vector3(pose(map.state(), 1).position);
        MapDocument.State out = ShapeFinish.replaced(map.state(), List.of(table), "model", "model.desk", box, true);
        MapDocument.Item now = out.items().get(0);
        assertThat(now.name()).isEqualTo("table");
        assertThat(now.json().getString("model")).isEqualTo("model.desk");
        assertThat(now.json().has("shape")).isFalse();
        assertThat(now.json().has("collider")).isFalse();
        assertThat(pose(out, 0).position.dst(3f, 1.5f, 2f)).isLessThan(1e-3f);
        assertThat(pose(out, 0).scale.dst(2f, 1f, 4f)).isLessThan(1e-3f);
        assertThat(pose(out, 1).position.dst(cup)).as("the cup stays").isLessThan(1e-3f);
        assertThat(pose(out, 1).scale.dst(1f, 1f, 1f)).as("and keeps its size").isLessThan(1e-3f);
    }

    /** Undoing what placed an object takes it out of the map before it is out of the selection. */
    @Test
    void anObjectThatIsGoneIsNoShape() {
        int cup = map.state().items().get(1).number();
        assertThat(ShapeFinish.shapes(new MapTree(map.state()), List.of(cup, table, 4711))).containsExactly(table);
    }

    @Test
    void anAssetCanKeepItsSize() {
        MapDocument.State out = ShapeFinish.replaced(map.state(), List.of(table), "prefab", "prefab.desk", box, false);
        assertThat(pose(out, 0).position.dst(3f, 1.5f, 2f)).isLessThan(1e-3f);
        assertThat(pose(out, 0).scale.dst(1f, 1f, 1f)).isLessThan(1e-3f);
    }

    @Test
    void theModelFileHoldsTheShapesTriangles() {
        JsonValue gltf = new JsonReader().parse(ShapeFinish.gltf(map.state(), List.of(table), "desk"));
        JsonValue place = gltf.get("accessors").get(0);
        assertThat(place.getInt("count")).isEqualTo(36);
        assertThat(place.get("min").asFloatArray()).containsExactly(new float[] {-1f, 0f, -2f}, within(1e-4f));
        assertThat(place.get("max").asFloatArray()).containsExactly(new float[] {1f, 1f, 2f}, within(1e-4f));
        String uri = gltf.get("buffers").get(0).getString("uri");
        ByteBuffer data = ByteBuffer.wrap(Base64.getDecoder().decode(uri.substring(uri.indexOf(',') + 1)))
                .order(ByteOrder.LITTLE_ENDIAN);
        assertThat(data.capacity()).isEqualTo(36 * 32).isEqualTo(gltf.get("buffers").get(0).getInt("byteLength"));
        float volume = 0f;
        for (int t = 0; t < 12; t++) {
            Vector3[] p = new Vector3[3];
            for (int i = 0; i < 3; i++) {
                p[i] = new Vector3(data.getFloat(), data.getFloat(), data.getFloat());
            }
            volume += p[0].dot(new Vector3(p[1]).crs(p[2])) / 6f;
        }
        assertThat(volume).as("its faces look outward").isEqualTo(8f, within(1e-3f));
    }

    @Test
    void theWrittenModelStandsWhereTheShapesWere() {
        MapDocument.Item model = map.make("desk-1", new JsonReader().parse("{ \"model\": \"model.desk\" }"));
        MapDocument.State kept = ShapeFinish.written(map.state(), List.of(table), model, true);
        assertThat(kept.items()).hasSize(3);
        assertThat(kept.items().get(0).json().getBoolean("seen")).isFalse();
        assertThat(pose(kept, 2).position.dst(3f, 1f, 2f)).isLessThan(1e-3f);
        Vector3 cup = new Vector3(pose(map.state(), 1).position);
        MapDocument.State without = ShapeFinish.written(map.state(), List.of(table), model, false);
        assertThat(without.items()).extracting(MapDocument.Item::name).containsExactly("cup", "desk-1");
        assertThat(pose(without, 0).position.dst(cup)).isLessThan(1e-3f);
    }
}
