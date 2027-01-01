package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.scene3d.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A level of greybox shapes alone can be played (F3-170, part 1): no word says what is solid. */
class GreyboxPlayTest {

    private static final String LEVEL = """
            { "version": 6, "objects": [
              { "name": "floor", "position": [0, -0.2, 0], "shape": { "kind": "box", "size": [40, 0.2, 40] } },
              { "name": "wall", "position": [0, 0, -5], "shape": { "kind": "wall", "size": [12, 3, 0.2],
                "openings": [ { "at": [-3, 0], "size": [1.2, 2.2] }, { "at": [3, 1], "size": [1, 1] } ] } },
              { "name": "stairs", "position": [-10, 0, 0], "shape": { "kind": "stairs", "size": [2, 3, 5], "steps": 15 } },
              { "name": "ramp", "position": [10, 0, 0], "shape": { "kind": "ramp", "size": [2, 3, 8] } },
              { "name": "lift", "position": [0, 0, 8], "shape": { "kind": "box", "size": [2, 0.2, 2] },
                "set": { "RigidBody.type": "KINEMATIC", "PathMover.by": [0, 3, 0], "PathMover.speed": 1.5 } },
              { "name": "turning", "position": [15, 0, 8], "set": { "RigidBody.type": "KINEMATIC" },
                "shape": { "kind": "arch", "size": [4, 3, 1], "thickness": 0.5, "parts": 6 } },
              { "name": "crate", "position": [5, 2, 8], "set": { "RigidBody.type": "DYNAMIC" },
                "shape": { "kind": "cylinder", "radius": 0.5, "height": 1, "sides": 12 } },
              { "name": "air", "position": [-10, 0, 10], "collider": "none",
                "shape": { "kind": "box", "size": [3, 3, 3] } },
              { "name": "unseen", "position": [0, 0, 15], "seen": false,
                "shape": { "kind": "box", "size": [4, 3, 0.2] } }
            ] }
            """;

    private final Models models = new Models();
    private final CapsuleMove move = new CapsuleMove();
    private final CastHit hit = new CastHit();
    private Scene scene;
    private Level level;

    @BeforeEach
    void load() {
        scene = models.scene();
        level = models.loader().loadData(scene.world, "map.grey", new JsonReader().parse(LEVEL));
        scene.steps(1);
    }

    @AfterEach
    void close() {
        scene.close();
        models.close();
    }

    /** Walks at 3 m/s and gives where it ends. */
    private Vector3 walk(float x, float z, float dx, float dz, float seconds) {
        int walker = scene.world.create();
        scene.world.add(walker, new Transform()).teleport(x, 0f, z);
        scene.world.add(walker, new CapsuleBody());
        float fall = 0f;
        for (int i = 0; i < seconds * 60; i++) {
            fall = move.grounded ? -1f : fall - 10f * Scene.STEP;
            scene.physics.moveCapsule(walker, new Vector3(dx * 3f, fall, dz * 3f), true, Scene.STEP, move);
            scene.steps(1);
        }
        Vector3 at = new Vector3(scene.at(walker).position);
        scene.world.destroy(walker);
        return at;
    }

    private boolean shot(float x, float y, float z, float dx, float dy, float dz, float far) {
        return scene.physics.raycast(new Vector3(x, y, z), new Vector3(dx, dy, dz), far, ~0, hit);
    }

    @Test
    void wallsStopWalkersAndShotsAndDoorsDoNot() {
        assertThat(walk(0f, 0f, 0f, -1f, 3f).z).as("at the wall").isBetween(-4.9f, -4f);
        assertThat(walk(-3f, 0f, 0f, -1f, 3f).z).as("through the door").isLessThan(-7f);
        assertThat(shot(0f, 1.5f, 0f, 0f, 0f, -1f, 10f)).isTrue();
        assertThat(hit.entity).isEqualTo(level.find("wall"));
        assertThat(hit.distance).isCloseTo(4.9f, within(0.01f));
        assertThat(shot(3f, 1.5f, 0f, 0f, 0f, -1f, 10f)).as("the window").isFalse();
        assertThat(shot(3f, 0.5f, 0f, 0f, 0f, -1f, 10f)).as("below it").isTrue();
        assertThat(shot(-10f, 1f, 15f, 0f, 0f, -1f, 7f)).as("air").isFalse();
        assertThat(shot(0f, 1f, 18f, 0f, 0f, -1f, 6f)).as("an unseen wall").isTrue();
    }

    @Test
    void stairsAndRampsAreClimbed() {
        assertThat(walk(-10f, 3.5f, 0f, -1f, 1.9f).y).as("on the stairs").isGreaterThan(2f);
        assertThat(walk(10f, 5f, 0f, -1f, 2.8f).y).as("on the ramp").isGreaterThan(2f);
    }

    @Test
    void aLiftCarriesAndLooseThingsFall() {
        int walker = scene.world.create();
        scene.world.add(walker, new Transform()).teleport(0f, 0.25f, 8f);
        scene.world.add(walker, new CapsuleBody());
        float highest = 0f;
        for (int i = 0; i < 240; i++) {
            scene.physics.moveCapsule(walker, new Vector3(0f, -1f, 0f), true, Scene.STEP, move);
            scene.steps(1);
            float top = scene.at(level.find("lift")).position.y + 0.2f;
            highest = Math.max(highest, top);
            assertThat(scene.at(walker).position.y).as("step %s", i).isCloseTo(top, within(0.12f));
        }
        assertThat(highest).isGreaterThan(2.9f);
        assertThat(scene.at(level.find("crate")).position.y).isCloseTo(0f, within(0.03f));
        assertThat(shot(5f, 5f, 8f, 0f, -1f, 0f, 10f)).isTrue();
        assertThat(hit.distance).isCloseTo(4f, within(0.05f));
        assertThat(shot(14.8f, 5f, 8f, 0f, -1f, 0f, 10f)).as("an arch that moves is one hull").isTrue();
        assertThat(hit.entity).isEqualTo(level.find("turning"));
    }
}
