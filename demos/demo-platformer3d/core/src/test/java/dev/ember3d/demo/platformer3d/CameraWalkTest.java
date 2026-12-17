package dev.ember3d.demo.platformer3d;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.camera.FollowCamera;
import dev.ember3d.camera.FollowCameraSystem;
import dev.ember3d.core.Phase;
import dev.ember3d.demo.platformer.fixture.HeadlessLevel;
import dev.ember3d.ecs.Transform;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.input.internal.DefaultInput;
import dev.ember3d.kit.physics.PhysicsCameraProbe;
import dev.ember3d.physics.CastHit;
import dev.ember3d.physics.RigidBody;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The camera stays out of the walls while the hero runs through the ruin and the player turns it (criterion 2). */
class CameraWalkTest {

    /** Half the picture's diagonal at the near plane of 0.1 m, with some room. */
    private static final float NEAR = 0.15f;
    /** Degrees a step: a quick turn of 240 degrees a second. */
    private static final float TURN = 4f;

    private static final float[][] THROUGH_THE_RUIN = {
            {-14, 17}, {-19, 18}, {-30.5f, 18}, {-30.5f, 26.5f}, {-21.8f, 26.5f}, {-21.8f, 35.3f}};
    private static final float[][] BESIDE_THE_TOWER = {{14.9f, 17}, {14.9f, 30}, {27.3f, 30}, {27.3f, 17}};

    private final List<String> insideWalls = new ArrayList<>();
    private final IntArray touched = new IntArray();
    private final Vector3 way = new Vector3();
    private final CastHit hit = new CastHit();
    private float nearest = Float.MAX_VALUE;

    @Test
    void itStaysOutOfTheRuinsWalls() throws Exception {
        walk(-14, 10, 0f, THROUGH_THE_RUIN);
        walk(-14, 10, TURN, THROUGH_THE_RUIN);
        walk(-14, 10, -TURN, THROUGH_THE_RUIN);
    }

    @Test
    void itStaysOutOfTheTower() throws Exception {
        walk(14.9f, 14, 0f, BESIDE_THE_TOWER);
        walk(14.9f, 14, TURN, BESIDE_THE_TOWER);
    }

    private void walk(float x, float z, float turn, float[][] places) throws Exception {
        try (HeadlessLevel play = new HeadlessLevel("map.valley")) {
            play.run.start();
            play.world.get(play.run.hero(), Transform.class).teleport(x, 2.5f, z);
            play.rest(0.5f);
            PerspectiveCamera camera = new PerspectiveCamera(60f, 1600f, 900f);
            FollowCamera rig = play.world.add(play.world.create(), new FollowCamera());
            rig.distance = 6f;
            rig.target = play.world.ref(play.run.hero());
            play.world.addSystem(new FollowCameraSystem(play.world, camera, play.time(),
                    new DefaultInput(play.time(), new DefaultEventBus(false)), new PhysicsCameraProbe(play.physics)));
            play.afterEachStep(() -> {
                rig.yaw += turn;
                play.world.runPhase(Phase.LATE, play.time());
                look(play, camera, rig);
            });
            for (float[] place : places) {
                play.runTo(place[0], place[1]);
            }
        }
        assertThat(insideWalls).as("turning %s degrees a step; nearest %s m", turn, nearest).isEmpty();
    }

    private void look(HeadlessLevel play, PerspectiveCamera camera, FollowCamera rig) {
        nearest = Math.min(nearest, rig.actualDistance);
        play.physics.overlapSphere(camera.position, NEAR, ~0, touched);
        for (int i = 0; i < touched.size; i++) {
            int body = touched.get(i);
            RigidBody data = play.world.get(body, RigidBody.class);
            if (data != null && !data.trigger) {
                report(play, "in " + play.world.name(body), camera, rig);
            }
        }
        way.set(camera.position).sub(rig.focus);
        float distance = way.len();
        if (distance > 0.05f && play.physics.raycast(rig.focus, way.nor(), distance, ~0, play.run.hero(), hit)) {
            report(play, "behind " + play.world.name(hit.entity), camera, rig);
        }
    }

    private void report(HeadlessLevel play, String what, PerspectiveCamera camera, FollowCamera rig) {
        if (insideWalls.size() < 12) {
            insideWalls.add(what + ", camera " + camera.position + ", hero " + play.feet() + ", yaw " + rig.yaw);
        }
    }
}
