package dev.ember3d.camera;

import dev.ember3d.ecs.World;

/** What a rig shows now, between its own values and those of the zone its target is in (F3-066). One per rig. */
final class ZoneBlend {

    int zone = World.NONE;
    /** The zone decides the yaw. */
    boolean fixedYaw;
    /** 0 to 1 on the way from the old values. */
    float progress = 1f;
    float seconds;
    float fromDistance;
    float fromPitch;
    float fromYaw;
    float fromFieldOfView;
    float distance;
    float pitch;
    float yaw;
    float fieldOfView;
    boolean started;
}
