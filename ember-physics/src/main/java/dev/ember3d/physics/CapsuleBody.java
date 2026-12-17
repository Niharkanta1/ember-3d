package dev.ember3d.physics;

import dev.ember3d.core.PublicApi;

/**
 * An upright capsule that the game moves with {@link Physics#moveCapsule} and that slides along everything (F3-064):
 * the body of a character. The entity's position is at its feet. Needs a {@code Transform} and no {@link RigidBody}.
 *
 * <p>From data: {@code "CapsuleBody": { "radius": 0.35, "height": 1.7 }}.
 *
 * <p>Rays, casts, overlaps, triggers and {@link BodiesHit} find it as they find bodies. It never tips over, nothing
 * pushes it except moving platforms, and it turns only if the game turns the entity.
 *
 * <p>{@link #radius}, {@link #height}, {@link #mass}, {@link #layer} and {@link #mask} are read when it is made; call
 * {@link Physics#refresh(int)} after changing one. The others count at once. The entity's scale multiplies the size.
 */
@PublicApi
public final class CapsuleBody {

    /** Metres. */
    public float radius = 0.35f;
    /** The whole height with both round ends, in metres; at least twice the radius. */
    public float height = 1.7f;
    /** Degrees, 0 to 89: it walks on ground up to this steep and slides down steeper ground. */
    public float maxSlope = 50f;
    /** It walks up and down steps up to this high, in metres; at most half the height. */
    public float stepHeight = 0.35f;
    /** Kilograms that press on what it stands on. */
    public float mass = 70f;
    /** It pushes dynamic bodies up to this many kilograms; heavier ones are walls. 0 pushes nothing. */
    public float pushMass = 80f;
    /** Its layer, 0-31. */
    public int layer;
    /** The layers it meets (bit {@code 1 << layer}); all by default. Both sides must agree. */
    public int mask = ~0;
}
