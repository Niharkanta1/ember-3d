package dev.ember3d.kit.vehicle;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.GdxNativesLoader;
import dev.ember3d.camera.CameraProbe;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import org.junit.jupiter.api.Test;

/** The camera behind a car (F3-141, criteria 1 to 4). */
class VehicleCameraTest {

    static {
        GdxNativesLoader.load();
    }

    private final TimeState time = new TimeState(1f / 60f);
    private final World world = new World(true);
    private final PerspectiveCamera camera = new PerspectiveCamera(60f, 1280f, 720f);
    private float wall = Float.MAX_VALUE;
    private long next;
    private Runnable each = () -> { };
    private final GameLoop loop = new GameLoop(() -> next, time, phase -> {
        if (phase == Phase.FIXED) {
            each.run();
        }
        world.runPhase(phase, time);
    }, 5);
    private final int car = world.create();
    private final Transform t = world.add(car, new Transform());
    private final Vehicle v = world.add(car, new Vehicle());
    private final VehicleCamera rig = world.add(world.create(), new VehicleCamera());

    VehicleCameraTest() {
        CameraProbe probe = (from, way, distance, radius, mask, ignore) -> Math.min(distance, wall);
        world.addSystem(new VehicleCameraSystem(world, camera, time, probe));
        rig.target = world.ref(car);
    }

    private void frame(double seconds) {
        next = Math.round(seconds * 1e9);
        loop.frame();
    }

    @Test
    void inASlideItLooksAlongTheWay() {
        // It goes along +Z and points 30 degrees to the left of that.
        t.setRotation(30f, 0f, 0f);
        v.speed = 20f;
        v.drift = 30f;
        each = () -> t.position.z += 23f / 60f;
        for (int i = 0; i < 120; i++) {
            frame(1 / 60.0);
        }
        float yaw = MathUtils.atan2(camera.direction.x, camera.direction.z) * MathUtils.radiansToDegrees;
        assertThat(Math.abs(yaw)).isLessThan(10f);
    }

    @Test
    void aSteadyDriveStandsStillInThePicture() {
        for (double fps : new double[] {60, 47, 144, 180}) {
            v.speed = 30f;
            v.drift = 0f;
            each = () -> t.position.z += 0.5f;
            Vector3 first = null;
            for (int i = 0; i < 600; i++) {
                frame(1 / fps);
                if (i > fps * 2) {
                    Vector3 on = world.transforms().getInterpolatedWorldPosition(car, time.alpha(), new Vector3());
                    camera.project(on, 0f, 0f, 1280f, 720f);
                    first = first == null ? on : first;
                    assertThat(on.dst(first.x, first.y, on.z)).as("pixels at %s fps", fps).isLessThan(2f);
                }
            }
        }
    }

    @Test
    void aWallBringsItNearer() {
        frame(1 / 60.0);
        frame(1 / 60.0);
        float before = camera.position.dst(0f, 1f, 0f);
        wall = 2f;
        frame(1 / 60.0);
        assertThat(before).isGreaterThan(5f);
        assertThat(camera.position.dst(0f, 1f, 0f)).isLessThan(2.01f);
        wall = 100f;
        frame(1 / 60.0);
        assertThat(camera.position.dst(0f, 1f, 0f)).as("slowly out").isLessThan(3f);
    }

    @Test
    void afterBeingPutBackItIsBehindAtOnce() {
        for (int i = 0; i < 60; i++) {
            frame(1 / 60.0);
        }
        t.setRotation(135f, 0f, 0f);
        t.teleport(100f, 0f, 50f);
        frame(1 / 60.0);
        frame(1 / 60.0);
        Vector3 ahead = t.getForward(new Vector3());
        Vector3 to = new Vector3(t.position).sub(camera.position);
        to.y = 0f;
        assertThat(to.len()).isBetween(4f, 7f);
        assertThat(to.nor().dot(ahead)).isGreaterThan(0.999f);
    }

    @Test
    void fromInsideItTurnsWithTheCar() {
        rig.view = VehicleCamera.View.COCKPIT;
        t.setRotation(90f, 0f, 0f);
        t.teleport(10f, 0f, 0f);
        frame(1 / 60.0);
        frame(1 / 60.0);
        assertThat(camera.direction.x).isGreaterThan(0.99f);
        assertThat(camera.position.dst(10.1f, 1.05f, -0.32f)).isLessThan(0.01f);
        rig.back = true;
        frame(1 / 60.0);
        assertThat(camera.direction.x).isLessThan(-0.99f);
    }
}
