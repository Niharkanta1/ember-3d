package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.math.collision.BoundingBox;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.collision.TriggerEntered;
import dev.ember3d.data.MeshRef;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.scene3d.Level;
import dev.ember3d.scene3d.LevelException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The property {@code body} of level nodes and map objects (F3-062, acceptance 1, 2, 3, 5, 6 and 8). */
class LevelBodiesTest {

    private static final int ALL = ~0;
    private static final Vector3[] SIDES = {new Vector3(1f, 0f, 0f), new Vector3(-1f, 0f, 0f), new Vector3(0f, 1f, 0f),
        new Vector3(0f, -1f, 0f), new Vector3(0f, 0f, 1f), new Vector3(0f, 0f, -1f)};

    private final Models models = new Models();
    private final CastHit hit = new CastHit();

    @AfterEach
    void free() {
        models.close();
    }

    private static JsonValue map(String objects) {
        return new JsonReader().parse("{ \"version\": 1, \"objects\": [" + objects.replace('\'', '"') + "] }");
    }

    /** Rays from 8 m away along the entity's axes to the middle of the block must meet {@code half} from it. */
    private void fits(Scene scene, int entity, Vector3 middle, Vector3 half, String what) {
        Transform t = scene.at(entity);
        Vector3 centre = t.rotation.transform(new Vector3(middle).scl(t.scale)).add(t.position);
        for (Vector3 side : SIDES) {
            Vector3 out = t.rotation.transform(new Vector3(side));
            Vector3 from = new Vector3(centre).mulAdd(out, 8f);
            assertThat(scene.physics.raycast(from, new Vector3(out).scl(-1f), 8f, ALL, hit)).as(what + side).isTrue();
            assertThat(hit.entity).as(what + side).isEqualTo(entity);
            float expected = Math.abs(side.dot(half));
            assertThat(hit.distance).as(what + side).isCloseTo(8f - expected, within(0.01f));
        }
    }

    // ---- in glTF ----

    @Test
    void everyWordFitsATurnedAndUnevenlyScaledNode() {
        try (Scene scene = models.scene()) {
            Level level = models.loader().load(scene.world, "level.bodies");
            scene.physics.makeBodies();

            Vector3 middle = new Vector3(0f, 0.5f, 0f);
            Vector3 half = new Vector3(0.5f, 1f, 1.5f);   // a block of 1 m, scaled by 1, 2 and 3
            for (String word : new String[] {"box", "hull", "hulls", "mesh"}) {
                fits(scene, level.find("as-" + word), middle, half, word);
            }
            fits(scene, level.find("as-sphere"), middle, new Vector3(1.5f, 1.5f, 1.5f), "sphere");
            fits(scene, level.find("as-capsule"), middle, new Vector3(1.5f, 1.5f, 1.5f), "capsule lower than wide");
            assertThat(scene.world.get(level.find("as-hulls"), RigidBody.class).shape).isEqualTo(RigidBody.Shape.HULL);
        }
    }

    @Test
    void aMeshBodyIsItsNodeAlone() {
        try (Scene scene = models.scene()) {
            Level level = models.loader().load(scene.world, "level.bodies");
            scene.physics.makeBodies();

            RigidBody mesh = scene.world.get(level.find("as-mesh"), RigidBody.class);
            assertThat(mesh.model).isEqualTo("level.bodies");
            assertThat(mesh.node).isEqualTo("as-mesh");
            int child = level.find("child");
            assertThat(scene.world.has(child, RigidBody.class)).isFalse();
            assertThat(scene.physics.raycast(new Vector3(scene.at(child).position).add(20f, 0.2f, 0f),
                    new Vector3(-1f, 0f, 0f), 25f, ALL, hit)).as("nothing at the child").isFalse();
        }
    }

    @Test
    void ballsRollOverTheGroundOfALevel() {
        try (Scene scene = models.scene()) {
            models.loader().load(scene.world, "level.bodies");
            int[] balls = new int[40];
            for (int i = 0; i < balls.length; i++) {
                balls[i] = scene.add(Scene.ball(0.15f), -9f + i % 8 * 2.5f, -8f, -6f + i / 8 * 3f);
                scene.world.get(balls[i], RigidBody.class).angularDamping = 0.05f;
                scene.world.get(balls[i], RigidBody.class).startVelocity.set(i % 3 - 1f, 0f, i % 5 - 2f);
            }
            for (int s = 0; s < 480; s++) {
                scene.steps(1);
                for (int ball : balls) {
                    Vector3 p = scene.at(ball).position;
                    if (Math.abs(p.x) < 11.8f && Math.abs(p.z) < 11.8f) {
                        assertThat(p.y).as("ball at " + p).isGreaterThan(-10f + Scene.height(p.x, p.z) + 0.05f);
                    }
                }
            }
        }
    }

    @Test
    void fieldsWinOverTheWordAndAHiddenNodeCanBeAZone() {
        try (Scene scene = models.scene()) {
            Level level = models.loader().load(scene.world, "level.bodies");
            int crate = scene.add(Scene.crate(), 0f, 0.5f, 40f);
            scene.steps(2);

            int loose = level.find("loose");
            assertThat(scene.physics.getMass(loose)).isEqualTo(7f);
            assertThat(scene.at(loose).position.y).as("falls").isLessThan(0f);
            int door = level.find("door");
            assertThat(scene.physics.hasBody(door)).isFalse();
            assertThat(scene.sent).contains(new TriggerEntered(door, crate));
        }
    }

