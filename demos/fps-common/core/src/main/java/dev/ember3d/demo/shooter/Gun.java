package dev.ember3d.demo.shooter;

import dev.ember3d.kit.combat.Ammo;
import dev.ember3d.kit.combat.Recoil;
import dev.ember3d.kit.combat.ReloadSteps;
import dev.ember3d.kit.combat.Weapon;

/** One of the player's weapons: what hits, its ammunition and its recoil. */
public final class Gun {

    public final String name;
    public final Weapon weapon;
    public final Ammo ammo;
    public final Recoil recoil;
    /** How it is reloaded; null: in one go, as {@link Ammo} says. */
    public final ReloadSteps steps;
    /** The field of view when aimed, degrees. */
    public float zoom = 50f;

    public Gun(String name, Weapon weapon, Ammo ammo, Recoil recoil, ReloadSteps steps) {
        this.name = name;
        this.weapon = weapon;
        this.ammo = ammo;
        this.recoil = recoil;
        this.steps = steps;
    }

    /** One that nothing shows in steps, with the values that most have. */
    public Gun(String name) {
        this(name, new Weapon(), new Ammo(), new Recoil(), null);
        weapon.range = 120f;
        weapon.radius = 0f;
        weapon.loudness = 25f;
        weapon.knockback = 0f;
        weapon.impactEffect = "effect.hit";
        weapon.fireSound = "sfx.shot";
        weapon.push = 40f;
    }
}
