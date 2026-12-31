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
 * Aims the camera with every enabled {@link ShoulderCamera}, in {@code LATE} (F3-161): reads the player's turn, finds
 * room beside and behind the character, fades it, and finds what the cross points at. A {@link CameraShake} on the same
 * entity shakes the picture, not the cross.
 */
@PublicApi
public final class ShoulderCameraSystem extends EntitySystem {

    /** A target that moves farther in one frame, in metres, was put there. */
    private static final float JUMP = 5f;
    /** How fast the camera goes out again, per second. */
    private static final float OUT_EASE = 5f;
    /** A ball this much larger than the camera's sees a corner before it is in the way. */
    private static final float WIDER = 2.2f;

    /** The one of the rig in hand. */
    private PerspectiveCamera camera;
    private final SeatCameras cameras;
    private final PlayerInputs seats;
    private final Time time;
    private Input input;
    private final CameraProbe probe;
    private final RigGuard guard;
    private final CameraPose pose = new CameraPose();
    private final Vector2 look = new Vector2();
    private final Vector2 drag = new Vector2();
    private final Vector3 at = new Vector3();
    private final Vector3 head = new Vector3();
    private final Vector3 way = new Vector3();
    private final Vector3 focus = new Vector3();
    private final IntArray family = new IntArray();

    /**
     * A system aiming {@code camera} (usually {@code context.renderer().camera()}).
     *
     * @param probe finds walls and what the cross points at; null: the camera goes through everything, and the cross
     *              points at nothing
     */
    public ShoulderCameraSystem(World world, PerspectiveCamera camera, Time time, Input input, CameraProbe probe) {
        this(world, camera, null, time, input, null, probe);
    }

    /** Several views (F3-181): each rig aims the camera of its {@link ShoulderCamera#seat} and hears that seat. */
    public ShoulderCameraSystem(World world, SeatCameras cameras, Time time, PlayerInputs seats, CameraProbe probe) {
        this(world, cameras.camera(0), cameras, time, seats.input(0), seats, probe);
    }

