package dev.ember3d.physics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.JsonReader;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.event.internal.DefaultEventBus;
import org.junit.jupiter.api.Test;

/** Barrels and logs as cylinders: they stand on their ends and roll straight on their sides (F3-076). */
class CylinderTest {

    private static RigidBody barrel() {
        RigidBody body = new RigidBody();
        body.type = RigidBody.Type.DYNAMIC;
        body.shape = RigidBody.Shape.CYLINDER;
        body.radius = 0.35f;
        body.height = 0.9f;
        body.density = 300f;
        return body;
    }

    @Test
    void itStandsOnItsEndAndSleeps() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int barrel = scene.add(barrel(), 0f, 1f, 0f);
            scene.seconds(3f);
            assertThat(scene.at(barrel).position.y).isCloseTo(0.45f, within(0.01f));
            assertThat(scene.at(barrel).getUp(new Vector3()).y).as("upright").isCloseTo(1f, within(1e-3f));
            assertThat(scene.physics.awakeCount()).isZero();
        }
    }

    @Test
    void onItsSideItRollsStraightDownASlope() {
        try (Scene scene = new Scene()) {
            int slope = scene.add(Scene.box(RigidBody.Type.STATIC, 15f, 0.5f, 6f), 0f, -0.5f, 0f);
            scene.at(slope).rotation.setEulerAngles(0f, 0f, 10f);   // down towards -X
            int barrel = scene.add(barrel(), 6f, 2.2f, 0f);
            scene.at(barrel).rotation.setEulerAngles(0f, 90f, 0f);   // lying, its axis along Z
            Vector3 start = null;
            for (int i = 0; i < 600; i++) {
                scene.steps(1);
                Vector3 p = scene.at(barrel).position;
                if (start == null && i == 60) {
                    start = p.cpy();
                }
                if (start != null && start.x - p.x >= 5f) {
                    break;
                }
            }
            Vector3 end = scene.at(barrel).position;
            assertThat(start.x - end.x).as("rolled down").isGreaterThanOrEqualTo(5f);
            assertThat(Math.abs(end.z - start.z)).as("straight").isLessThan(0.2f);
        }
    }

    @Test
    void itsSizeFollowsTheScale() {
        try (Scene scene = new Scene()) {
            scene.floor();
            int barrel = scene.add(barrel(), 0f, 2f, 0f);
            scene.at(barrel).scale.set(2f, 2f, 2f);
            scene.seconds(3f);
            assertThat(scene.at(barrel).position.y).isCloseTo(0.9f, within(0.02f));
        }
    }

    @Test
    void prefabsMakeCylinders() {
        try (Models models = new Models(); Scene scene = models.scene()) {
            scene.floor();
            PrefabLibrary prefabs = new PrefabLibrary(models.registry, models.assets, new DefaultEventBus(false));
            int log = prefabs.spawnData(scene.world, "log", new JsonReader().parse("""
                    { "version": 1, "components": { "Transform": {},
                      "RigidBody": { "type": "DYNAMIC", "shape": "CYLINDER", "radius": 0.25, "height": 2 } } }
                    """), 0f, 3f, 0f);
            scene.seconds(3f);
            assertThat(scene.world.get(log, RigidBody.class).shape).isEqualTo(RigidBody.Shape.CYLINDER);
            assertThat(scene.physics.hasBody(log)).isTrue();
            assertThat(scene.at(log).position.y).as("on its end").isCloseTo(1f, within(0.02f));
        }
    }
}
