package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import dev.ember3d.input.PlayerInputs;
import dev.ember3d.render.Model;
import java.util.Objects;

/**
 * Aims the camera with every enabled {@link FollowCamera}, in {@code LATE} (F3-066): reads the player's turn or swings
 * back behind the target, applies {@link CameraZone}s, eases the point looked at, asks the {@link CameraProbe} for
 * room, then writes the pose with pixel snap and shake (a {@link CameraShake} on the same entity). With more than one
 * enabled rig the last one wins.
 */
@PublicApi
public final class FollowCameraSystem extends EntitySystem {

    /** Slower than this, in m/s, the target stands. */
    private static final float MOVES = 0.5f;
    /** A target that moves farther in one frame, in metres, was put there: the camera goes along at once. */
    static final float JUMP = 5f;
    /** How fast the way back ends, per second. */
    private static final float RETURN_EASE = 4f;
    /** How fast the camera goes out again, per second. */
    private static final float OUT_EASE = 4f;
    /** A ball this much larger than the camera's sees a wall or a door frame before it is in the way. */
    private static final float WIDER = 2.5f;
    /** Shown again this much farther than hidden. */
    private static final float SHOW = 1.1f;

    /** The one of the rig in hand. */
    private PerspectiveCamera camera;
    private final SeatCameras cameras;
    private final PlayerInputs seats;
    private final Time time;
    private Input input;
    private final CameraProbe probe;
    private final RigGuard guard;
    private final CameraZones zones;
    private final CameraPose pose = new CameraPose();
    private final Vector2 look = new Vector2();
    private final Vector2 drag = new Vector2();
    private final Vector3 at = new Vector3();
    private final Vector3 wanted = new Vector3();
    private final Vector3 from = new Vector3();
    private final Vector3 way = new Vector3();
    private final IntArray family = new IntArray();

    /**
     * A system aiming {@code camera} (usually {@code context.renderer().camera()}).
     *
     * @param probe finds walls; null: the camera goes through everything
     */
    public FollowCameraSystem(World world, PerspectiveCamera camera, Time time, Input input, CameraProbe probe) {
        this(world, camera, null, time, input, null, probe);
    }

    /** Several views (F3-181): each rig aims the camera of its {@link FollowCamera#seat} and hears that seat. */
    public FollowCameraSystem(World world, SeatCameras cameras, Time time, PlayerInputs seats, CameraProbe probe) {
        this(world, cameras.camera(0), cameras, time, seats.input(0), seats, probe);
    }

