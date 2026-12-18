package dev.ember3d.kit.procgen;

import dev.ember3d.core.PublicApi;
import java.util.List;
import java.util.Map;

/**
 * One rule of a {@link ScatterRules} file (F3-079): what to strew over an area, how many, how far apart, on which
 * slope and near or away from what. Read with {@link ScatterRules#parse}; immutable.
 *
 * @param prefabs the prefabs to choose from, by {@link #weights}; empty for an item entry
 * @param weights each prefab's weight, at least 1
 * @param loot the loot table of an item entry, or null
 * @param countMin the fewest to place (per area, or per 100 m² when {@link #perArea} is false)
 * @param perArea whether the count is per area (from {@code "count"}) or per 100 m² (from {@code "per100"})
 * @param spacing metres to any other scattered object
 * @param slope the steepest ground under the footprint, in degrees
 * @param near distances, in metres, within which the object must lie of each {@link Near} kind
 * @param nearGroup tag to the distance within which another object with that tag must lie
 * @param away distances, in metres, beyond which the object must lie of each kind
 * @param groupMin the fewest in one group, 1 when the entry has no groups
 * @param groupSpread how far from the first of a group the others lie, in metres
 * @param tag the name other entries' {@code "group:<tag>"} refer to, or null
 */
@PublicApi
public record ScatterEntry(List<String> prefabs, List<Integer> weights, String loot, int countMin, int countMax,
        boolean perArea, float spacing, float slope, Map<Near, Float> near, Map<String, Float> nearGroup,
        Map<Near, Float> away, int groupMin, int groupMax, float groupSpread, Turn turn, Layer layer, String tag) {

    /** What an object can be near or away from. */
    public enum Near {
        /** Ground steeper than 60°. */
        CLIFF,
        /** Ground under the theme's water level. */
        WATER,
        /** A gate's middle. */
        GATE,
        /** The path. */
        PATH,
        /**
         * Off the path but reached on foot: 6 m from the path at least and the entry's distance at most (only as
         * {@code near}; GD3-002's "items lie where a detour leads").
         */
        DETOUR
    }

    /** How an object is turned about Y. */
    public enum Turn {
        /** A whole number of degrees from the seed. */
        RANDOM,
        /** Its +Z towards the nearest cliff, for crates at walls; random where no cliff is within 4 m. */
        FACE_CLIFF,
        /** Not turned. */
        NONE
    }

    /** What the object is to the checks. */
    public enum Layer {
        /** Stands in the way: its footprint is taken out of the walkable ground. */
        PROP,
        /** Is picked up: it must be reached from a gate. */
        ITEM
    }

    public ScatterEntry {
        prefabs = List.copyOf(prefabs);
        weights = List.copyOf(weights);
        near = Map.copyOf(near);
        nearGroup = Map.copyOf(nearGroup);
        away = Map.copyOf(away);
    }

    /** Whether the entry places items from a loot table rather than props. */
    public boolean isLoot() {
        return loot != null;
    }
}
