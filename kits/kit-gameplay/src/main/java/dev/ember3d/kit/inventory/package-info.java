/**
 * Items, inventories, pickups and loot (F3-046): an {@link dev.ember3d.kit.inventory.ItemCatalog} of item definitions,
 * an {@link dev.ember3d.kit.inventory.Inventory} component of counts, {@link dev.ember3d.kit.inventory.Pickup}s that
 * fly to a {@link dev.ember3d.kit.inventory.Collector} and are taken by
 * {@link dev.ember3d.kit.inventory.PickupSystem}, and seeded {@link dev.ember3d.kit.inventory.LootTables} rolled by
 * {@link dev.ember3d.kit.inventory.LootSystem} when a {@link dev.ember3d.kit.inventory.LootDrop} dies or a
 * {@link dev.ember3d.kit.inventory.Container} opens. Among the kit's feature packages it uses only {@code kit.common}
 * (ADR3-007).
 */
package dev.ember3d.kit.inventory;
