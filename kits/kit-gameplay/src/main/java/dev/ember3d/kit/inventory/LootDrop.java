package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;

/**
 * Drops loot when the entity dies (F3-046): {@link LootSystem} rolls {@link #table} with {@link #seed} (0 = the
 * system's own random) and scatters the pickups within {@link #scatter} metres.
 */
@PublicApi
public final class LootDrop {
    public String table = "";
    public long seed;
    public float scatter = 0.8f;
    /** Metres above the entity's origin where the pickups appear. */
    public float height = 0.5f;
}
