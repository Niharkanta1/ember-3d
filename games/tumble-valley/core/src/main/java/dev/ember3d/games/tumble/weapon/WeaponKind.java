package dev.ember3d.games.tumble.weapon;

import com.badlogic.gdx.utils.JsonValue;

/**
 * One of the four weapons (F3-093), from {@code weapons/<id>.json}: how often it fires, what it fires and how hard its
 * shots push. A weapon fires {@link #projectile}s through the combat kit, or throws {@link #grenade}s: bodies that
 * bounce and explode. {@link #ammo} is how much it carries, 0 for no limit (the blaster).
 *
 * @param every seconds between shots
 * @param pellets projectiles in one shot, spread evenly over {@code arc} degrees
 * @param spread a random turn of up to this many degrees either way, per projectile
 * @param speed metres a second; a grenade's speed along the ground
 * @param push the push at the place hit, newton seconds (F3-084)
 * @param knockback how far a character hit is thrown back, metres
 * @param pierce extra targets a projectile passes through
 * @param foundAtDepth the area depth from which clearing an area leaves it to be found; 0 for the weapon held at the
 *     start
 * @param knocksOver its hits knock over enemies that can be stunned, from any side (the rail and the Bruisers)
 */
public record WeaponKind(String id, String name, float every, int damage, int pellets, float arc, float spread,
        float speed, float range, float push, float knockback, int pierce, int ammo, String projectile,
        String grenade, String sound, int foundAtDepth, boolean knocksOver) {

    public WeaponKind {
        if (every <= 0f || speed <= 0f || range <= 0f) {
            throw new IllegalArgumentException(where(id) + "every, speed and range must be above 0");
        }
        if (pellets < 1 || ammo < 0 || pierce < 0 || damage < 0 || foundAtDepth < 0) {
            throw new IllegalArgumentException(where(id) + "pellets must be 1 or more; ammo, pierce, damage and "
                    + "foundAtDepth 0 or more");
        }
        if ((projectile == null) == (grenade == null)) {
            throw new IllegalArgumentException(where(id) + "needs either a projectile or a grenade");
        }
    }

    /** Reads a weapon; {@code id} is its file's name. */
    static WeaponKind parse(String id, JsonValue v) {
        if (v == null || !v.isObject()) {
            throw new IllegalArgumentException(where(id) + "missing or not an object");
        }
        return new WeaponKind(id, v.getString("name", id), v.getFloat("every", 0f), v.getInt("damage", 0),
                v.getInt("pellets", 1), v.getFloat("arc", 0f), v.getFloat("spread", 0f), v.getFloat("speed", 0f),
                v.getFloat("range", 0f), v.getFloat("push", 0f), v.getFloat("knockback", 0f), v.getInt("pierce", 0),
                v.getInt("ammo", 0), v.getString("projectile", null), v.getString("grenade", null),
                v.getString("sound", null), v.getInt("foundAtDepth", 0), v.getBoolean("knocksOver", false));
    }

    /** Throws grenades rather than firing projectiles. */
    public boolean throwsGrenades() {
        return grenade != null;
    }

    /** Fires for ever. */
    public boolean unlimited() {
        return ammo == 0;
    }

    /** Its item, the pickup that gives it: {@code weapon.<id>}. */
    public String item() {
        return TumbleWeapons.ITEM_PREFIX + id;
    }

    private static String where(String id) {
        return "weapons/" + id + ".json: ";
    }
}
