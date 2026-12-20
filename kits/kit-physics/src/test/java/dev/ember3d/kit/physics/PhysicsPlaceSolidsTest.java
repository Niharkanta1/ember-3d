package dev.ember3d.kit.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.scene3d.MapFile;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The solids of a place's objects (F3-090), read from prefabs' and objects' physics components. */
class PhysicsPlaceSolidsTest {

    final PhysicsFootprintsTest.JsonAssets assets = new PhysicsFootprintsTest.JsonAssets();
    final PhysicsPlaceSolids solids = new PhysicsPlaceSolids(
            new PrefabLibrary(new ComponentRegistry(), assets, new DefaultEventBus(false)));
    final Vector3 offset = new Vector3();
    final Vector3 half = new Vector3();

    private static List<MapFile.MapObject> objects(String objects) {
        List<String> problems = new ArrayList<>();
        MapFile map = MapFile.read("map.x", new JsonReader().parse(("{ 'version': 2, 'objects': [" + objects + "] }")
                .replace('\'', '"')), problems);
        assertThat(problems).isEmpty();
        return map.objects();
    }

    @Test
    void aPrefabsBoxIsScaledByThePrefabAndTheObject() {
        assets.put("prefab.pillar", PhysicsFootprintsTest.prefab("[1, 2, 1]",
                "{ \"shape\": \"BOX\", \"halfExtents\": [0.5, 1, 0.5], \"offset\": [0, 1, 0] }"));
        assets.put("prefab.ball", PhysicsFootprintsTest.prefab("[1, 1, 1]", "{ \"shape\": \"SPHERE\" }"));
        assets.put("prefab.crate", PhysicsFootprintsTest.prefab("[1, 1, 1]", "{ \"type\": \"DYNAMIC\" }"));
        List<MapFile.MapObject> o = objects("{ 'name': 'p', 'prefab': 'prefab.pillar', 'scale': [2, 1, 1] },"
                + " { 'name': 'b', 'prefab': 'prefab.ball' }, { 'name': 'c', 'prefab': 'prefab.crate' },"
                + " { 'name': 'loose', 'model': 'model.box', 'body': 'box', 'set': { 'RigidBody.type': 'DYNAMIC' } }");
        assertThat(solids.box(o.get(0), offset, half)).isTrue();
        assertThat(half).isEqualTo(new Vector3(1f, 2f, 0.5f));
        assertThat(offset.y).isCloseTo(2f, within(1e-6f));
        assertThat(solids.box(o.get(1), offset, half)).as("a sphere is no box").isFalse();
        assertThat(solids.box(o.get(2), offset, half)).as("a loose prop is no wall").isFalse();
        assertThat(solids.box(o.get(3), offset, half)).as("nor a loose box").isFalse();
    }

    @Test
    void aModelWithABoxBodyTakesItsBoundsAndScale() {
        List<MapFile.MapObject> o = objects("{ 'name': 'deck', 'model': 'model.box', 'body': 'box',"
                + " 'scale': [4, 0.2, 2] }, { 'name': 'tree', 'model': 'model.tree' }");
        assertThat(solids.box(o.get(0), offset, half)).isTrue();
        assertThat(half.x).isCloseTo(2f, within(1e-6f));
        assertThat(half.y).isCloseTo(0.1f, within(1e-6f));
        assertThat(solids.box(o.get(1), offset, half)).as("no body").isFalse();
        solids.model("model.box", new Vector3(0f, 0.5f, 0f), new Vector3(1f, 0.5f, 1f));
        solids.box(o.get(0), offset, half);
        assertThat(half.x).isCloseTo(4f, within(1e-6f));
        assertThat(offset.y).isCloseTo(0.1f, within(1e-6f));
    }

    @Test
    void moversAndPathPointsAreFoundInSetValuesAndPrefabs() {
        assets.put("prefab.lift", "{ \"version\": 1, \"components\": { \"RigidBody\": { \"type\": \"KINEMATIC\" },"
                + " \"PathMover\": { \"by\": [0, 3, 0] } } }");
        List<MapFile.MapObject> o = objects("{ 'name': 'ferry', 'model': 'model.box', 'body': 'box',"
                + " 'set': { 'PathMover.path': 'ferry' } }, { 'name': 'lift', 'prefab': 'prefab.lift' },"
                + " { 'name': 'ferry-2', 'set': { 'PathPoint.path': 'ferry', 'PathPoint.order': 2 } },"
                + " { 'name': 'still', 'model': 'model.box', 'body': 'box' }");
        String[] path = new String[1];
        Vector3 by = new Vector3();
        assertThat(solids.moves(o.get(0), path, by)).isTrue();
        assertThat(path[0]).isEqualTo("ferry");
        assertThat(solids.moves(o.get(1), path, by)).isTrue();
        assertThat(path[0]).isNull();
        assertThat(by).isEqualTo(new Vector3(0f, 3f, 0f));
        assertThat(solids.moves(o.get(3), path, by)).isFalse();
        assertThat(solids.pointOf(o.get(2), "ferry")).isEqualTo(2);
        assertThat(solids.pointOf(o.get(2), "raft")).isEqualTo(-1);
        assertThat(solids.pointOf(o.get(0), "ferry")).isEqualTo(-1);
    }
}
