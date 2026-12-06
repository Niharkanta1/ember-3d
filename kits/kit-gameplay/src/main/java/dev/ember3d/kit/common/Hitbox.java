package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * Deals damage with the entity's {@code Collider} to the {@link Hurtbox}es of other teams it overlaps (F3-029; Ember2D
 * F-021), once per target per activation. An activation starts when {@link #active} turns true or {@link #restart()}
 * is called; {@link HitSystem} does the checks. A chaser's own mover collider can carry one for contact damage.
 */
@PublicApi
public final class Hitbox {
    public int damage = 1;
    /** Knockback in metres, pointing from the hitbox's centre to the target's ({@code kit.character} applies it). */
    public float knockback;
    public boolean active = true;
    /** With a value above 0, the hitbox turns itself off this many seconds after an activation starts. */
    public float activeSeconds;
    /** Despawn the hitbox entity after its first hit that dealt damage. */
    public boolean destroyOnHit;
    /** Runtime: increases with every activation. */
    public int activation;

    /** Starts a new activation: targets hit before can be hit again. */
    public void restart() {
        active = true;
        activation++;
    }
}
