package dev.ember3d.games.tumble.weapon;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.assets.Assets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * The four weapons (F3-093) in the order the switch goes through them, read from the assets {@code weapon.blaster},
 * {@code weapon.scatter}, {@code weapon.lobber} and {@code weapon.rail}. The blaster is held at the start, fires for
 * ever and is the one taken when another runs dry.
 */
public final class TumbleWeapons {

    /** The asset and item IDs of the weapons start with this. */
    public static final String ITEM_PREFIX = "weapon.";
    public static final String BLASTER = "blaster";
    public static final List<String> ORDER = List.of(BLASTER, "scatter", "lobber", "rail");

    private final List<WeaponKind> kinds;

    private TumbleWeapons(List<WeaponKind> kinds) {
        this.kinds = Collections.unmodifiableList(kinds);
    }

    public static TumbleWeapons read(Assets assets) {
        return read(id -> assets.get(id, JsonValue.class));
    }

    /**
     * Reads every weapon of {@link #ORDER} by its asset ID.
     *
     * @throws IllegalArgumentException naming the file when a weapon is missing or wrong, or the blaster is not
     *     unlimited
     */
    public static TumbleWeapons read(Function<String, JsonValue> json) {
        List<WeaponKind> kinds = new ArrayList<>(ORDER.size());
        for (String id : ORDER) {
            kinds.add(WeaponKind.parse(id, json.apply(ITEM_PREFIX + id)));
        }
        if (!kinds.get(0).unlimited() || kinds.get(0).throwsGrenades()) {
            throw new IllegalArgumentException("weapons/" + BLASTER + ".json: the blaster must fire projectiles for "
                    + "ever (ammo 0)");
        }
        return new TumbleWeapons(kinds);
    }

    /** @throws IllegalArgumentException for an unknown ID */
    public WeaponKind get(String id) {
        return kinds.get(index(id));
    }

    /** The weapon's place in {@link #ORDER}. */
    public int index(String id) {
        int i = ORDER.indexOf(id);
        if (i < 0) {
            throw new IllegalArgumentException("Unknown weapon " + id + " (known: " + ORDER + ")");
        }
        return i;
    }

    public WeaponKind at(int index) {
        return kinds.get(index);
    }

    public int size() {
        return kinds.size();
    }

    public List<WeaponKind> all() {
        return kinds;
    }

    /** The weapon a pickup of {@code item} gives, or null when the item is no weapon. */
    public WeaponKind ofItem(String item) {
        if (item == null || !item.startsWith(ITEM_PREFIX)) {
            return null;
        }
        int i = ORDER.indexOf(item.substring(ITEM_PREFIX.length()));
        return i < 0 ? null : kinds.get(i);
    }
}
