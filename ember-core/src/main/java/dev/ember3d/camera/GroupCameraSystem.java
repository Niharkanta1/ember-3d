package dev.ember3d.camera;

import com.badlogic.gdx.graphics.PerspectiveCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.core.Time;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * Aims the camera with every enabled {@link GroupCamera}, in {@code LATE} (F3-181). The distance is worked out from the
 * picture's edges: the least at which all targets are inside, seen from the point that needs the least.
 */
@PublicApi
public final class GroupCameraSystem extends EntitySystem {

    private static final float MIN_PITCH = 20f;

    private final PerspectiveCamera camera;
    private final Time time;
    private final RigGuard guard;
    private final CameraPose pose = new CameraPose();
    private final Vector3 ideal = new Vector3();
    private final Vector3 at = new Vector3();
    private final Vector3 target = new Vector3();

    /** A system aiming {@code camera} (usually {@code context.renderer().camera()}). */
    public GroupCameraSystem(World world, PerspectiveCamera camera, Time time) {
        super(Phase.LATE, world.family(GroupCamera.class));
        this.camera = Objects.requireNonNull(camera, "camera");
        this.time = Objects.requireNonNull(time, "time");
        this.guard = new RigGuard(world, true);   // its own rig is for all; others may be for their seats
    }

    @Override
    protected void process(int entity, float delta) {
        GroupCamera rig = world().get(entity, GroupCamera.class);
        if (!rig.enabled) {
            rig.following = false;
            return;
        }
        float pitch = MathUtils.clamp(rig.pitch, MIN_PITCH, CameraPose.MAX_PITCH);
        float nearest = Math.max(CameraPose.MIN_DISTANCE, rig.nearest);
        float farthest = Math.max(nearest, rig.farthest);
        float margin = MathUtils.clamp(rig.margin, 0f, 0.45f);
        float fov = MathUtils.clamp(rig.fieldOfView, CameraPose.MIN_FOV, CameraPose.MAX_FOV);
        if (!rig.warned && (pitch != rig.pitch || nearest != rig.nearest || farthest != rig.farthest
                || margin != rig.margin || fov != rig.fieldOfView)) {
            rig.warned = true;
            RigGuard.LOG.warn("GroupCamera on " + RigGuard.name(world(), entity) + ": pitch must be 20..89, nearest "
                    + "above 0, farthest not below it, margin 0..0.45 and fieldOfView 1..170 (were " + rig.pitch + ", "
                    + rig.nearest + ", " + rig.farthest + ", " + rig.margin + ", " + rig.fieldOfView + "); clamped");
        }
        findTargets(rig);
        if (rig.count > 0) {
            view(rig, pitch, fov, margin);
            middle(rig, pitch);
            boolean first = !rig.following;
            rig.following = true;
            if (first) {
                rig.base.set(ideal);
            } else {
                rig.base.lerp(ideal, CameraPose.blend(rig.smoothing, delta));
            }
            float need = need(rig, rig.base);
            if (need > farthest && need > rig.wanted) {   // the middle is easier: go there as far as it takes
                comeAlong(rig, farthest);
                need = need(rig, rig.base);
            }
            rig.focus.set(rig.base);
            if (rig.bounds != null) {
                rig.focus.x = MathUtils.clamp(rig.focus.x, rig.bounds.x, rig.bounds.x + rig.bounds.width);
                rig.focus.z = MathUtils.clamp(rig.focus.z, rig.bounds.y, rig.bounds.y + rig.bounds.height);
                need = need(rig, rig.focus);
            }
            float goal = MathUtils.clamp(rig.wanted, nearest, farthest);
            rig.distance = first ? goal
                    : rig.distance + (goal - rig.distance) * CameraPose.blend(rig.zoomSmoothing, delta);
            rig.distance = MathUtils.clamp(Math.max(rig.distance, need), nearest, farthest);
        } else {
            rig.following = false;
            rig.base.set(rig.focus);
            rig.distance = MathUtils.clamp(rig.distance, nearest, farthest);
        }
        CameraShake shake = world().get(entity, CameraShake.class);
        if (shake != null) {
            shake.update(delta);
        }
        target.set(rig.focus);   // the snap moves a copy
        pose.place(camera, target, rig.yaw, pitch, rig.distance, fov, rig.pixelSnap, shake);
    }

