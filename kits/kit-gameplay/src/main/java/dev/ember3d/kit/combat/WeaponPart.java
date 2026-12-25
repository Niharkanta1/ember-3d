package dev.ember3d.kit.combat;

import dev.ember3d.core.PublicApi;
import java.util.Objects;

/** A part that can be fitted to a weapon (F3-163), such as a sight, a barrel or a magazine, and what it changes. */
@PublicApi
public final class WeaponPart {

    public final String name;
    /** Its model for the game to show, an asset ID, or null. */
    public String model;
    /** What the weapon's numbers are multiplied by. */
    public float damage = 1f;
    public float rate = 1f;
    public float range = 1f;
    public float spread = 1f;
    public float recoil = 1f;
    public float loudness = 1f;
    public float reloadSeconds = 1f;
    /** Rounds in the magazine; 0 leaves it. */
    public int magazine;

    public WeaponPart(String name) {
        this.name = Objects.requireNonNull(name, "name");
    }
}
