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
 * Aims the camera with every enabled {@link SideCamera}, in {@code LATE} (F3-066): dead zone, look-ahead, height after
 * landings, {@link CameraZone}s and limits, then the pose with pixel snap and shake (a {@link CameraShake} on the same
 * entity). With more than one enabled rig the last one wins.
 */
@PublicApi
public final class SideCameraSystem extends EntitySystem {

    /** The target may rise to this part of the upper half of the picture before the camera goes along. */
    private static final float RISE = 0.7f;
    /** The target is never farther from the middle than this part of half the picture. */
    private static final float INSIDE = 0.85f;
    /** In this many time constants a change is all but done. */
    private static final float NEARLY = 3f;

    private final PerspectiveCamera camera;
    private final Time time;
    private final RigGuard guard;
    private final CameraZones zones;
    private final CameraPose pose = new CameraPose();
    private final Vector3 at = new Vector3();
    private final Vector3 aim = new Vector3();
    private final Rectangle limits = new Rectangle();

    /** A system aiming {@code camera} (usually {@code context.renderer().camera()}). */
    public SideCameraSystem(World world, PerspectiveCamera camera, Time time) {
        super(Phase.LATE, world.family(SideCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.time = Objects.requireNonNull(time, "time");
        this.guard = new RigGuard(world);
        this.zones = new CameraZones(world);
    }

    @Override
    protected void process(int entity, float delta) {
        SideCamera rig = world().get(entity, SideCamera.class);
        if (!rig.enabled) {
            return;
        }
        float length = (float) Math.sqrt(rig.axis.x * rig.axis.x + rig.axis.z * rig.axis.z);
        float ax = length > 1e-4f ? rig.axis.x / length : 1f;
        float az = length > 1e-4f ? rig.axis.z / length : 0f;
        float pitch = MathUtils.clamp(rig.pitch, CameraPose.MIN_PITCH, CameraPose.MAX_PITCH);
        float distance = Math.max(CameraPose.MIN_DISTANCE, rig.distance);
        float fov = MathUtils.clamp(rig.fieldOfView, CameraPose.MIN_FOV, CameraPose.MAX_FOV);
        if (!rig.warned && (!(length > 1e-4f) || pitch != rig.pitch || distance != rig.distance
                || fov != rig.fieldOfView)) {
            rig.warned = true;
            RigGuard.LOG.warn("SideCamera on " + RigGuard.name(world(), entity) + ": axis needs a length on the ground, "
                    + "pitch must be -89..89, distance above 0 and fieldOfView 1..170 (were " + rig.axis + ", "
                    + rig.pitch + ", " + rig.distance + ", " + rig.fieldOfView + "); clamped");
        }
        // Across the axis, so that the axis goes to the right in the picture.
        float yaw = MathUtils.atan2(az, -ax) * MathUtils.radiansToDegrees;
        int followed = rig.target == null ? World.NONE : rig.target.entity(world());
        if (followed != World.NONE && world().get(followed, Transform.class) == null) {
            followed = World.NONE;
        }
        if (followed != World.NONE) {
            world().transforms().getInterpolatedWorldPosition(followed, time.alpha(), at).add(0f, rig.height, 0f);
            boolean first = followed != rig.followed
                    || at.dst2(rig.lastAt) > FollowCameraSystem.JUMP * FollowCameraSystem.JUMP;
            zones.apply(rig.view, at, distance, pitch, yaw, fov, delta);
            if (first) {
                rig.base.set(at);
                rig.side = 0f;
                rig.ahead = 0f;
                rig.view.progress = 1f;
            } else {
                follow(rig, ax, az, delta);
            }
            rig.lastAt.set(at);
            rig.focus.set(rig.base).add(ax * rig.ahead, 0f, az * rig.ahead);
            limit(rig, ax, az);
        } else {
            zones.apply(rig.view, rig.focus, distance, pitch, yaw, fov, delta);
        }
        rig.followed = followed;
        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        aim.set(rig.focus);   // the snap moves a copy
        pose.place(camera, aim, rig.view.yaw, MathUtils.clamp(rig.view.pitch, CameraPose.MIN_PITCH,
                CameraPose.MAX_PITCH), rig.view.distance, rig.view.fieldOfView, rig.pixelSnap, shake);
    }

    @Override
    protected void end() {
        guard.end();
    }

    private void follow(SideCamera rig, float ax, float az, float delta) {
        float along = rig.base.x * ax + rig.base.z * az;
        float across = rig.base.x * az - rig.base.z * ax;
        float targetAlong = at.x * ax + at.z * az;
        float targetAcross = at.x * az - at.z * ax;
        float halfHeight = rig.view.distance * (float) Math.tan(Math.toRadians(rig.view.fieldOfView) / 2.0);
        float halfWidth = halfHeight * camera.viewportWidth / Math.max(1f, camera.viewportHeight);

        float to = TopDownCameraSystem.deadZoneAxis(along, targetAlong, rig.deadZone.x);
        if (to != along) {
            rig.side = Math.signum(to - along);
        }
        float ground = CameraPose.blend(rig.smoothing, delta);
        along += (to - along) * ground;
        rig.ahead += (rig.side * rig.lookAhead - rig.ahead)
                * CameraPose.blend(rig.lookAheadSeconds > 0f ? NEARLY / rig.lookAheadSeconds : 0f, delta);
        along = MathUtils.clamp(along, targetAlong - rig.ahead - INSIDE * halfWidth,
                targetAlong - rig.ahead + INSIDE * halfWidth);
        across += (targetAcross - across) * ground;

        float y = rig.base.y;
        float half = Math.max(0f, rig.deadZone.y) / 2f;
        float want = y;
        if (!rig.waitForLanding || rig.targetGrounded) {
            want = TopDownCameraSystem.deadZoneAxis(y, at.y, rig.deadZone.y);
        } else if (at.y < y - half) {
            want = at.y + half;
        } else if (at.y > y + Math.max(half, RISE * halfHeight)) {
            want = at.y - Math.max(half, RISE * halfHeight);
        }
        y += (want - y) * CameraPose.blend(rig.verticalSmoothing, delta);
        y = MathUtils.clamp(y, at.y - INSIDE * halfHeight, at.y + INSIDE * halfHeight);
        rig.base.set(along * ax + across * az, y, along * az - across * ax);
    }

    /** Moves the focus so that the edges of the picture stay inside the limits, at the depth of the target. */
    private void limit(SideCamera rig, float ax, float az) {
        CameraZone zone = zones.zone(rig.view);
        int by = zone != null && zone.limits ? rig.view.zone : World.NONE;
        if (by != rig.limitedBy) {
            rig.limitedBy = by;
            rig.limitsBlend = true;
            rig.fromShift.set(rig.shift);
        }
        Rectangle area = rig.bounds;
        if (by != World.NONE) {
            zones.limits(rig.view, ax, az, limits);
            area = limits;
        }
        float shiftAlong = 0f;
        float shiftUp = 0f;
        if (area != null) {
            float half = rig.view.fieldOfView / 2f;
            float tan = (float) Math.tan(Math.toRadians(half));
            float p = MathUtils.clamp(rig.view.pitch, CameraPose.MIN_PITCH, CameraPose.MAX_PITCH);
            // The picture's upper and lower edge on an upright plane through the focus; an edge that passes the
            // horizon's end (pitch and half the field of view near 90 degrees) has none and is cut off.
            float flat = rig.view.distance * MathUtils.cosDeg(p);
            float rise = rig.view.distance * MathUtils.sinDeg(p);
            float up = MathUtils.clamp(half - p, -80f, 80f);
            float down = MathUtils.clamp(half + p, -80f, 80f);
            float top = rise + flat * MathUtils.sinDeg(up) / MathUtils.cosDeg(up);
            float bottom = rise - flat * MathUtils.sinDeg(down) / MathUtils.cosDeg(down);
            float farther = Math.max(1f / MathUtils.cosDeg(up), 1f / MathUtils.cosDeg(down));
            float halfWidth = tan * camera.viewportWidth / Math.max(1f, camera.viewportHeight) * flat
                    * MathUtils.cosDeg(half) * farther;
            float along = rig.focus.x * ax + rig.focus.z * az;
            shiftAlong = fit(along - halfWidth, along + halfWidth, area.x, area.x + area.width);
            shiftUp = fit(rig.focus.y + bottom, rig.focus.y + top, area.y, area.y + area.height);
        }
        if (rig.limitsBlend) {
            float s = CameraZones.share(rig.view);
            shiftAlong = rig.fromShift.x + (shiftAlong - rig.fromShift.x) * s;
            shiftUp = rig.fromShift.y + (shiftUp - rig.fromShift.y) * s;
            rig.limitsBlend = s < 1f;
        }
        rig.shift.set(shiftAlong, shiftUp);
        rig.focus.add(ax * shiftAlong, shiftUp, az * shiftAlong);
    }

    /** How far to move low..high to be within min..max, or to share its middle when it is larger. */
    private static float fit(float low, float high, float min, float max) {
        if (high - low >= max - min) {
            return (min + max - low - high) / 2f;
        }
        return low < min ? min - low : high > max ? max - high : 0f;
    }
}
