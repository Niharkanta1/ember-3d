package dev.ember3d.camera;

import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.ecs.Family;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Finds the {@link CameraZone} a point is in and blends a rig's values with the zone's (F3-066). One per system. */
final class CameraZones {

    private final World world;
    private final Family zones;
    private final Matrix4 box = new Matrix4();
    private final Vector3 local = new Vector3();

    CameraZones(World world) {
        this.world = world;
        this.zones = world.family(CameraZone.class, Transform.class);
    }

    /** The zone with the highest priority that has the point in it, or {@code World.NONE}. */
    int at(Vector3 point) {
        IntArray all = zones.entities();
        int found = World.NONE;
        int priority = 0;
        for (int i = 0; i < all.size; i++) {
            int entity = all.get(i);
            CameraZone zone = world.get(entity, CameraZone.class);
            if (zone == null || found != World.NONE && zone.priority <= priority) {
                continue;
            }
            world.transforms().getWorldMatrix(entity, box);
            if (box.det() == 0f) {
                continue;
            }
            local.set(point).mul(box.inv());
            if (Math.abs(local.x) <= 0.5f && Math.abs(local.y) <= 0.5f && Math.abs(local.z) <= 0.5f) {
                found = entity;
                priority = zone.priority;
            }
        }
        return found;
    }

    /** The zone the blend goes to; null when there is none. */
    CameraZone zone(ZoneBlend b) {
        return b.zone == World.NONE ? null : world.get(b.zone, CameraZone.class);
    }

    /** Changes to the zone at the point and moves {@code b} towards its values, or back to the rig's own. */
    void apply(ZoneBlend b, Vector3 point, float distance, float pitch, float yaw, float fieldOfView, float delta) {
        int now = at(point);
        if (now != b.zone) {
            CameraZone changed = now != World.NONE ? world.get(now, CameraZone.class) : zone(b);
            b.zone = now;
            b.seconds = changed == null ? 0f : changed.blend;
            b.progress = b.started && b.seconds > 0f ? 0f : 1f;
            b.fromDistance = b.distance;
            b.fromPitch = b.pitch;
            b.fromYaw = b.yaw;
            b.fromFieldOfView = b.fieldOfView;
        }
        b.started = true;
        CameraZone zone = zone(b);
        float wantDistance = zone != null && zone.distance > 0f ? zone.distance : distance;
        float wantPitch = zone != null && zone.pitch != 0f ? zone.pitch : pitch;
        float wantFieldOfView = zone != null && zone.fieldOfView > 0f ? zone.fieldOfView : fieldOfView;
        b.fixedYaw = zone != null && zone.fixedYaw;
        float wantYaw = b.fixedYaw ? zone.yaw : yaw;
        if (b.progress < 1f) {
            b.progress = Math.min(1f, b.progress + delta / b.seconds);
        }
        float s = share(b);
        b.distance = s == 1f ? wantDistance : b.fromDistance + (wantDistance - b.fromDistance) * s;
        b.pitch = s == 1f ? wantPitch : b.fromPitch + (wantPitch - b.fromPitch) * s;
        b.fieldOfView = s == 1f ? wantFieldOfView
                : b.fromFieldOfView + (wantFieldOfView - b.fromFieldOfView) * s;
        b.yaw = s == 1f ? wantYaw : b.fromYaw + CameraPose.wrap(wantYaw - b.fromYaw) * s;
    }

    /** How much of the new values counts: starts and ends gently. */
    static float share(ZoneBlend b) {
        return b.progress >= 1f ? 1f : b.progress * b.progress * (3f - 2f * b.progress);
    }

    /** Where the zone's box begins and ends along a direction on the ground and along Y: x, y, width, height. */
    void limits(ZoneBlend b, float ax, float az, Rectangle out) {
        world.transforms().getWorldMatrix(b.zone, box);
        float[] m = box.val;
        float halfU = 0f;
        float halfY = 0f;
        for (int column = 0; column < 3; column++) {
            halfU += Math.abs(m[column * 4] * ax + m[column * 4 + 2] * az) / 2f;
            halfY += Math.abs(m[column * 4 + 1]) / 2f;
        }
        float u = m[Matrix4.M03] * ax + m[Matrix4.M23] * az;
        out.set(u - halfU, m[Matrix4.M13] - halfY, 2f * halfU, 2f * halfY);
    }
}
