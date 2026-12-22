package dev.ember3d.collision;

import dev.ember3d.core.FieldHelp;
import dev.ember3d.core.PublicApi;

/**
 * A collision shape on the XZ plane (F3-023), a component: placed at its entity's world position, turned by its world
 * yaw and scaled by its world scale on X and Z. It reaches from {@link #minY} to {@link #maxY} above the entity's
 * world Y, so a low wall can block walking but not a shot passing over it. Non-trigger colliders block
 * {@link Mover}s; triggers only report what is inside ({@link TriggerEntered}, {@link TriggerExited}).
 *
 * <p>Two colliders meet when each one's {@link #mask} has the other's {@link #layer}. Changes to the fields take
 * effect at the next {@link Collision#step()} (or move of this entity). In prefab JSON:
 * {@code "Collider": { "shape": "BOX", "halfX": 2, "halfZ": 0.25, "layer": 0 }}.
 */
@PublicApi
public final class Collider {

    /** The shape's kind. */
    public enum Shape {
        /** A circle of {@link #radius}. */
        CIRCLE,
        /** A box of half sizes {@link #halfX} and {@link #halfZ}, turned with the entity. */
        BOX,
        /** The convex polygon in {@link #points}. */
        POLYGON
    }

    public Shape shape = Shape.CIRCLE;
    /** Circle radius in metres; scaled by the larger of the entity's X and Z scale. */
    @FieldHelp(value = "of a CIRCLE", unit = "m", min = 0f)
    public float radius = 0.5f;
    /** Box half size along the entity's local X, in metres. */
    @FieldHelp(value = "half the width of a BOX", unit = "m", min = 0f)
    public float halfX = 0.5f;
    /** Box half size along the entity's local Z, in metres. */
    @FieldHelp(value = "half the depth of a BOX", unit = "m", min = 0f)
    public float halfZ = 0.5f;
    /** Polygon corners in the entity's local frame: x0, z0, x1, z1, ...; convex, at least 3, either winding. */
    public float[] points;
    /** Shape offset in the entity's local frame, metres. */
    @FieldHelp(unit = "m")
    public float offsetX;
    @FieldHelp(unit = "m")
    public float offsetZ;
    /** Bottom of the shape above the entity's world Y, metres. */
    @FieldHelp(value = "lower edge, from the object", unit = "m")
    public float minY = 0f;
    /** Top of the shape above the entity's world Y, metres. */
    @FieldHelp(value = "upper edge, from the object", unit = "m")
    public float maxY = 2f;
    /** This collider's layer, 0-31. */
    public int layer;
    /** The layers this collider meets (bit {@code 1 << layer}); all by default. */
    public int mask = ~0;
    /** Triggers never block; they report what enters and leaves them. */
    @FieldHelp("notices what enters it and stops nothing")
    public boolean trigger;
}
