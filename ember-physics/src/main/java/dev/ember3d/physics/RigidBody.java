package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.PublicApi;

/**
 * A solid body for {@link Physics}, beside a {@code Transform} (F3-060). The default is a static box of one metre.
 *
 * <p>From data: {@code "RigidBody": { "type": "DYNAMIC", "shape": "BOX", "halfExtents": [0.3, 0.3, 0.3] }}.
 *
 * <p>The fields are read when the body is made, at the first step after the component is added or at the first call of
 * {@link Physics} for the entity. After changing one, call {@link Physics#refresh(int)}. The entity's scale multiplies
 * the shape and the offset. Hulls and meshes are built then too, which takes time for large ones: add them while a
 * level loads.
 */
@PublicApi
public final class RigidBody {

    /** How a body moves. */
    public enum Type {
        /** Never moves: ground and walls. */
        STATIC,
        /** Follows its {@code Transform}, which the game moves; pushes and carries dynamic bodies. */
        KINEMATIC,
        /** Moved by gravity, forces and other bodies; writes its {@code Transform}. */
        DYNAMIC
    }

    /** The form of a body. */
    public enum Shape {
        /** A box of {@link #halfExtents}. */
        BOX,
        /** A ball of {@link #radius}; with an uneven scale the largest axis counts. */
        SPHERE,
        /** A capsule along Y of {@link #radius} and {@link #height}. */
        CAPSULE,
        /** The smallest convex form around the points of {@link #model} or {@link #vertices}; up to 256 corners. */
        HULL,
        /**
         * One hull around each node of {@link #model} that has a mesh, together one body: a table of four legs and a
         * top keeps the room under it. At most 64 nodes.
         */
        HULLS,
        /** The triangles of {@link #model} or {@link #vertices}; only for static bodies. */
        MESH
    }

    public Type type = Type.STATIC;
    public Shape shape = Shape.BOX;

    /** {@code BOX}: half the size along each axis, in metres. */
    public final Vector3 halfExtents = new Vector3(0.5f, 0.5f, 0.5f);
    /** {@code SPHERE} and {@code CAPSULE}, in metres. */
    public float radius = 0.5f;
    /** {@code CAPSULE}: the whole height with both round ends, in metres; at most twice the radius makes a ball. */
    public float height = 2f;
    /** {@code HULL}, {@code HULLS} and {@code MESH}: the ID of a loaded model asset. */
    public String model;
    /**
     * {@code HULL} and {@code MESH} with a {@link #model}: only the meshes of this node, in the node's own space as
     * {@code Model.node} draws them. Null takes the whole model.
     */
    public String node;
    /** {@code HULL} and {@code MESH} instead of a model: x, y, z of each point in metres. */
    public float[] vertices;
    /**
     * {@code MESH} with {@link #vertices}: three point numbers per triangle, counter-clockwise seen from outside. Null
     * takes the points three by three. Set from code only.
     */
    public int[] indices;
    /** The centre of the shape in the entity's space, in metres. */
    public final Vector3 offset = new Vector3();

    /** Kilograms per cubic metre; the mass follows the shape's volume. 500 is wood, 1000 water, 2500 stone. */
    public float density = 500f;
    /** Kilograms; above 0 it replaces {@link #density}. */
    public float mass;
    /** 0 is ice, 1 is rubber; two bodies use the root of their product. */
    public float friction = 0.6f;
    /** 0 does not bounce, 1 comes back with the same speed; the larger one of two bodies counts. */
    public float bounce;
    /** The share of the speed lost per second, roughly. */
    public float linearDamping = 0.05f;
    /** The share of the spin lost per second, roughly. Lower values keep balls rolling and heaps awake longer. */
    public float angularDamping = 0.5f;
    /** How much of the gravity acts on the body; 0 floats. */
    public float gravityScale = 1f;
    /** The body moves but never turns. */
    public boolean lockRotation;
    /** For small quick bodies: checked along the whole way of a step, so it does not pass through thin walls. */
    public boolean fast;

    /**
     * A zone instead of a solid body: it stops nothing, and {@code TriggerEntered} and {@code TriggerExited} of
     * {@code ember.collision} tell which dynamic and kinematic bodies come and go, sleeping ones too. A {@code STATIC}
     * zone stays where it was made, a {@code KINEMATIC} one follows its {@code Transform}; not for {@code DYNAMIC} and
     * {@code MESH}. Rays and overlaps do not find zones.
     */
    public boolean trigger;
    /**
     * A {@link CapsuleBody} passes it from below and stands on it from above, and can drop through it
     * ({@link Physics#dropThrough}): a board to jump up through (F3-065). Its highest point counts as its top, so it
     * should be flat. Everything else meets it as any body, from below too. Not for {@code DYNAMIC} bodies.
     */
    public boolean oneWay;
    /**
     * Above 0, {@link BodiesHit} is sent when this body strikes another one, or is struck, at this speed or faster, in
     * metres per second along the direction of the blow: sliding is no hit. As soon as one body uses it, every contact
     * in the scene costs a little.
     */
    public float hitSpeed;

    /** Velocity when the body is made, in metres per second; dynamic bodies only. */
    public final Vector3 startVelocity = new Vector3();
    /** Spin when the body is made, in degrees per second around X, Y and Z; dynamic bodies only. */
    public final Vector3 startSpin = new Vector3();

    /** This body's layer, 0-31. */
    public int layer;
    /** The layers this body meets (bit {@code 1 << layer}); all by default. Both bodies must agree. */
    public int mask = ~0;
}
