package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.data.SolidParts;
import dev.ember3d.ecs.Transform;
import org.junit.jupiter.api.Test;

/** Ground of many boxes and triangles as one body (F3-109). */
class BoxesTest {

    private static final float[] BOXES = {0f, -0.5f, 0f, 4f, 0.5f, 4f, 3f, 1f, 0f, 0.1f, 1f, 4f};
    /** A square at y = 2, facing up, from -4 to -2 on both axes. */
    private static final float[] SQUARE = {-4f, 2f, -4f, -4f, 2f, -2f, -2f, 2f, -2f, -2f, 2f, -4f};
    private static final int[] SIDES = {0, 1, 2, 0, 2, 3};

    private static RigidBody boxes() {
        RigidBody body = new RigidBody();
        body.shape = RigidBody.Shape.BOXES;
        body.type = RigidBody.Type.STATIC;
        body.boxes = BOXES;
        return body;
    }

    private static float height(Scene scene, float x, float z) {
        CastHit hit = new CastHit();
        return scene.physics.raycast(new Vector3(x, 10f, z), new Vector3(0f, -1f, 0f), 30f, ~0, hit) ? hit.point.y
                : Float.NaN;
    }

    @Test
    void raysAndThingsMeetEachPart() {
        try (Scene scene = new Scene()) {
            RigidBody body = boxes();
            body.vertices = SQUARE;
            body.indices = SIDES;
            int ground = scene.add(body, 10f, 1f, 0f);
            scene.world.get(ground, Transform.class).scale.set(1f, 2f, 1f);
            int ball = scene.add(new RigidBody(), 10f, 3f, 0f);
            scene.world.get(ball, RigidBody.class).halfExtents.set(0.25f, 0.25f, 0.25f);
            scene.world.get(ball, RigidBody.class).type = RigidBody.Type.DYNAMIC;
            scene.seconds(2f);
            assertThat(height(scene, 11f, 1f)).as("the floor").isCloseTo(1f, within(1e-3f));
            assertThat(height(scene, 13f, 1f)).as("the wall, twice as high").isCloseTo(5f, within(1e-3f));
            assertThat(height(scene, 7f, -3f)).as("the triangles").isCloseTo(5f, within(1e-3f));
            assertThat(height(scene, 15f, 0f)).isNaN();
            assertThat(scene.at(ball).position.y).as("a box lies on it").isCloseTo(1.25f, within(0.03f));
        }
    }

    @Test
    void theLevelWordGivesTakesAndChangesABody() {
        try (Scene scene = new Scene()) {
            int entity = scene.world.create();
            scene.world.add(entity, new Transform());
            BodyWord word = new BodyWord();
            word.applySolid(scene.world, entity, new SolidParts(BOXES, new float[0], new int[0]));
            scene.steps(1);
            assertThat(height(scene, 3f, 0f)).isCloseTo(2f, within(1e-3f));
            word.applySolid(scene.world, entity, new SolidParts(new float[] {0f, 0f, 0f, 4f, 0.5f, 4f}, new float[0],
                    new int[0]));
            scene.steps(1);
            assertThat(height(scene, 3f, 0f)).isCloseTo(0.5f, within(1e-3f));
            word.applySolid(scene.world, entity, null);
            scene.steps(1);
            assertThat(height(scene, 3f, 0f)).isNaN();
        }
    }

    @Test
    void mistakesAreTold() {
        ShapeReader reader = new ShapeReader(null);
        Vector3 one = new Vector3(1f, 1f, 1f);
        RigidBody body = boxes();
        body.type = RigidBody.Type.DYNAMIC;
        assertThat(reader.read(body, one).parts).as("a hull for each").hasDimensions(2, 24);
        body.boxes = new float[65 * 6];
        java.util.Arrays.fill(body.boxes, 1f);
        assertThat(reader.read(body, one)).isNull();
        assertThat(reader.error).contains("a body that moves takes at most 64 parts, not 65");
        body = boxes();
        body.boxes = new float[5];
        assertThat(reader.read(body, one)).isNull();
        assertThat(reader.error).contains("holds 5 numbers");
        body.boxes = new float[6];
        assertThat(reader.read(body, one)).isNull();
        assertThat(reader.error).contains("box 0 needs");
        body = boxes();
        body.vertices = SQUARE;
        body.indices = new int[] {0, 1, 9};
        assertThat(reader.read(body, one)).isNull();
        assertThat(reader.error).isEqualTo("RigidBody.indices names point 9 of 4");
    }
}
