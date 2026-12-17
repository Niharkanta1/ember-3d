package dev.ember3d.camera;

import dev.ember3d.core.PublicApi;

/**
 * Changes the rig while its target is inside (F3-066), for narrow rooms and wide views. Put it on a level node or a map
 * object: the zone is a box with the entity's place, rotation and scale (a scale of 4, 3, 10 is a box of that many
 * metres). {@link FollowCamera} and {@link SideCamera} look for zones by themselves; what counts is the point they look
 * at. When zones overlap, the higher {@link #priority} is used alone.
 */
@PublicApi
public final class CameraZone {

    /** Metres from the target; 0 leaves it as it is. */
    public float distance;
    /** Degrees above the horizon; 0 leaves it as it is. */
    public float pitch;
    /** Looks along {@link #yaw} here, and the player cannot turn the camera sideways. */
    public boolean fixedYaw;
    /** Degrees, 0 looks along +Z; with {@link #fixedYaw} only. */
    public float yaw;
    /** Vertical, in degrees; 0 leaves it as it is. */
    public float fieldOfView;
    /** Of a {@link SideCamera}: the picture stays inside the box, instead of its {@link SideCamera#bounds}. */
    public boolean limits;
    /** Seconds the change takes when the target comes in, and when it leaves. */
    public float blend = 0.8f;
    public int priority;
}
