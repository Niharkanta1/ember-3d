package dev.ember3d.games.tumble.item;

import com.badlogic.gdx.utils.JsonValue;

/**
 * What an item does when taken (F3-093), from its entry in {@code items/items.json} next to the catalog's fields: health
 * it gives back, the seconds of a shield and the damage multiplier while it lasts, the share of ammo an ammo box fills, the grenades of
 * a pack, and after how many cleared areas the gate key is left. Items without such numbers (scrap, chips, weapons)
 * are kept or handed on.
 */
public record ItemKind(String id, int heal, float shieldSeconds, int armour, float ammoShare, int grenades,
        int afterClears) {

    public ItemKind {
        if (heal < 0 || shieldSeconds < 0f || armour < 0 || ammoShare < 0f || grenades < 0
                || afterClears < 0) {
            throw new IllegalArgumentException("items/items.json: item " + id + ": heal, seconds, share, grenades and "
                    + "afterClears must be 0 or more, armour (a damage multiplier) too");
        }
    }

    static ItemKind parse(JsonValue v) {
        return new ItemKind(v.getString("id", ""), v.getInt("heal", 0), v.getFloat("seconds", 0f),
                v.getInt("armour", 1), v.getFloat("share", 0f), v.getInt("grenades", 0), v.getInt("afterClears", 0));
    }
}
