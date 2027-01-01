package dev.ember3d.physics;

import com.badlogic.gdx.math.Vector3;
import dev.ember3d.core.FieldHelp;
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
        MESH,
        /**
         * Ground from {@link #heights}: a square grid of {@link #heightSamples} per side, {@link #cellSize} apart,
         * from the corner at the entity's position towards +X and +Z; only for static bodies (F3-076). Made from code,
         * usually with {@link #heightField}; a body that sinks a little under it is pushed back up. A height
         * that is {@code NaN} leaves a hole: no triangle that touches it is there (F3-113).
         */
        HEIGHT_FIELD,
        /** A cylinder along Y of {@link #radius} and {@link #height} (the whole height), with round edges of 2 cm. */
        CYLINDER,
        /**
         * All of {@link #boxes}, and the triangles of {@link #vertices} and {@link #indices} if they are set, as one
         * body: ground and walls made of parts, as of a tile map (F3-109) or a level shape (F3-170). Made from code. In a
         * body that moves each box, and all triangles together, become a hull; at most 64.
         */
        BOXES
    }

    public Type type = Type.STATIC;
    public Shape shape = Shape.BOX;

    /** {@code BOX}: half the size along each axis, in metres. */
    @FieldHelp(value = "half the size of a BOX", unit = "m", min = 0f)
    public final Vector3 halfExtents = new Vector3(0.5f, 0.5f, 0.5f);
    /** {@code SPHERE}, {@code CAPSULE} and {@code CYLINDER}, in metres. */
    @FieldHelp(unit = "m", min = 0f)
    public float radius = 0.5f;
    /**
     * {@code CAPSULE}: the whole height with both round ends, in metres; at most twice the radius makes a ball.
     * {@code CYLINDER}: the whole height.
     */
    @FieldHelp(unit = "m", min = 0f)
    public float height = 2f;
    /**
     * {@code HEIGHT_FIELD}: heights in metres above the entity's position, row by row from the corner, x fastest
     * ({@code heights[z * heightSamples + x]}). Copied into the physics library when the body is made; the array may
     * be reused afterwards. Changing it later changes nothing: remove the body and make it again.
     */
    public float[] heights;
    /** {@code HEIGHT_FIELD}: samples per side, at least 2; {@code heights.length} must be its square. */
    public int heightSamples;
    /** {@code HEIGHT_FIELD}: metres between samples. */
    public float cellSize = 0.5f;
    /** {@code BOXES}: the centre x, y, z of each box in metres, and half its size along each axis. From code only. */
    public float[] boxes;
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
    @FieldHelp(unit = "kg/m3", min = 0f)
    public float density = 500f;
    /** Kilograms; above 0 it replaces {@link #density}. */
    @FieldHelp(value = "0 takes it from the density", unit = "kg", min = 0f)
    public float mass;
    /** 0 is ice, 1 is rubber; two bodies use the root of their product. */
    @FieldHelp(min = 0f, max = 2f)
    public float friction = 0.6f;
    /** 0 does not bounce, 1 comes back with the same speed; the larger one of two bodies counts. */
    @FieldHelp(min = 0f, max = 1f)
    public float bounce;
    /** The share of the speed lost per second, roughly. */
    @FieldHelp(min = 0f, max = 1f)
    public float linearDamping = 0.05f;
    /** The share of the spin lost per second, roughly. Lower values keep balls rolling and heaps awake longer. */
    @FieldHelp(min = 0f, max = 1f)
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
    @FieldHelp("notices what enters it and stops nothing")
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
    @FieldHelp(unit = "m/s")
    public final Vector3 startVelocity = new Vector3();
    /** Spin when the body is made, in degrees per second around X, Y and Z; dynamic bodies only. */
    public final Vector3 startSpin = new Vector3();

    /**
     * Sets this body up as static ground of the shape {@code HEIGHT_FIELD} (F3-076) and returns it; making it costs
     * time linear in the samples, about 0.7 ms for 65 x 65 on a phone.
     *
     * @param heights        heights in metres, {@code samplesPerSide} squared of them, row by row, x fastest
     * @param samplesPerSide samples along each side, at least 2
     * @param cellSize       metres between samples
     */
    public RigidBody heightField(float[] heights, int samplesPerSide, float cellSize) {
        this.type = Type.STATIC;
        this.shape = Shape.HEIGHT_FIELD;
        this.heights = heights;
        this.heightSamples = samplesPerSide;
        this.cellSize = cellSize;
        return this;
    }

    /** This body's layer, 0-31. */
    public int layer;
    /** The layers this body meets (bit {@code 1 << layer}); all by default. Both bodies must agree. */
    public int mask = ~0;
}
