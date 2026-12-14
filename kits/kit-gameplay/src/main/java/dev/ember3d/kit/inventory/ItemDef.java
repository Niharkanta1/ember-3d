package dev.ember3d.kit.inventory;

import dev.ember3d.core.PublicApi;
import java.util.List;

/**
 * One item (F3-046): its ID and display name, how many an inventory may carry (0 = unlimited), the prefab a dropped
 * one is spawned from, how many fit in one dropped pickup, and its tags ({@code currency}, {@code heal}, ...).
 */
@PublicApi
public record ItemDef(String id, String name, int limit, String prefab, int perPickup, List<String> tags) {

    public ItemDef {
        tags = List.copyOf(tags);
    }

    public boolean hasTag(String tag) {
        return tags.contains(tag);
    }
}
