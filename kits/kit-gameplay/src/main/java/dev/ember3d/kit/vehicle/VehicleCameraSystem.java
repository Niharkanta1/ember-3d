package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Quaternion;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.camera.CameraProbe;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Aims a camera with the {@link VehicleCamera} that is enabled (F3-141), once a frame at the drawn place of the car.
 *
 * <pre>{@code
 * world().addSystem(new VehicleCameraSystem(world(), context.renderer().camera(), context.time(),
 *         new PhysicsCameraProbe(physics)));
 * }</pre>
 */
@PublicApi
public final class VehicleCameraSystem extends EntitySystem {

    /** Slower than this, in metres a second, the way that the car goes says nothing. */
    private static final float SLOW = 4f;
    private static final float FAST_RATE = 2f;
    private static final float PITCH_RATE = 3f;
    private static final float OUT_RATE = 3f;
    private static final float SHAKE_FADES = 2.2f;

    private final PerspectiveCamera camera;
    private final Time time;
    private final CameraProbe probe;
    private final Matrix4 matrix = new Matrix4();
    private final Quaternion turn = new Quaternion();
    private final Quaternion level = new Quaternion();
    private final Vector3 at = new Vector3();
    private final Vector3 ahead = new Vector3();
    private final Vector3 look = new Vector3();
    private final Vector3 way = new Vector3();

    /** @param probe what stops the camera, for example {@code PhysicsCameraProbe}; null: nothing */
    public VehicleCameraSystem(World world, PerspectiveCamera camera, Time time, CameraProbe probe) {
        super(Phase.LATE, world.family(VehicleCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.time = Objects.requireNonNull(time, "time");
        this.probe = probe;
    }

    @Override
    protected void process(int entity, float delta) {
        VehicleCamera rig = world().get(entity, VehicleCamera.class);
        int car = rig.target == null ? World.NONE : rig.target.entity(world());
        Transform t = car == World.NONE ? null : world().get(car, Transform.class);
        Vehicle v = car == World.NONE ? null : world().get(car, Vehicle.class);
        if (!rig.enabled || t == null || v == null) {
            rig.followed = World.NONE;
            return;
        }
        world().transforms().getInterpolatedWorldMatrix(car, time.alpha(), matrix);
        matrix.getTranslation(at);
        matrix.getRotation(turn, true);
        turn.transform(ahead.set(Vector3.Z));
        boolean cut = car != rig.followed || rig.view != rig.was || t.jumps() != rig.jumps;
        rig.followed = car;
        rig.was = rig.view;
        rig.jumps = t.jumps();

        float fast = MathUtils.clamp(Math.abs(v.speed) / v.topSpeed, 0f, 1f);
        rig.fast = cut ? fast : rig.fast + (fast - rig.fast) * part(FAST_RATE, delta);
        camera.fieldOfView = MathUtils.lerp(rig.fieldOfView, rig.fieldOfViewFast, rig.fast * rig.fast);
        if (rig.view == VehicleCamera.View.CHASE) {
            chase(rig, v, car, cut, delta);
        } else {
            inside(rig);
        }
        shake(rig, delta);
        camera.update();
    }

    private static float part(float rate, float delta) {
        return 1f - (float) Math.exp(-rate * delta);
    }

    private void chase(VehicleCamera rig, Vehicle v, int car, boolean cut, float delta) {
        float yaw = MathUtils.atan2(ahead.x, ahead.z) * MathUtils.radiansToDegrees;
        if (v.speed > SLOW) {
            yaw -= v.drift * rig.slide;   // drift is right positive, and right is a smaller yaw
        }
        float pitch = (float) Math.toDegrees(Math.asin(MathUtils.clamp(ahead.y, -1f, 1f))) * 0.7f;
        if (cut) {
            rig.yaw = yaw;
            rig.pitch = pitch;
            rig.shortened = 0f;
        } else {
            float off = (yaw - rig.yaw) % 360f;
            off = off > 180f ? off - 360f : off < -180f ? off + 360f : off;
            rig.yaw += off * part(rig.follow, delta);
            rig.pitch += (pitch - rig.pitch) * part(PITCH_RATE, delta);
        }
        float seen = rig.back ? rig.yaw + 180f : rig.yaw;
        float up = rig.back ? 0f : rig.pitch;
        float flat = MathUtils.cosDeg(up);
        way.set(MathUtils.sinDeg(seen) * flat, MathUtils.sinDeg(up), MathUtils.cosDeg(seen) * flat);
        look.set(at).add(0f, rig.lookAt, 0f);
        float far = rig.distance + rig.farther * rig.fast;
        at.set(look).mulAdd(way, -far).add(0f, rig.height - rig.lookAt, 0f);
        ahead.set(at).sub(look);
        float all = ahead.len();
        ahead.scl(1f / all);
        if (probe != null) {
            float taken = all - probe.free(look, ahead, all, rig.probeRadius, rig.probeMask, car);
            // In at once, out slowly.
            rig.shortened = cut || taken > rig.shortened ? taken
                    : rig.shortened + (taken - rig.shortened) * part(OUT_RATE, delta);
        }
        camera.position.set(look).mulAdd(ahead, all - rig.shortened);
        // Over the car, along the way, so that the road ahead takes most of the picture.
        look.mulAdd(way, 3f);
        camera.direction.set(look).sub(camera.position).nor();
        camera.up.set(Vector3.Y);
    }

    private void inside(VehicleCamera rig) {
        Vector3 eyes = rig.view == VehicleCamera.View.COCKPIT ? rig.cockpit : rig.bonnet;
        camera.position.set(eyes);
        turn.transform(camera.position).add(at);
        level.setFromAxis(Vector3.Y, MathUtils.atan2(ahead.x, ahead.z) * MathUtils.radiansToDegrees);
        level.slerp(turn, rig.tilt);
        camera.direction.set(0f, -0.06f, rig.back ? -1f : 1f).nor();
        level.transform(camera.direction);
        level.transform(camera.up.set(Vector3.Y));
    }

    private void shake(VehicleCamera rig, float delta) {
        rig.time += delta;
        rig.shake = MathUtils.clamp(rig.shake - SHAKE_FADES * delta * Math.max(0.1f, rig.shake), 0f, 1f);
        float much = rig.shake * rig.shake * 0.25f;
        if (much > 0.0005f) {
            camera.position.add(MathUtils.sin(rig.time * 61f) * much * 0.5f, MathUtils.sin(rig.time * 73f + 1f) * much,
                    MathUtils.sin(rig.time * 53f + 2f) * much * 0.5f);
        }
    }
}
