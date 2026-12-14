package dev.ember3d.games.shooter;

import com.badlogic.gdx.utils.JsonValue;
import dev.ember3d.core.Log;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.stats.Stats;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The four weapons (F3-048, GD3-001): their {@code Weapon} values from {@code world/weapons.json}, the one the player
 * holds, and its gun model on a child entity in front of the player's right shoulder.
 */
final class ShooterWeapons {

    private static final Log LOG = Log.get("shooter");

    static final String START = "pistol";
    static final String ITEM_PREFIX = "weapon.";
    /** Where the held gun sits, in the player's local space (the player's prefab is scaled 0.75). */
    static final float GUN_X = -0.45f;
    static final float GUN_Y = 1.05f;
    static final float GUN_Z = 0.35f;

    record WeaponDef(String id, String name, float rate, float speed, int damage, float range, float knockback,
            float spread, int count, float arc, int pierce) {
    }

    private final Map<String, WeaponDef> weapons;
    private String held = START;
    private int gun = World.NONE;

    private ShooterWeapons(Map<String, WeaponDef> weapons) {
        this.weapons = weapons;
    }

    static ShooterWeapons parse(JsonValue json, String source) {
        JsonValue list = json == null ? null : json.get("weapons");
        if (list == null || !list.isArray()) {
            throw new IllegalArgumentException(source + ": expected {\"weapons\": [...]}");
        }
        Map<String, WeaponDef> map = new LinkedHashMap<>();
        for (JsonValue v = list.child; v != null; v = v.next) {
            String id = v.getString("id", "");
            if (id.isBlank() || map.containsKey(id)) {
                throw new IllegalArgumentException(source + ": a weapon without an id or defined twice: " + id);
            }
            map.put(id, new WeaponDef(id, v.getString("name", id), v.getFloat("rate"), v.getFloat("speed"),
                    v.getInt("damage"), v.getFloat("range"), v.getFloat("knockback"), v.getFloat("spread", 0f),
                    v.getInt("count", 1), v.getFloat("arc", 0f), v.getInt("pierce", 0)));
        }
        if (!map.containsKey(START)) {
            throw new IllegalArgumentException(source + ": the starting weapon " + START + " is missing");
        }
        return new ShooterWeapons(map);
    }

    WeaponDef get(String id) {
        WeaponDef d = weapons.get(id);
        if (d == null) {
            throw new IllegalArgumentException("Unknown weapon " + id + " (known: " + weapons.keySet() + ")");
        }
        return d;
    }

    boolean contains(String id) {
        return weapons.containsKey(id);
    }

    List<WeaponDef> all() {
        return Collections.unmodifiableList(new ArrayList<>(weapons.values()));
    }

    String held() {
        return held;
    }

    int gun() {
        return gun;
    }

    /**
     * Gives the player a weapon: writes its values into the player's {@code Weapon}, re-bases the weapon attributes so
     * the upgrades apply to it on the next update (F3-045), and shows its gun. An unknown ID (an old save) gives the
     * pistol.
     */
    void equip(World world, PrefabLibrary prefabs, int player, String id) {
        if (!weapons.containsKey(id)) {
            LOG.warn("Unknown weapon " + id + ": the " + START + " instead");
            id = START;
        }
        WeaponDef d = weapons.get(id);
        Weapon w = world.get(player, Weapon.class);
        w.rate = d.rate();
        w.speed = d.speed();
        w.damage = d.damage();
        w.range = d.range();
        w.knockback = d.knockback();
        w.spread = d.spread();
        w.count = d.count();
        w.arc = d.arc();
        w.pierce = d.pierce();
        Stats stats = world.get(player, Stats.class);
        if (stats != null) {
            for (String a : ShooterStats.WEAPON) {
                stats.rebase(a);
            }
        }
        held = id;
        if (gun != World.NONE && world.isAlive(gun)) {
            world.destroy(gun);
        }
        gun = prefabs.spawn(world, "prefab.gun." + id, 0f, 0f, 0f);
        world.transforms().setParent(gun, player, false);
        world.get(gun, Transform.class).teleport(GUN_X, GUN_Y, GUN_Z);
    }

    /** The item ID of a weapon ({@code weapon.rifle}), or null when the item is not a weapon. */
    static String weaponOf(String item) {
        return item != null && item.startsWith(ITEM_PREFIX) ? item.substring(ITEM_PREFIX.length()) : null;
    }
}
