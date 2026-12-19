package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntityRef;

/**
 * Holds a body to another one, or to the world (F3-063): a door to its frame, a lamp to the ceiling. {@link Physics}
 * makes the joint at the next step, after all bodies, and reads the fields then; call {@link Physics#refresh} after
 * changing them. Plain data.
 *
 * <pre>{@code
 * Joint hinge = world.add(door, new Joint());   // held to the world, turns around its own Y
 * hinge.anchor.set(-0.5f, 1f, 0f);              // at its left edge
 * hinge.min = -100f;
 * hinge.max = 100f;
 * hinge.spring = 0.5f;                          // and closes again
 * }</pre>
 *
 * <p>The pose in which the joint is made counts as 0 for limits, spring and {@link Physics#getJointPosition}. At least
 * one of the two bodies must be {@code DYNAMIC}. The joint ends with this component, this entity, or either body.
 * Joined bodies pass through each other unless {@link #collide}.
 */
@PublicApi
public final class Joint {

    /** What stays possible. */
    public enum Type {
        /** Nothing: the two move as one. */
        FIXED,
        /** Turning around {@link Joint#axis}. */
        HINGE,
        /** Sliding along {@link Joint#axis}. */
        SLIDER,
        /** Everything at this distance between {@link Joint#anchor} and {@link Joint#toAnchor}: a rod or a rope. */
        DISTANCE,
        /**
         * Turning every way about {@link Joint#anchor}, as a shoulder or a hip (F3-089): swinging away from
         * {@link Joint#axis} by up to {@link Joint#swing} degrees, and twisting around it from {@link Joint#min} to
         * {@link Joint#max} degrees.
         */
        SWING_TWIST
    }

    public Type type = Type.HINGE;
    /**
     * The name of the body that is held, in the same level, when this entity has no {@link RigidBody} itself: so an
     * empty in Blender can be the hinge, and one body can have several joints.
     */
    public String body;
    /** The name of what it is held to, in the same level; null: the world. From code use {@link #other}. */
    public String to;
    /** Like {@link #to}, set from code; wins over it. */
    public EntityRef other;
    /** Where the joint sits, in this entity's space, in metres; the entity's scale applies. */
    public final Vector3 anchor = new Vector3();
    /**
     * DISTANCE: the other end, in the space of the body it is held to, with its scale; held to the world, in this
     * entity's.
     */
    public final Vector3 toAnchor = new Vector3();
    /** HINGE, SLIDER and SWING_TWIST: the direction in this entity's space. */
    public final Vector3 axis = new Vector3(0f, 1f, 0f);
    /**
     * With {@link #max} what stays possible. HINGE: degrees from the start, {@code min} -180 to 0 and {@code max} 0 to
     * 180; SLIDER: metres from the start, {@code min} at most 0 and {@code max} at least 0; DISTANCE: metres,
     * {@code min} 0 makes a rope; SWING_TWIST: degrees of twist, as HINGE. Both 0: no limits (for SWING_TWIST: no
     * twist); for DISTANCE the distance at the start.
     */
    public float min;
    public float max;
    /** SWING_TWIST: how far it swings away from the axis every way, in degrees, 0 to 180. */
    public float swing = 45f;
    /**
     * HINGE: newton metres, SLIDER: newtons, that resist moving; 40 stop a door of 80 kg that turns at 90 degrees a
     * second within about 50 degrees. Not used with a {@link #spring}.
     */
    public float friction;
    /** HINGE and SLIDER: how quickly it returns to the start, in swings per second; 0: it does not. */
    public float spring;
    /** Of the spring: 1 comes back without swinging past, 0 swings for long. */
    public float damping = 1f;
    /** Whether the two bodies can touch each other. */
    public boolean collide;

    /** What was made from it, for drawing; null without physics. */
    Joints.Held held;
}
