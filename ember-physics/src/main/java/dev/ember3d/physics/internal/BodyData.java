package dev.ember3d.physics.internal;

/** What {@link PhysicsScene} needs to make a body besides its shape (F3-060). Reused between calls. */
public final class BodyData {

    /** 0 static, 1 kinematic, 2 dynamic. */
    public int motion;
    public float x;
    public float y;
    public float z;
    public float qx;
    public float qy;
    public float qz;
    public float qw;
    /** m/s, and radians per second. */
    public float vx;
    public float vy;
    public float vz;
    public float wx;
    public float wy;
    public float wz;
    public float density;
    /** Above 0 it replaces the density. */
    public float mass;
    public float friction;
    public float bounce;
    public float linearDamping;
    public float angularDamping;
    public float gravityScale;
    public boolean lockRotation;
    public boolean fast;
    public int layer;
    public int mask;
}
