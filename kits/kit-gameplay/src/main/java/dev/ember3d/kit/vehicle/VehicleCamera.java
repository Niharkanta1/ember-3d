package dev.ember3d.kit.vehicle;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.World;

/**
 * A camera for a {@link Vehicle} (F3-141), on an entity of its own: behind it, inside it or on its bonnet.
 * {@link VehicleCameraSystem} aims the camera with it.
 */
@PublicApi
public final class VehicleCamera {

    /** Where one looks from. */
    public enum View { CHASE, COCKPIT, BONNET }

    public boolean enabled = true;
    /** The car; null keeps the camera where it is. */
    public EntityRef target;
    /** A change is a cut. */
    public View view = View.CHASE;
    /** Looks back while it is on. */
    public boolean back;

    /** Metres behind the car, and over it. */
    public float distance = 5.4f;
    public float height = 1.9f;
    /** Metres over the car's place that it looks at. */
    public float lookAt = 1f;
    /** Metres farther away at top speed. */
    public float farther = 1.1f;
    /** How soon it comes round behind the way that the car goes, per second. */
    public float follow = 5f;
    /** How much it looks along the way that the car goes, and not where it points; 0 to 1. */
    public float slide = 0.8f;
    /** The eyes in the car, in its own space: X left, Y up, Z ahead. */
    public final Vector3 cockpit = new Vector3(0.32f, 1.05f, 0.1f);
    public final Vector3 bonnet = new Vector3(0f, 1.0f, 0.75f);
    /** How much of the car's rolling and nodding one sees from inside; 0 to 1. */
    public float tilt = 0.6f;
    /** Vertical field of view in degrees, standing and at top speed. */
    public float fieldOfView = 58f;
    public float fieldOfViewFast = 74f;
    /** Room around the camera in metres, and the layers that it does not go through. */
    public float probeRadius = 0.3f;
    public int probeMask = ~0;
    /** Shakes so much, 0 to 1; it fades by itself. Add to it for a hit or a landing. */
    public float shake;

    // Of the system.
    float yaw;
    float pitch;
    float fast;
    float shortened;
    float time;
    int followed = World.NONE;
    int jumps;
    View was;
}
