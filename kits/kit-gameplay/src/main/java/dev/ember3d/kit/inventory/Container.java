package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;

/**
 * Loot that drops once when opened (F3-046) with {@link LootSystem#open}: a locker or a chest. {@link #seed} 0 uses
 * the system's own random.
 */
@PublicApi
public final class Container {
    public String table = "";
    public long seed;
    public float scatter = 1f;
    /** Metres above the entity's origin where the pickups appear. */
    public float height = 0.5f;
    public boolean opened;
}
