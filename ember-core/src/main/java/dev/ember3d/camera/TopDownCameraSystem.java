package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Aims the camera with every enabled {@link TopDownCamera}, in {@code LATE} (F3-019). Per frame: the target's
 * interpolated position plus the offset, the dead zone, smoothing, look-ahead, bounds, then the pose, pixel snap and
 * shake (a {@link CameraShake} on the same entity). With more than one enabled rig the last one wins.
 */
@PublicApi
public final class TopDownCameraSystem extends EntitySystem {

    private final PerspectiveCamera camera;
    private final SeatCameras seats;
    private final Time time;
    private final RigGuard guard;
    private final CameraPose pose = new CameraPose();
    private final Vector3 target = new Vector3();
    private final Vector3 desiredLookAhead = new Vector3();

    /** A system aiming {@code camera} (usually {@code context.renderer().camera()}). */
    public TopDownCameraSystem(World world, PerspectiveCamera camera, Time time) {
        this(world, Objects.requireNonNull(camera, "camera"), null, time);
    }

    /** Several views (F3-181): each rig aims the camera of its {@link TopDownCamera#seat}. */
    public TopDownCameraSystem(World world, SeatCameras seats, Time time) {
        this(world, null, Objects.requireNonNull(seats, "seats"), time);
    }

    private TopDownCameraSystem(World world, PerspectiveCamera camera, SeatCameras seats, Time time) {
        super(Phase.LATE, world.family(TopDownCamera.class));
        this.camera = camera;
        this.seats = seats;
        this.time = Objects.requireNonNull(time, "time");
        this.guard = new RigGuard(world, seats != null);
    }

    @Override
    protected void process(int entity, float delta) {
        TopDownCamera rig = world().get(entity, TopDownCamera.class);
        if (!rig.enabled) {
            return;
        }
        if (followTarget(rig, delta)) {
            updateLookAhead(rig, delta);
            rig.focus.set(rig.base).add(rig.lookAheadOffset);
        } else {
            rig.base.set(rig.focus);
        }
        clamp(rig.focus, rig.bounds);
        float pitch = MathUtils.clamp(rig.pitch, 5f, CameraPose.MAX_PITCH);
        float distance = Math.max(CameraPose.MIN_DISTANCE, rig.distance);
        float fov = MathUtils.clamp(rig.fieldOfView, CameraPose.MIN_FOV, CameraPose.MAX_FOV);
        if (!rig.warned && (pitch != rig.pitch || distance != rig.distance || fov != rig.fieldOfView)) {
            rig.warned = true;
            RigGuard.LOG.warn("TopDownCamera on entity " + entity + ": pitch must be 5..89, distance above 0 "
                    + "and fieldOfView 1..170 (were " + rig.pitch + ", " + rig.distance + ", " + rig.fieldOfView
                    + "); clamped");
        }
        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        target.set(rig.focus);   // the snap moves a copy, so the eased focus itself stays smooth
        pose.place(seats == null ? camera : seats.camera(rig.seat), target, rig.yaw, pitch, distance, fov,
                rig.pixelSnap, shake);
    }

    @Override
    protected void end() {
        guard.end();
    }

    /** Moves {@code rig.base} after the target; false when there is no live target. */
    private boolean followTarget(TopDownCamera rig, float delta) {
        int entity = rig.target == null ? World.NONE : rig.target.entity(world());
        if (entity == World.NONE || world().get(entity, Transform.class) == null) {
            rig.following = false;
            return false;
        }
        world().transforms().getInterpolatedWorldPosition(entity, time.alpha(), target).add(rig.focusOffset);
        if (!rig.following) {
            rig.following = true;
            rig.base.set(target);
            rig.lastTarget.set(target);
            rig.velocity.setZero();
            rig.lookAheadOffset.setZero();
        }
        if (delta > 0f) {
            rig.velocity.set(target).sub(rig.lastTarget).scl(1f / delta);
        }
        rig.lastTarget.set(target);
        float desiredX = deadZoneAxis(rig.base.x, target.x, rig.deadZone.x);
        float desiredZ = deadZoneAxis(rig.base.z, target.z, rig.deadZone.y);
        float blend = CameraPose.blend(rig.smoothing, delta);
        rig.base.x += (desiredX - rig.base.x) * blend;
        rig.base.y += (target.y - rig.base.y) * blend;
        rig.base.z += (desiredZ - rig.base.z) * blend;
        return true;
    }

    private void updateLookAhead(TopDownCamera rig, float delta) {
        desiredLookAhead.setZero();
        if (rig.lookAhead > 0f) {
            float aimLength = (float) Math.sqrt(rig.aim.x * rig.aim.x + rig.aim.z * rig.aim.z);
            if (aimLength > 1e-4f) {
                desiredLookAhead.set(rig.aim.x / aimLength, 0f, rig.aim.z / aimLength).scl(rig.lookAhead);
            } else {
                float speed = (float) Math.sqrt(rig.velocity.x * rig.velocity.x + rig.velocity.z * rig.velocity.z);
                if (speed > 1e-3f) {
                    float amount = rig.lookAhead * Math.min(1f, speed / Math.max(1e-3f, rig.lookAheadSpeed));
                    desiredLookAhead.set(rig.velocity.x / speed, 0f, rig.velocity.z / speed).scl(amount);
                }
            }
        }
        float blend = CameraPose.blend(rig.lookAheadSmoothing, delta);
        rig.lookAheadOffset.add((desiredLookAhead.x - rig.lookAheadOffset.x) * blend, 0f,
                (desiredLookAhead.z - rig.lookAheadOffset.z) * blend);
    }

    /** The camera coordinate that keeps the target inside a zone of {@code size} centred on the camera (one axis). */
    static float deadZoneAxis(float camera, float target, float size) {
        float half = Math.max(0f, size) / 2f;
        if (target < camera - half) {
            return target + half;
        }
        if (target > camera + half) {
            return target - half;
        }
        return camera;
    }

    private static void clamp(Vector3 focus, Rectangle bounds) {
        if (bounds == null) {
            return;
        }
        focus.x = MathUtils.clamp(focus.x, bounds.x, bounds.x + bounds.width);
        focus.z = MathUtils.clamp(focus.z, bounds.y, bounds.y + bounds.height);
    }
}
