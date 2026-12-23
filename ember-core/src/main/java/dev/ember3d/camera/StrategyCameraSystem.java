package dev.ember3d.camera;

import com.badlogic.gdx.Application.ApplicationType;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.input.Gestures;
import dev.ember3d.input.Input;
import java.util.Objects;

/**
 * Aims the camera with every enabled {@link StrategyCamera}, in {@code LATE} (F3-144). It runs on real time, so the
 * camera moves while the game is paused or fast. What is dragged or zoomed at stays under the pointer: the focus is
 * worked out from it, not from pixels moved. With more than one enabled rig the last one wins.
 */
@PublicApi
public final class StrategyCameraSystem extends EntitySystem {

    private static final int DRAG = 1;       // held by a button or one finger
    private static final int FINGERS = 2;
    private static final int WHEEL = 3;      // until the zoom has settled
    private static final int MARCH = 96;

    private final PerspectiveCamera camera;
    private final Time time;
    private final Input input;
    private final Gestures gestures;
    private final RigGuard guard;
    private final CameraPose pose = new CameraPose();
    private final Vector3 direction = new Vector3();
    private final Vector3 right = new Vector3();
    private final Vector3 up = new Vector3();
    private final Vector3 eye = new Vector3();
    private final Vector3 ray = new Vector3();
    private final Vector3 target = new Vector3();
    private final Vector2 pointer = new Vector2();
    private final Vector2 from = new Vector2();
    private final Vector2 firstPointer = new Vector2(Float.NaN, 0f);
    private boolean mouseMoved;
    private CameraGround ground;
    private float distance;
    private float pitch;

