package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * One object planned by the {@link Scatterer} (F3-079): where its entity stands, set at rest on the ground, and how it
 * is turned. Positions are world metres on whole millimetres; yaw 0 faces +Z.
 *
 * @param prefab the prefab to spawn, or null for an item whose {@link #loot} table chooses it
 * @param loot the loot table of an item, or null
 * @param y the entity's height: the ground under its footprint plus the prefab's lift
 * @param radius the footprint's radius in metres
 * @param index the object's number in its area, the same on every device (saving: F3-093)
 */
@PublicApi
public record Scattered(String prefab, String loot, float x, float y, float z, float yawDegrees, float radius,
        ScatterEntry.Layer layer, int index) {
}
