package dev.ember3d.camera;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;
import dev.ember3d.ecs.World;

/**
 * A camera that looks at a platformer from the side (F3-066). The hero moves a little without moving the picture; the
 * camera looks ahead where the hero runs, and up or down only after a landing or a long fall, so that jumps do not
 * shake it. Put it on a camera entity and add a {@link SideCameraSystem}.
 */
@PublicApi
public final class SideCamera {

    /** The entity to follow, at its interpolated world position; null keeps the camera where it is. */
    public EntityRef target;
    /** The running direction in the world, to the right in the picture; only X and Z count. */
    public final Vector3 axis = new Vector3(1f, 0f, 0f);
    /** From the point looked at to the camera, in metres. */
    public float distance = 12f;
    /** Metres above the target's position that are looked at. */
    public float height = 1.5f;
    /** Angle of the view above the horizon, in degrees. */
    public float pitch = 8f;
    /** Vertical field of view, in degrees. */
    public float fieldOfView = 40f;
    /** The target moves this far without moving the picture, in metres: along {@link #axis} and up. */
    public final Vector2 deadZone = new Vector2(1.2f, 2f);
    /** Metres the camera looks ahead in the running direction. */
    public float lookAhead = 2.5f;
    /** Seconds it takes to look the other way, nearly. */
    public float lookAheadSeconds = 0.6f;
    /** Easing after the target, per second, along the ground and up; 0 is instant. */
    public float smoothing = 6f;
    public float verticalSmoothing = 4f;
    /** Looks up only when the target stands again; it always follows a fall, and never loses the target. */
    public boolean waitForLanding = true;
    /** The target stands. Written by the character kit, or the game; without either it stays true. */
    public boolean targetGrounded = true;
    /**
     * Limits of the picture: x and width along {@link #axis}, measured from the world's origin, y and height up, in
     * metres; null: none. A picture larger than them shows their middle.
     */
    public Rectangle bounds;
    /** Window pixels per snapped pixel (the pixelate effect's {@code pixelSize}); 0 turns snapping off. */
    public float pixelSnap;
    /** Whether the system aims the camera with this rig. */
    public boolean enabled = true;

    /** Written: the point looked at. */
    public final Vector3 focus = new Vector3();

    // Runtime state of the system (not data).
    final ZoneBlend view = new ZoneBlend();
    /** Where the picture is without look-ahead and limits. */
    final Vector3 base = new Vector3();
    final Vector3 lastAt = new Vector3();
    int followed = World.NONE;
    float side;
    float ahead;
    /** Where the limits come from: a zone's entity, or {@code World.NONE} for {@link #bounds}. */
    int limitedBy = World.NONE;
    boolean limitsBlend;
    final Vector2 shift = new Vector2();
    final Vector2 fromShift = new Vector2();
    boolean warned;
}