    @Override
    protected void end() {
        guard.end();
    }

    private void findTargets(GroupCamera rig) {
        rig.count = 0;
        for (int i = 0; i < rig.targets.size; i++) {
            EntityRef ref = rig.targets.get(i);
            int entity = ref == null ? World.NONE : ref.entity(world());
            if (entity == World.NONE || world().get(entity, Transform.class) == null) {
                continue;
            }
            if (rig.places.size == rig.count) {
                rig.places.add(new Vector3());
            }
            world().transforms().getInterpolatedWorldPosition(entity, time.alpha(), rig.places.get(rig.count++))
                    .add(rig.focusOffset);
        }
    }

    private void view(GroupCamera rig, float pitch, float fov, float margin) {
        CameraPose.direction(rig.yaw, pitch, rig.ahead);
        rig.right.set(rig.ahead).crs(Vector3.Y).nor();
        rig.up.set(rig.right).crs(rig.ahead).nor();
        float inside = 1f - 2f * margin;
        float aspect = camera.viewportHeight > 0f ? camera.viewportWidth / camera.viewportHeight : 1f;
        rig.along = (float) Math.tan(Math.toRadians(fov) / 2.0) * inside;
        rig.across = rig.along * aspect;
    }

    /**
     * Finds the point on the ground to look at, and the distance from there. A target {@code x} metres to the right of
     * the focus and {@code z} behind it is inside at a distance of at least {@code x / across - z}, and so for the
     * other edges; moving the focus makes one edge easier and the opposite one harder, and the best is where both ask the
     * same.
     */
    private void middle(GroupCamera rig, float pitch) {
        float height = 0f;
        for (int i = 0; i < rig.count; i++) {
            height += rig.places.get(i).y;
        }
        rig.origin.set(rig.places.first());
        rig.origin.y = height / rig.count;
        measure(rig, rig.origin, rig.edges);
        float[] e = rig.edges;
        float sin = rig.sin = MathUtils.sinDeg(pitch);
        float cos = rig.cos = MathUtils.cosDeg(pitch);
        float forward = (e[2] - e[3]) * rig.along / (2f * sin);
        rig.wantedAlong = e[3] + forward * (sin / rig.along + cos);
        rig.wantedAcross = (e[0] + e[1]) / 2f + forward * cos;
        rig.wanted = Math.max(rig.wantedAlong, rig.wantedAcross);
        ideal.set(rig.origin).mulAdd(rig.right, (e[0] - e[1]) * rig.across / 2f);
        ideal.add(MathUtils.sinDeg(rig.yaw) * forward, 0f, MathUtils.cosDeg(rig.yaw) * forward);
    }

    private void measure(GroupCamera rig, Vector3 from, float[] out) {
        for (int i = 0; i < 4; i++) {
            out[i] = Float.NEGATIVE_INFINITY;
        }
        for (int i = 0; i < rig.count; i++) {
            at.set(rig.places.get(i)).sub(from);
            float x = at.dot(rig.right) / rig.across;
            float y = at.dot(rig.up) / rig.along;
            float z = at.dot(rig.ahead);
            out[0] = Math.max(out[0], x - z);
            out[1] = Math.max(out[1], -x - z);
            out[2] = Math.max(out[2], y - z);
            out[3] = Math.max(out[3], -y - z);
        }
    }

    private final float[] now = new float[4];

    /** The least distance from a point at which all are inside. */
    private float need(GroupCamera rig, Vector3 from) {
        measure(rig, from, now);
        return Math.max(Math.max(now[0], now[1]), Math.max(now[2], now[3]));
    }

    private void comeAlong(GroupCamera rig, float farthest) {
        float limit = Math.max(farthest, rig.wanted + 1e-3f);
        float low = 0f;
        float high = 1f;
        for (int i = 0; i < 10; i++) {
            float t = (low + high) / 2f;
            target.set(rig.base).lerp(ideal, t);
            if (need(rig, target) > limit) {
                low = t;
            } else {
                high = t;
            }
        }
        rig.base.lerp(ideal, high);
    }
}
