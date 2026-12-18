package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;

/**
 * Chooses what an item of a scatter rule is (F3-079), so that {@code kit.procgen} needs no inventory
 * (ARCHITECTURE.md rule 7): the game rolls its loot table, usually with {@code kit.inventory}'s tables.
 */
@PublicApi
@FunctionalInterface
public interface LootRoller {

    /** No loot: items place nothing. */
    LootRoller NONE = (table, seed) -> null;

    /** The prefab to place for loot table {@code table}, or null for nothing; {@code seed} is the item's own. */
    String roll(String table, long seed);
}