    private ShoulderCameraSystem(World world, PerspectiveCamera camera, SeatCameras cameras, Time time, Input input,
            PlayerInputs seats, CameraProbe probe) {
        super(Phase.LATE, world.family(ShoulderCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.cameras = cameras;
        this.seats = seats;
        this.time = Objects.requireNonNull(time, "time");
        this.input = Objects.requireNonNull(input, "input");
        this.probe = probe;
        this.guard = new RigGuard(world, cameras != null);
    }

    @Override
    protected void process(int entity, float delta) {
        ShoulderCamera rig = world().get(entity, ShoulderCamera.class);
        if (cameras != null) {
            camera = cameras.camera(rig.seat);
            input = seats.input(rig.seat);
        }
        if (!rig.enabled) {
            show(rig);
            return;
        }
        if (!rig.warned && !(rig.minPitch < rig.maxPitch && rig.minPitch >= CameraPose.MIN_PITCH
                && rig.maxPitch <= CameraPose.MAX_PITCH && rig.probeRadius > 0f && rig.fadeTo < rig.fadeFrom)) {
            rig.warned = true;
            RigGuard.LOG.warn("ShoulderCamera on " + RigGuard.name(world(), entity) + ": minPitch must be below maxPitch, "
                    + "both between -89 and 89, probeRadius above 0 and fadeTo below fadeFrom (were " + rig.minPitch
                    + ", " + rig.maxPitch + ", " + rig.probeRadius + ", " + rig.fadeTo + ", " + rig.fadeFrom + ")");
        }
        float aim = MathUtils.clamp(rig.aim, 0f, 1f);
        float fov = MathUtils.clamp(MathUtils.lerp(rig.fieldOfView, rig.aimFieldOfView, aim), CameraPose.MIN_FOV,
                CameraPose.MAX_FOV);
        comeBack(rig, delta);
        readInput(entity, rig, fov, delta);
        rig.pitch = MathUtils.clamp(rig.pitch, Math.max(CameraPose.MIN_PITCH, rig.minPitch),
                Math.min(CameraPose.MAX_PITCH, Math.max(rig.minPitch, rig.maxPitch)));
        CameraPose.direction(rig.yaw, -rig.pitch, rig.ahead);
        int followed = rig.target == null ? World.NONE : rig.target.entity(world());
        if (followed != World.NONE && world().get(followed, Transform.class) == null) {
            followed = World.NONE;
        }
        if (followed != World.NONE) {
            place(rig, followed, aim, delta);
        } else {
            rig.eye.set(camera.position);
            rig.shoulder.set(camera.position);
            show(rig);
        }
        rig.followed = followed;
        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        focus.set(rig.eye).add(rig.ahead);
        pose.place(camera, focus, rig.yaw, -rig.pitch, 1f, fov, 0f, shake);
        point(rig, followed);
    }

    @Override
    protected void end() {
        guard.end();
    }

    private static void comeBack(ShoulderCamera rig, float delta) {
        float back = CameraPose.blend(Math.max(0.01f, rig.kickReturn), delta);
        rig.pitch -= rig.kickPitch * back;
        rig.yaw -= rig.kickYaw * back;
        rig.kickPitch -= rig.kickPitch * back;
        rig.kickYaw -= rig.kickYaw * back;
    }

    private void readInput(int entity, ShoulderCamera rig, float fov, float delta) {
        look.setZero();
        if (rig.lookAxis != null && !rig.noAxis) {
            try {
                input.axis2(rig.lookAxis, look);
            } catch (IllegalArgumentException e) {
                rig.noAxis = true;
                RigGuard.LOG.warn("ShoulderCamera on " + RigGuard.name(world(), entity)
                        + " does not turn with a stick: " + e.getMessage() + ". Set lookAxis to one of them, or to null");
            }
        }
        float narrow = (float) (Math.tan(Math.toRadians(fov / 2.0)) / Math.tan(Math.toRadians(Math.max(1f, rig.fieldOfView)
                / 2.0)));
        float stick = rig.lookSpeed * MathUtils.clamp(rig.lookShare, 0f, 1f) * narrow * delta;
        input.lookDelta(drag).scl(rig.dragSpeed * narrow);
        rig.yaw -= look.x * stick + drag.x;
        float up = look.y * stick - drag.y;
        rig.pitch += rig.invertPitch ? -up : up;
    }

    private void place(ShoulderCamera rig, int followed, float aim, float delta) {
        world().transforms().getInterpolatedWorldPosition(followed, time.alpha(), at);
        boolean first = followed != rig.followed || at.dst2(rig.lastAt) > JUMP * JUMP;
        float wanted = rig.side < 0 ? -1f : 1f;
        if (first) {
            rig.behind = 0f;
            rig.sideShort = 0f;
            rig.backShort = 0f;
            rig.sideNow = wanted;
            show(rig);
        } else {   // stairs do not shake the picture
            rig.behind = MathUtils.clamp(rig.behind + at.y - rig.lastAt.y, -0.6f, 0.6f);
            rig.behind -= rig.behind * CameraPose.blend(rig.stepSmoothing, delta);
            float turn = rig.sideSeconds > 0f ? 2f * delta / rig.sideSeconds : 2f;
            rig.sideNow += MathUtils.clamp(wanted - rig.sideNow, -turn, turn);
        }
        rig.lastAt.set(at);
        float x = MathUtils.lerp(rig.free.x, rig.aiming.x, aim) * rig.sideNow;
        float y = MathUtils.lerp(rig.free.y, rig.aiming.y, aim) - rig.lowered;
        float z = Math.max(CameraPose.MIN_DISTANCE, MathUtils.lerp(rig.free.z, rig.aiming.z, aim));
        head.set(at.x, at.y + y - rig.behind, at.z);
        float aside = Math.abs(x);
        way.set(-MathUtils.cosDeg(rig.yaw), 0f, MathUtils.sinDeg(rig.yaw)).scl(x < 0f ? -1f : 1f);
        rig.sideShort = room(rig, head, aside, rig.sideShort, followed, delta);
        rig.shoulder.set(head).mulAdd(way, Math.max(0f, aside - rig.sideShort));
        way.set(rig.ahead).scl(-1f);
        rig.backShort = room(rig, rig.shoulder, z, rig.backShort, followed, delta);
        rig.eye.set(rig.shoulder).mulAdd(way, Math.max(0f, z - rig.backShort));
        fade(rig, followed);
    }

    /** What walls take from a way: in at once when one needs it, a little before when one is near, and out gently. */
    private float room(ShoulderCamera rig, Vector3 from, float distance, float now, int followed, float delta) {
        if (probe == null || distance < 1e-4f) {
            return 0f;
        }
        float radius = Math.max(0.01f, rig.probeRadius);
        float free = probe.free(from, way, distance, radius, rig.probeMask, followed);
        float near = probe.free(from, way, distance, radius * WIDER, rig.probeMask, followed);
        float goal = near > radius ? Math.min(free, near) : free;
        float next = now + (distance - goal - now) * CameraPose.blend(OUT_EASE, delta);
        return Math.max(next < 1e-3f ? 0f : next, distance - free);
    }

    /** By how near the camera is to the line from the target's feet to its head. */
    private void fade(ShoulderCamera rig, int followed) {
        float dx = rig.eye.x - at.x;
        float dz = rig.eye.z - at.z;
        float dy = Math.max(0f, rig.eye.y - head.y);
        float far = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        rig.shown = MathUtils.clamp((far - rig.fadeTo) / Math.max(1e-3f, rig.fadeFrom - rig.fadeTo), 0f, 1f);
        if (rig.shown >= 1f) {
            show(rig);
            return;
        }
        rig.faded.clear();
        family.clear();
        family.add(followed);
        for (int i = 0; i < family.size; i++) {   // with what it holds and wears
            int entity = family.get(i);
            Model model = world().get(entity, Model.class);
            if (model != null) {
                model.shown = rig.shown;
                rig.faded.add(model);
            }
            world().transforms().getChildren(entity, family);
        }
    }

    private static void show(ShoulderCamera rig) {
        rig.shown = 1f;
        for (int i = 0; i < rig.faded.size; i++) {
            rig.faded.get(i).shown = 1f;
        }
        rig.faded.clear();
    }

    /** From beside the shoulder: what is between it and the camera is behind the character. */
    private void point(ShoulderCamera rig, int followed) {
        float free = probe == null ? rig.reach
                : probe.ray(rig.shoulder, rig.ahead, rig.reach, rig.pointMask, followed);
        rig.pointsAt = free < rig.reach;
        rig.pointed.set(rig.shoulder).mulAdd(rig.ahead, free);
    }
}
