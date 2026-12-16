package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.ecs.Transform;
import dev.ember3d.scene3d.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Doors and ferries from levels and maps alone (F3-063, acceptance 3, 4 and 6). */
class JointLevelTest {

    private final Models models = new Models();

    @AfterEach
    void free() {
        models.close();
    }

    /** Opens the door with a push at its free edge and checks that the hinge stays and its limit holds. */
    private static void opens(Scene scene, Level level, String joint) {
        int door = level.find("door");
        Transform t = scene.at(door);
        Vector3 edge = t.rotation.transform(new Vector3(-0.5f, 0f, 0f)).add(t.position);
        Vector3 at = t.rotation.transform(new Vector3(0.4f, 1f, 0f)).add(t.position);
        Vector3 push = t.rotation.transform(new Vector3(0f, 0f, -60f));
        scene.physics.addImpulseAt(door, push.x, push.y, push.z, at.x, at.y, at.z);
        scene.seconds(5f);
        assertThat(scene.physics.getJointPosition(level.find(joint))).isBetween(30f, 102f);
        assertThat(t.rotation.transform(new Vector3(-0.5f, 0f, 0f)).add(t.position).dst(edge)).isLessThan(0.05f);
    }

    @Test
    void anEmptyIsTheHingeOfADoorInGltf() {
        try (Scene scene = models.scene(); LogCapture log = LogCapture.start()) {
            Level level = models.loader().load(scene.world, "level.joints");
            scene.physics.makeBodies();
            opens(scene, level, "door.hinge");
            assertThat(log.messages()).isEmpty();
        }
    }

    @Test
    void theSameDoorInAMap() {
        try (Scene scene = models.scene(); LogCapture log = LogCapture.start()) {
            Level level = models.loader().loadData(scene.world, "map.x", new JsonReader().parse("""
                    { "version": 1, "objects": [
                      { "name": "door", "position": [2, 0, 0], "rotation": [50, 0, 0],
                        "scale": [1, 2, 0.1], "body": "box",
                        "set": { "RigidBody.type": "DYNAMIC", "RigidBody.mass": 40, "RigidBody.gravityScale": 0,
                                 "Joint.type": "HINGE", "Joint.anchor": [-0.5, 0.5, 0], "Joint.min": -100,
                                 "Joint.max": 100 } } ] }"""));
            scene.physics.makeBodies();
            opens(scene, level, "door");
            assertThat(log.messages()).isEmpty();
        }
    }

    @Test
    void everyCopyOfALevelHasItsOwnJointsAndPaths() {
        try (Scene scene = models.scene(); LogCapture log = LogCapture.start()) {
            Level first = models.loader().load(scene.world, "level.joints");
            Matrix4 placement = new Matrix4().translate(-30f, 3f, 25f).rotate(Vector3.Y, 90f);
            Level second = models.loader().load(scene.world, "level.joints", placement);
            scene.physics.makeBodies();

            opens(scene, second, "door.hinge");
            assertThat(scene.physics.getJointPosition(first.find("door.hinge"))).isCloseTo(0f, within(0.1f));
            opens(scene, first, "door.hinge");
            assertThat(scene.at(first.find("ferry")).position.dst(4f, 2f, 4f)).isLessThan(0.001f);
            Vector3 end = new Vector3(4f, 2f, 4f).mul(placement);
            assertThat(scene.at(second.find("ferry")).position.dst(end)).isLessThan(0.001f);

            second.unload();
            scene.steps(1);
            assertThat(scene.physics.bodyCount()).as("post, door and ferry of the first").isEqualTo(3);
            assertThat(scene.physics.getJointPosition(first.find("door.hinge"))).isGreaterThan(30f);
            assertThat(log.messages()).isEmpty();
        }
    }
}
