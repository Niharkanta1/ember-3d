package dev.ember3d.physics.internal;

import com.badlogic.gdx.math.Vector3;

/**
 * What a joint is made from (F3-063): its frames, each in the space of the body it belongs to, so that the joint can be
 * made anew at any time and still counts from the same start. Side 1 is what it is held to, side 2 the held body.
 */
public final class JointData {

    /** In the order of the component's types. */
    public static final int FIXED = 0;
    public static final int HINGE = 1;
    public static final int SLIDER = 2;
    public static final int DISTANCE = 3;
    public static final int SWING_TWIST = 4;

    public int kind;
    public final Vector3 point1 = new Vector3();
    public final Vector3 axis1 = new Vector3();
    /** At a right angle to the axis. */
    public final Vector3 normal1 = new Vector3();
    public final Vector3 point2 = new Vector3();
    public final Vector3 axis2 = new Vector3();
    public final Vector3 normal2 = new Vector3();
    /** Whether min and max count; a distance always has them. */
    public boolean limited;
    /** HINGE and SWING_TWIST (the twist): radians; else metres. */
    public float min;
    public float max;
    /** SWING_TWIST: the half angle of the cone it swings in, radians. */
    public float swing;
    public float friction;
    /** Swings per second; 0 without a spring. */
    public float spring;
    public float damping;
    public boolean collide;
}