    private FollowCameraSystem(World world, PerspectiveCamera camera, SeatCameras cameras, Time time, Input input,
            PlayerInputs seats, CameraProbe probe) {
        super(Phase.LATE, world.family(FollowCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.cameras = cameras;
        this.seats = seats;
        this.time = Objects.requireNonNull(time, "time");
        this.input = Objects.requireNonNull(input, "input");
        this.probe = probe;
        this.guard = new RigGuard(world, cameras != null);
        this.zones = new CameraZones(world);
    }

    @Override
    protected void process(int entity, float delta) {
        FollowCamera rig = world().get(entity, FollowCamera.class);
        if (cameras != null) {
            camera = cameras.camera(rig.seat);
            input = seats.input(rig.seat);
        }
        if (!rig.enabled) {
            show(rig);
            return;
        }
        float minPitch = MathUtils.clamp(rig.minPitch, CameraPose.MIN_PITCH, CameraPose.MAX_PITCH);
        float maxPitch = MathUtils.clamp(rig.maxPitch, minPitch, CameraPose.MAX_PITCH);
        float minDistance = Math.max(CameraPose.MIN_DISTANCE, rig.minDistance);
        if (!rig.warned && (minPitch != rig.minPitch || maxPitch != rig.maxPitch || minDistance != rig.minDistance
                || !(rig.distance >= minDistance) || !(rig.probeRadius > 0f))) {
            rig.warned = true;
            RigGuard.LOG.warn("FollowCamera on " + RigGuard.name(world(), entity) + ": minPitch must be below maxPitch, "
                    + "both between -89 and 89, distance not below minDistance, and minDistance and probeRadius above 0 "
                    + "(were " + rig.minPitch + ", " + rig.maxPitch + ", " + rig.distance + ", " + rig.minDistance + ", "
                    + rig.probeRadius + "); clamped");
        }
        boolean looked = readInput(entity, rig, delta);
        rig.pitch = MathUtils.clamp(rig.pitch, minPitch, maxPitch);
        if (looked) {
            rig.idle = 0f;
            rig.returning = false;
        } else {
            rig.idle += delta;
        }
        int followed = rig.target == null ? World.NONE : rig.target.entity(world());
        if (followed != World.NONE && world().get(followed, Transform.class) == null) {
            followed = World.NONE;
        }
        if (followed != World.NONE) {
            world().transforms().getInterpolatedWorldPosition(followed, time.alpha(), at);
            boolean first = followed != rig.followed || at.dst2(rig.lastAt) > JUMP * JUMP;
            if (first) {
                show(rig);
            } else {
                swing(rig, delta);
            }
            zones.apply(rig.view, head(rig), rig.distance, rig.pitch, rig.yaw, rig.fieldOfView, delta);
            follow(rig, followed, first, delta);
            rig.followed = followed;
            rig.lastAt.set(at);
        } else {
            if (rig.followed != World.NONE) {
                show(rig);
                rig.followed = World.NONE;
            }
            zones.apply(rig.view, rig.focus, rig.distance, rig.pitch, rig.yaw, rig.fieldOfView, delta);
        }
        direction(rig.view.yaw, rig.view.pitch);
        room(rig, Math.max(minDistance, rig.view.distance), followed, delta);
        if (followed != World.NONE) {
            hide(rig, followed);
        }
        float fov = MathUtils.clamp(rig.view.fieldOfView, CameraPose.MIN_FOV, CameraPose.MAX_FOV);
        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        from.set(rig.focus);   // the snap moves a copy
        pose.place(camera, from, rig.view.yaw, MathUtils.clamp(rig.view.pitch, CameraPose.MIN_PITCH,
                CameraPose.MAX_PITCH), Math.max(CameraPose.MIN_DISTANCE, rig.actualDistance), fov, rig.pixelSnap, shake);
    }

    @Override
    protected void end() {
        guard.end();
    }

    /** Turns the rig as the player wants; true when they do. */
    private boolean readInput(int entity, FollowCamera rig, float delta) {
        look.setZero();
        if (rig.lookAxis != null && !rig.noAxis) {
            try {
                input.axis2(rig.lookAxis, look);
            } catch (IllegalArgumentException e) {
                rig.noAxis = true;
                RigGuard.LOG.warn("FollowCamera on " + RigGuard.name(world(), entity) + " does not turn with a stick: "
                        + e.getMessage() + ". Set lookAxis to one of them, or to null");
            }
        }
        input.lookDelta(drag).scl(rig.dragSpeed);
        if (look.isZero() && drag.isZero()) {
            return false;
        }
        if (!rig.view.fixedYaw) {
            rig.yaw -= look.x * rig.lookSpeed * delta + drag.x;   // seen from behind, right is -X
        }
        float turn = drag.y - look.y * rig.lookSpeed * delta;     // looking up takes the camera down
        rig.pitch += rig.invertPitch ? -turn : turn;
        return true;
    }

    /** Turns the rig behind a target that moves by itself, once the player has left it alone. */
    private void swing(FollowCamera rig, float delta) {
        if (!(delta > 0f) || !(rig.returnSpeed > 0f) || rig.view.fixedYaw) {
            return;
        }
        float vx = (at.x - rig.lastAt.x) / delta - rig.targetCarried.x;
        float vz = (at.z - rig.lastAt.z) / delta - rig.targetCarried.z;
        if (vx * vx + vz * vz < MOVES * MOVES) {
            return;
        }
        if (!rig.returning) {
            if (rig.idle < rig.returnDelay) {
                return;
            }
            rig.returning = true;
        }
        float turn = CameraPose.wrap(MathUtils.atan2(vx, vz) * MathUtils.radiansToDegrees - rig.yaw);
        float much = Math.abs(turn);
        if (much < 170f) {   // straight towards the camera either way is as good: keep to one
            rig.turnSign = Math.signum(turn);
        }
        rig.yaw += rig.turnSign * Math.min(rig.returnSpeed * delta, much * CameraPose.blend(RETURN_EASE, delta));
    }

    /** The point on the target's own axis at the height it is looked at. */
    private Vector3 head(FollowCamera rig) {
        return from.set(at.x, at.y + rig.focusOffset.y, at.z);
    }

    /** Moves the focus after the target, and never into a wall beside it. */
    private void follow(FollowCamera rig, int followed, boolean first, float delta) {
        float sin = MathUtils.sinDeg(rig.view.yaw);
        float cos = MathUtils.cosDeg(rig.view.yaw);
        wanted.set(at.x + rig.focusOffset.z * sin + rig.focusOffset.x * cos, at.y + rig.focusOffset.y,
                at.z + rig.focusOffset.z * cos - rig.focusOffset.x * sin);
        if (first) {
            rig.focus.set(wanted);
            rig.shortened = 0f;
        } else {
            CameraPose.follow(rig.focus, rig.lastWanted, wanted, rig.smoothing, delta);
        }
        rig.lastWanted.set(wanted);
        if (probe == null) {
            return;
        }
        head(rig);
        way.set(rig.focus).sub(from);
        float length = way.len();
        if (length > 1e-3f) {
            way.scl(1f / length);
            float free = probe.free(from, way, length, radius(rig), rig.probeMask, followed);
            if (free < length) {
                rig.focus.set(from).mulAdd(way, free);
            }
        }
    }

    /** From the focus to the camera. */
    private void direction(float yaw, float pitch) {
        float flat = MathUtils.cosDeg(pitch);
        way.set(-MathUtils.sinDeg(yaw) * flat, MathUtils.sinDeg(pitch), -MathUtils.cosDeg(yaw) * flat).nor();
    }

    /** In at once when a wall needs it, out gently; and in gently for walls that are only near. */
    private void room(FollowCamera rig, float distance, int followed, float delta) {
        if (probe == null) {
            rig.actualDistance = distance;
            return;
        }
        float radius = radius(rig);
        float free = probe.free(rig.focus, way, distance, radius, rig.probeMask, followed);
        float near = probe.free(rig.focus, way, distance, radius * WIDER, rig.probeMask, followed);
        float goal = near > radius ? Math.min(free, near) : free;   // a wall right beside the focus says nothing
        rig.shortened += (distance - goal - rig.shortened) * CameraPose.blend(OUT_EASE, delta);
        if (rig.shortened < 1e-3f) {
            rig.shortened = 0f;
        }
        rig.shortened = Math.max(rig.shortened, distance - free);
        rig.actualDistance = Math.max(0f, distance - rig.shortened);
    }

    private static float radius(FollowCamera rig) {
        return Math.max(0.01f, rig.probeRadius);
    }

    private void hide(FollowCamera rig, int followed) {
        if (rig.hidden.size > 0) {
            if (rig.actualDistance > rig.hideCloser * SHOW) {
                show(rig);
            }
            return;
        }
        if (rig.actualDistance >= rig.hideCloser) {
            return;
        }
        family.clear();
        family.add(followed);
        for (int i = 0; i < family.size; i++) {   // with what it holds and wears
            int entity = family.get(i);
            Model model = world().get(entity, Model.class);
            if (model != null && model.visible) {
                model.visible = false;
                rig.hidden.add(model);
            }
            world().transforms().getChildren(entity, family);
        }
    }

    private static void show(FollowCamera rig) {
        for (int i = 0; i < rig.hidden.size; i++) {
            rig.hidden.get(i).visible = true;
        }
        rig.hidden.clear();
    }
}
