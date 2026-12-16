package dev.ember3d.kit.common;

import dev.ember3d.core.PublicApi;

/**
 * A trigger area with filters (F3-029; Ember2D F-021): pickups, checkpoints, doors, room entrances. The entity also
 * needs a trigger {@code Collider}, or in a game with physics a {@code RigidBody} that is a trigger (their masks filter
 * by layer); {@link TriggerZoneSystem} publishes
 * {@link ZoneEntered} and {@link ZoneExited} for entities that pass the filters.
 */
@PublicApi
public final class TriggerZone {
    /** Only entities with this world tag; empty for any. */
    public String tag = "";
    /** Only entities of this team; -1 for any. */
    public int team = -1;
    /** Fire for the first matching entity only. */
    public boolean once;
    /** Runtime: a {@link #once} zone has fired. */
    public boolean fired;
}