    /** A system aiming {@code camera} (usually {@code context.renderer().camera()}) from {@code input}. */
    public StrategyCameraSystem(World world, PerspectiveCamera camera, Time time, Input input) {
        super(Phase.LATE, world.family(StrategyCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.time = Objects.requireNonNull(time, "time");
        this.input = Objects.requireNonNull(input, "input");
        this.gestures = new Gestures(input, time);
        this.guard = new RigGuard(world);
    }

    /** What the camera keeps to; null (the default) for a plane at the focus' own height. */
    public StrategyCameraSystem setGround(CameraGround ground) {
        this.ground = ground;
        return this;
    }

    @Override
    public boolean runsWhenPaused() {
        return true;
    }

    @Override
    protected void begin() {
        gestures.update();
        input.pointerScreen(pointer);
        if (Float.isNaN(firstPointer.x)) {
            firstPointer.set(pointer);
        } else if (!mouseMoved) {
            mouseMoved = !firstPointer.epsilonEquals(pointer, 0.5f);   // it may lie at the edge, untouched
        }
    }

    @Override
    protected void process(int entity, float scaled) {
        StrategyCamera rig = world().get(entity, StrategyCamera.class);
        if (!rig.enabled) {
            return;
        }
        float delta = time.unscaledDelta();
        if (!rig.started) {
            rig.started = true;
            rig.jumped = true;
            rig.zoom = MathUtils.clamp(rig.zoom, 0f, 1f);
            rig.currentZoom = rig.zoom;
            rig.currentYaw = rig.yaw;
        }
        shape(rig);
        readPointers(rig);
        float blend = CameraPose.blend(rig.smoothing, delta);
        if (rig.turnable) {
            rig.yaw += MathUtils.clamp(rig.turn, -1f, 1f) * rig.turnSpeed * delta;
        }
        rig.zoom = MathUtils.clamp(rig.zoom, 0f, 1f);
        rig.currentYaw += (rig.yaw - rig.currentYaw) * blend;
        rig.currentZoom += (rig.zoom - rig.currentZoom) * blend;
        if (Math.abs(rig.zoom - rig.currentZoom) < 1e-4f) {
            rig.currentZoom = rig.zoom;
            if (rig.grabbing == WHEEL) {
                rig.grabbing = 0;
            }
        }
        move(rig, delta, blend);
        clamp(rig);
        if (ground != null) {
            float height = ground.heightAt(rig.focus.x, rig.focus.z);
            rig.focus.y = rig.jumped ? height
                    : rig.focus.y + (height - rig.focus.y) * CameraPose.blend(rig.smoothing * 0.7f, delta);
        }
        rig.jumped = false;
        shape(rig);
        if (rig.grabbing != 0) {
            holdGrab(rig);
            clamp(rig);
        }
        float lift = eye(rig);
        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        target.set(rig.focus).add(0f, lift, 0f);
        pose.place(camera, target, rig.currentYaw, pitch, distance, fov(rig), 0f, shake);
    }

    @Override
    protected void end() {
        guard.end();
    }

    private void readPointers(StrategyCamera rig) {
        if (!rig.pointerInput) {
            rig.grabbing = 0;
            return;
        }
        if (gestures.twoFingers(pointer)) {
            if (rig.grabbing != FINGERS) {
                grab(rig, FINGERS, pointer.x, pointer.y);
            }
            rig.grabX = pointer.x;
            rig.grabY = pointer.y;
            float ratio = Math.max(1.01f, rig.farDistance / Math.max(CameraPose.MIN_DISTANCE, rig.nearDistance));
            rig.zoom = MathUtils.clamp(rig.zoom - (float) (Math.log(gestures.pinch()) / Math.log(ratio)), 0f, 1f);
            rig.currentZoom = rig.zoom;
            if (rig.turnable) {
                rig.yaw += gestures.turn();
                rig.currentYaw = rig.yaw;
            }
            return;
        }
        boolean dragged = false;
        if (rig.dragAction != null && input.pressed(rig.dragAction)) {
            input.pointerScreen(pointer);
            from.set(pointer);
            dragged = true;
        } else if (rig.fingerDrag && gestures.dragging(from, pointer) && !gestures.dragHeld()) {
            dragged = true;
        }
        if (dragged) {
            if (rig.grabbing != DRAG) {
                grab(rig, DRAG, from.x, from.y);
            }
            rig.grabX = pointer.x;
            rig.grabY = pointer.y;
            return;
        }
        if (rig.grabbing != WHEEL) {
            rig.grabbing = 0;
        }
        float wheel = input.scrolled();
        if (wheel != 0f) {
            input.pointerScreen(pointer);
            grab(rig, WHEEL, pointer.x, pointer.y);
            rig.zoom += wheel * rig.wheelZoom;
        }
    }

    private void move(StrategyCamera rig, float delta, float blend) {
        float x = MathUtils.clamp(rig.move.x, -1f, 1f);
        float y = MathUtils.clamp(rig.move.y, -1f, 1f);
        if (rig.screenEdge && mouseMoved && rig.grabbing != DRAG && rig.grabbing != FINGERS
                && (Gdx.app == null || Gdx.app.getType() != ApplicationType.Android)) {
            input.pointerScreen(pointer);
            x = pointer.x <= rig.edgePixels ? -1f : pointer.x >= width() - 1f - rig.edgePixels ? 1f : x;
            y = pointer.y <= rig.edgePixels ? 1f : pointer.y >= height() - 1f - rig.edgePixels ? -1f : y;
        }
        boolean wanted = x != 0f || y != 0f;
        if (wanted || rig.grabbing != 0) {
            rig.glideLength = 0f;
        }
        if (wanted) {
            rig.grabbing = 0;
        }
        if (rig.glideLength > 0f) {
            rig.glideTime += delta;
            float t = Math.min(1f, rig.glideTime / rig.glideLength);
            float s = t * t * (3f - 2f * t);
            rig.focus.x = MathUtils.lerp(rig.glideFrom.x, rig.glideTo.x, s);
            rig.focus.z = MathUtils.lerp(rig.glideFrom.y, rig.glideTo.y, s);
            if (t >= 1f) {
                rig.glideLength = 0f;
            }
            return;
        }
        if (rig.grabbing != 0) {
            rig.velocity.setZero();
            return;
        }
        float length = Math.max(1f, (float) Math.sqrt(x * x + y * y));
        float speed = rig.moveSpeed * distance / length;
        float sin = MathUtils.sinDeg(rig.currentYaw);
        float cos = MathUtils.cosDeg(rig.currentYaw);
        float wantX = (sin * y - cos * x) * speed;
        float wantZ = (cos * y + sin * x) * speed;
        rig.velocity.x += (wantX - rig.velocity.x) * blend;
        rig.velocity.y += (wantZ - rig.velocity.y) * blend;
        rig.focus.x += rig.velocity.x * delta;
        rig.focus.z += rig.velocity.y * delta;
    }

    /** Distance, pitch and axes for the current zoom and yaw. */
    private void shape(StrategyCamera rig) {
        float near = Math.max(CameraPose.MIN_DISTANCE, rig.nearDistance);
        float far = Math.max(near, rig.farDistance);
        distance = near * (float) Math.pow(far / near, rig.currentZoom);   // each step looks alike
        pitch = MathUtils.clamp(MathUtils.lerp(rig.nearPitch, rig.farPitch, rig.currentZoom), 5f, CameraPose.MAX_PITCH);
        CameraPose.direction(rig.currentYaw, pitch, direction);
        right.set(direction).crs(Vector3.Y).nor();
        up.set(right).crs(direction).nor();
    }

    /** Places {@link #eye}; returns how far it had to be lifted over a hill. */
    private float eye(StrategyCamera rig) {
        eye.set(rig.focus).mulAdd(direction, -distance);
        if (ground == null) {
            return 0f;
        }
        float lift = Math.max(0f, ground.heightAt(eye.x, eye.z) + rig.clearance - eye.y);
        eye.y += lift;
        return lift;
    }

    private void ray(StrategyCamera rig, float x, float y) {
        float w = width();
        float h = height();
        float tan = (float) Math.tan(Math.toRadians(fov(rig)) / 2.0);
        ray.set(direction).mulAdd(right, (2f * x / w - 1f) * tan * w / h).mulAdd(up, (1f - 2f * y / h) * tan).nor();
    }

    /** Takes hold of the ground under a window point, as the camera stands now. */
    private void grab(StrategyCamera rig, int how, float x, float y) {
        rig.grabbing = 0;
        eye(rig);
        ray(rig, x, y);
        if (ray.y > -0.02f) {
            return;   // the sky
        }
        float hit = (rig.focus.y - eye.y) / ray.y;
        if (ground != null) {
            float step = distance * 4f / MARCH;
            float t = 0f;
            for (int i = 1; i <= MARCH; i++) {
                float next = i * step;
                if (above(next) <= 0f) {
                    float low = t;
                    float high = next;
                    for (int k = 0; k < 16; k++) {
                        float middle = (low + high) / 2f;
                        if (above(middle) <= 0f) {
                            high = middle;
                        } else {
                            low = middle;
                        }
                    }
                    hit = high;
                    break;
                }
                t = next;
            }
        }
        rig.grab.set(eye).mulAdd(ray, hit);
        rig.grabX = x;
        rig.grabY = y;
        rig.grabbing = how;
    }

    private float above(float t) {
        float x = eye.x + ray.x * t;
        float z = eye.z + ray.z * t;
        return eye.y + ray.y * t - ground.heightAt(x, z);
    }

    /** Moves the focus so that the grabbed point is under its window point again. */
    private void holdGrab(StrategyCamera rig) {
        ray(rig, rig.grabX, rig.grabY);
        if (ray.y > -0.02f) {
            return;
        }
        for (int i = 0; i < 4; i++) {   // once is exact, but for the lift over hills
            eye(rig);
            float t = (rig.grab.y - eye.y) / ray.y;
            float dx = rig.grab.x - eye.x - ray.x * t;
            float dz = rig.grab.z - eye.z - ray.z * t;
            rig.focus.x += dx;
            rig.focus.z += dz;
            if (Math.abs(dx) + Math.abs(dz) < 1e-4f) {
                return;
            }
        }
    }

    private static float fov(StrategyCamera rig) {
        return MathUtils.clamp(rig.fieldOfView, CameraPose.MIN_FOV, CameraPose.MAX_FOV);
    }

    private float width() {
        return Gdx.graphics == null ? camera.viewportWidth : Gdx.graphics.getWidth();
    }

    private float height() {
        return Gdx.graphics == null ? camera.viewportHeight : Gdx.graphics.getHeight();
    }

    private static void clamp(StrategyCamera rig) {
        if (rig.bounds != null) {
            rig.focus.x = MathUtils.clamp(rig.focus.x, rig.bounds.x, rig.bounds.x + rig.bounds.width);
            rig.focus.z = MathUtils.clamp(rig.focus.z, rig.bounds.y, rig.bounds.y + rig.bounds.height);
        }
    }
}