    @Test
    void aPlacedAndTurnedLevelHasItsBodiesWhereItsMeshesAre() {
        try (Scene scene = models.scene()) {
            Matrix4 placement = new Matrix4().translate(-70f, 3f, 25f).rotate(Vector3.Y, 90f);
            models.loader().load(scene.world, "level.bodies");
            Level placed = models.loader().load(scene.world, "level.bodies", placement);
            scene.physics.makeBodies();

            for (String word : new String[] {"box", "hull", "mesh"}) {
                fits(scene, placed.find("as-" + word), new Vector3(0f, 0.5f, 0f), new Vector3(0.5f, 1f, 1.5f), word);
            }
        }
    }

    // ---- in a map ----

    @Test
    void mapObjectsFitTheirWholeModel() {
        try (Scene scene = models.scene()) {
            Level level = models.loader().loadData(scene.world, "map.x", map("""
                    { 'name': 'a', 'model': 'model.table', 'body': 'box', 'scale': [2, 1, 1], 'rotation': [40, 0, 0] },
                    { 'name': 'b', 'model': 'model.table', 'body': 'hull', 'position': [20, 0, 0] },
                    { 'name': 'c', 'model': 'model.table', 'body': 'capsule', 'scale': [1, 4, 1],
                      'position': [40, 0, 0] },
                    { 'name': 'd', 'body': 'box', 'position': [60, 0, 0] }"""));
            scene.physics.makeBodies();

            fits(scene, level.find("a"), new Vector3(0f, 0.4f, 0f), new Vector3(1.4f, 0.4f, 0.5f), "box");
            Vector3 top = new Vector3(20f, 5f, 0f);
            assertThat(scene.physics.raycast(top, SIDES[3], 10f, ALL, hit)).isTrue();
            assertThat(hit.point.y).isCloseTo(0.8f, within(0.01f));
            assertThat(scene.world.get(level.find("b"), RigidBody.class).node).isNull();
            fits(scene, level.find("c"), new Vector3(0f, 0.4f, 0f), new Vector3(0.7f, 1.6f, 0.7f), "capsule");
            fits(scene, level.find("d"), new Vector3(), new Vector3(0.5f, 0.5f, 0.5f), "without a mesh");
        }
    }

    @Test
    void problemsNameTheObject() {
        World world = new World(true);

        LevelException e = catchThrowableOfType(LevelException.class, () -> models.loader().loadData(world, "map.x",
                map("{ 'name': 'a', 'body': 'cube' }, { 'name': 'b', 'body': 'mesh' }")));

        assertThat(e.problems()).containsExactly(
                "map.x, object \"a\": body must be \"box\", \"sphere\", \"capsule\", \"hull\", \"hulls\" or \"mesh\" "
                        + "(was \"cube\")",
                "map.x, object \"b\": body \"mesh\" needs a mesh; without one use \"box\", \"sphere\" or \"capsule\"");
    }

    @Test
    void wrongNodesAndMovingMeshesAreNamedWhenTheBodyIsMade() {
        try (Scene scene = models.scene(); LogCapture log = LogCapture.start()) {
            models.loader().loadData(scene.world, "map.x", map("""
                    { 'name': 'a', 'model': 'model.table', 'body': 'mesh', 'set': { 'RigidBody.type': 'DYNAMIC' } },
                    { 'name': 'b', 'model': 'model.table', 'body': 'hull', 'set': { 'RigidBody.node': 'lid' } },
                    { 'name': 'c', 'model': 'model.table', 'body': 'hulls', 'set': { 'RigidBody.node': 'top' } },
                    { 'name': 'd', 'body': 'box', 'set': { 'RigidBody.node': 'top' } }"""));
            scene.steps(3);

            assertThat(log.messages()).hasSize(4);
            assertThat(log.messages().get(0)).contains("(a)").contains("only for type STATIC");
            assertThat(log.messages().get(1)).contains("(b)").contains("no node \"lid\"").contains("leg-1");
            assertThat(log.messages().get(2)).contains("(c)").contains("HULLS takes every node");
            assertThat(log.messages().get(3)).contains("(d)").contains("RigidBody.model is not set");
        }
    }

    // ---- the word itself ----

    @Test
    void somethingFlatGetsAThinBox() {
        World world = new World(true);
        int entity = world.create();
        world.add(entity, new Transform()).scale.set(10f, 2f, 10f);

        new BodyWord().apply(world, entity, new MeshRef("model.x", null,
                new BoundingBox(new Vector3(-1f, 0f, -1f), new Vector3(1f, 0f, 1f))), "box");

        RigidBody body = world.get(entity, RigidBody.class);
        assertThat(body.halfExtents.x).isEqualTo(1f);
        assertThat(body.halfExtents.y * 2f).as("with the scale").isCloseTo(0.005f, within(1e-6f));
    }

    @Test
    void waitingBodiesAreMadeAtOnce() {
        try (Scene scene = models.scene()) {
            for (int i = 0; i < 10; i++) {
                scene.add(Scene.box(RigidBody.Type.STATIC, 1f, 1f, 1f), i * 3f, 0f, 0f);
            }
            int crate = scene.add(Scene.crate(), 0f, 5f, 0f);

            scene.physics.makeBodies();

            assertThat(scene.physics.bodyCount()).isEqualTo(11);
            assertThat(scene.at(crate).position.y).as("nothing moves").isEqualTo(5f);
            assertThat(scene.physics.raycast(new Vector3(27f, 9f, 0f), SIDES[3], 20f, ALL, hit)).isTrue();
            scene.physics.makeBodies();
            assertThat(scene.physics.bodyCount()).isEqualTo(11);
        }
    }
}
