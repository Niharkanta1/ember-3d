package dev.ember3d.kit.combat;

import com.badlogic.gdx.utils.ObjectMap;
import dev.ember3d.core.PublicApi;
import java.util.Objects;

/**
 * What is fitted to a weapon (F3-163): for each place, such as "sight", the name of a part. {@link #apply} gives the
 * weapon's numbers with them.
 *
 * <pre>{@code
 * WeaponParts parts = new WeaponParts(weapon, ammo, recoil);   // as they are without any part
 * parts.fit("magazine", "large");
 * parts.apply(catalog);
 * }</pre>
 */
@PublicApi
public final class WeaponParts {

    private final Weapon weapon;
    private final Ammo ammo;
    private final Recoil recoil;
    private final float damage;
    private final float rate;
    private final float range;
    private final float spread;
    private final float loudness;
    private final float up;
    private final float aside;
    private final int magazine;
    private final float reloadSeconds;
    private final ObjectMap<String, String> fitted = new ObjectMap<>();

    /** @param ammo and {@code recoil} may be null */
    public WeaponParts(Weapon weapon, Ammo ammo, Recoil recoil) {
        this.weapon = Objects.requireNonNull(weapon, "weapon");
        this.ammo = ammo;
        this.recoil = recoil;
        damage = weapon.damage;
        rate = weapon.rate;
        range = weapon.range;
        spread = weapon.spread;
        loudness = weapon.loudness;
        up = recoil == null ? 0f : recoil.up;
        aside = recoil == null ? 0f : recoil.aside;
        magazine = ammo == null ? 0 : ammo.magazine;
        reloadSeconds = ammo == null ? 0f : ammo.reloadSeconds;
    }

    /** Fits a part to a place, in the place of the one there; null takes it off. */
    public void fit(String place, String part) {
        Objects.requireNonNull(place, "place");
        if (part == null) {
            fitted.remove(place);
        } else {
            fitted.put(place, part);
        }
    }

    /** The part at a place, or null. */
    public String at(String place) {
        return fitted.get(place);
    }

    /**
     * Works out the weapon's numbers from those it had without parts. Rounds that a smaller magazine has no room for go
     * back to the reserve.
     *
     * @param catalog every part by its name
     * @throws IllegalArgumentException for a fitted part that the catalog lacks; nothing is changed then
     */
    public void apply(ObjectMap<String, WeaponPart> catalog) {
        float[] share = {1f, 1f, 1f, 1f, 1f, 1f, 1f};
        int rounds = magazine;
        for (ObjectMap.Entry<String, String> e : new ObjectMap.Entries<>(fitted)) {
            WeaponPart p = catalog.get(e.value);
            if (p == null) {
                throw new IllegalArgumentException("No weapon part \"" + e.value + "\" for the place \"" + e.key
                        + "\"; there are " + catalog.keys().toArray().toString(", "));
            }
            share[0] *= p.damage;
            share[1] *= p.rate;
            share[2] *= p.range;
            share[3] *= p.spread;
            share[4] *= p.recoil;
            share[5] *= p.loudness;
            share[6] *= p.reloadSeconds;
            rounds = p.magazine > 0 ? p.magazine : rounds;
        }
        weapon.damage = Math.round(damage * share[0]);
        weapon.rate = rate * share[1];
        weapon.range = range * share[2];
        weapon.spread = spread * share[3];
        weapon.loudness = loudness * share[5];
        if (recoil != null) {
            recoil.up = up * share[4];
            recoil.aside = aside * share[4];
        }
        if (ammo != null) {
            ammo.magazine = rounds;
            ammo.reloadSeconds = reloadSeconds * share[6];
            int over = ammo.loaded - rounds;
            if (over > 0) {
                ammo.loaded = rounds;
                ammo.reserve += ammo.reserve >= 0 ? over : 0;
            }
        }
    }
}
