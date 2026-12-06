package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Input;
import java.util.Objects;

/**
 * Aims the camera with every enabled {@link OrbitCamera}, in {@code LATE} (F3-019): reads drag, pinch and wheel
 * input, auto-rotates, eases yaw, pitch and distance, then writes the pose with pixel snap and shake (a
 * {@link CameraShake} on the same entity). With more than one enabled rig the last one wins.
 */
@PublicApi
public final class OrbitCameraSystem extends EntitySystem {

    private final PerspectiveCamera camera;
    private final Time time;
    private final Input input;
    private final RigGuard guard;
    private final CameraPose pose = new CameraPose();
    private final Vector2 drag = new Vector2();
    private final Vector2 first = new Vector2();
    private final Vector2 second = new Vector2();
    private final Vector3 target = new Vector3();

    /** A system aiming {@code camera} (usually {@code context.renderer().camera()}) from {@code input}. */
    public OrbitCameraSystem(World world, PerspectiveCamera camera, Time time, Input input) {
        super(Phase.LATE, world.family(OrbitCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.time = Objects.requireNonNull(time, "time");
        this.input = Objects.requireNonNull(input, "input");
        this.guard = new RigGuard(world);
    }

    @Override
    protected void process(int entity, float delta) {
        OrbitCamera rig = world().get(entity, OrbitCamera.class);
        if (!rig.enabled) {
            return;
        }
        boolean touched = rig.pointerInput && readInput(rig);
        rig.idle = touched ? 0f : rig.idle + delta;
        if (rig.autoRotate != 0f && rig.idle >= rig.autoRotatePause) {
            rig.yaw += rig.autoRotate * delta;
        }
        float minPitch = MathUtils.clamp(rig.minPitch, CameraPose.MIN_PITCH, CameraPose.MAX_PITCH);
        float maxPitch = MathUtils.clamp(rig.maxPitch, minPitch, CameraPose.MAX_PITCH);
        float minDistance = Math.max(CameraPose.MIN_DISTANCE, rig.minDistance);
        float maxDistance = Math.max(minDistance, rig.maxDistance);
        rig.pitch = MathUtils.clamp(rig.pitch, minPitch, maxPitch);
        rig.distance = MathUtils.clamp(rig.distance, minDistance, maxDistance);
        if (!rig.started) {
            rig.started = true;
            rig.currentYaw = rig.yaw;
            rig.currentPitch = rig.pitch;
            rig.currentDistance = rig.distance;
        } else {
            float blend = CameraPose.blend(rig.smoothing, delta);
            rig.currentYaw += (rig.yaw - rig.currentYaw) * blend;
            rig.currentPitch += (rig.pitch - rig.currentPitch) * blend;
            rig.currentDistance += (rig.distance - rig.currentDistance) * blend;
        }
        int followed = rig.target == null ? World.NONE : rig.target.entity(world());
        if (followed != World.NONE && world().get(followed, Transform.class) != null) {
            world().transforms().getInterpolatedWorldPosition(followed, time.alpha(), target);
            rig.focus.set(target).add(rig.focusOffset);
        }
        float fov = MathUtils.clamp(rig.fieldOfView, CameraPose.MIN_FOV, CameraPose.MAX_FOV);
        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        target.set(rig.focus);   // the snap moves a copy: the orbit point itself stays where the game put it
        pose.place(camera, target, rig.currentYaw, rig.currentPitch, rig.currentDistance, fov, rig.pixelSnap, shake);
    }

    @Override
    protected void end() {
        guard.end();
    }

    /** Applies drag, pinch and wheel to the desired values; true when any of them moved. */
    private boolean readInput(OrbitCamera rig) {
        boolean touched = false;
        if (input.maxPointers() > 1 && input.pointerDown(0) && input.pointerDown(1)) {
            float spread = input.pointerScreen(0, first).dst(input.pointerScreen(1, second));
            if (rig.lastPinch > 0f && spread > 0f) {
                rig.distance *= rig.lastPinch / spread;
                touched = true;
            }
            rig.lastPinch = spread;
        } else {
            rig.lastPinch = 0f;
            input.dragDelta(drag);
            if (!drag.isZero()) {
                rig.yaw -= drag.x * rig.dragDegreesPerPixel;
                rig.pitch += drag.y * rig.dragDegreesPerPixel;
                touched = true;
            }
        }
        float wheel = input.scrolled();
        if (wheel != 0f) {
            rig.distance *= (float) Math.pow(rig.wheelZoom, wheel);
            touched = true;
        }
        return touched;
    }
}
