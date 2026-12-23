package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.ObjectFloatMap;
import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.core.PublicApi;

/**
 * What each kind of weapon does to each kind of armour (F3-147). What is not named counts 1; 0 means that such a weapon
 * is no use, and nobody attacks with it.
 *
 * <pre>{@code
 * { "version": 1, "damage": { "sword": { "iron": 0.6, "stone": 0.1 }, "arrow": { "stone": 0 } } }
 * }</pre>
 */
@PublicApi
public final class DamageTable {

    private final ObjectMap<String, ObjectFloatMap<String>> rows = new ObjectMap<>();

    /** @throws IllegalArgumentException naming {@code file} and the entry, if something is wrong with it */
    public static DamageTable parse(JsonValue json, String file) {
        DamageTable table = new DamageTable();
        JsonValue damage = json.get("damage");
        if (damage == null || !damage.isObject()) {
            throw new IllegalArgumentException(file + ": \"damage\" is missing");
        }
        for (JsonValue row = damage.child; row != null; row = row.next) {
            for (JsonValue v = row.child; v != null; v = v.next) {
                if (!v.isNumber() || !(v.asFloat() >= 0f)) {
                    throw new IllegalArgumentException(file + ": damage." + row.name + "." + v.name
                            + " must be a number of 0 or more");
                }
                table.set(row.name, v.name, v.asFloat());
            }
        }
        return table;
    }

    public DamageTable set(String weapon, String armour, float factor) {
        ObjectFloatMap<String> row = rows.get(weapon);
        if (row == null) {
            row = new ObjectFloatMap<>();
            rows.put(weapon, row);
        }
        row.put(armour, factor);
        return this;
    }

    public float factor(String weapon, String armour) {
        ObjectFloatMap<String> row = rows.get(weapon);
        return row == null ? 1f : row.get(armour, 1f);
    }

    /** What a strike takes away: at least 1, unless the weapon is no use. */
    public int damage(String weapon, String armour, int amount) {
        float f = factor(weapon, armour);
        return f <= 0f || amount <= 0 ? 0 : Math.max(1, Math.round(amount * f));
    }
}
