package dev.ember3d.demo.fps;

import dev.ember3d.demo.shooter.Gun;

/** The three weapons of this demo. */
final class FpsGuns {

    private FpsGuns() {
    }

    static Gun[] all() {
        return new Gun[] {pistol(), rifle(), launcher()};
    }

    private static Gun pistol() {
        Gun g = new Gun("Pistol");
        g.weapon.hitscan = true;
        g.weapon.damage = 26;
        g.weapon.rate = 5f;
        g.weapon.spread = 0.5f;
        g.weapon.falloffStart = 15f;
        g.weapon.falloffEnd = 45f;
        g.weapon.falloffDamage = 0.5f;
        g.ammo.magazine = 12;
        g.ammo.loaded = 12;
        g.ammo.reserve = -1;
        g.ammo.reloadSeconds = 1.1f;
        g.recoil.up = 1.4f;
        g.recoil.aside = 0.4f;
        g.recoil.spreadPerShot = 0.8f;
        return g;
    }

    private static Gun rifle() {
        Gun g = new Gun("Rifle");
        g.weapon.hitscan = true;
        g.weapon.damage = 18;
        g.weapon.rate = 9f;
        g.weapon.spread = 0.7f;
        g.weapon.falloffStart = 25f;
        g.weapon.falloffEnd = 60f;
        g.weapon.falloffDamage = 0.6f;
        g.ammo.magazine = 30;
        g.ammo.loaded = 30;
        g.ammo.reserve = 180;
        g.ammo.reloadSeconds = 1.8f;
        g.recoil.up = 0.7f;
        g.zoom = 40f;
        return g;
    }

    private static Gun launcher() {
        Gun g = new Gun("Launcher");
        g.weapon.projectile = "prefab.rocket";
        g.weapon.speed = 30f;
        g.weapon.damage = 40;
        g.weapon.rate = 1f;
        g.weapon.loudness = 40f;
        g.weapon.range = 80f;
        g.weapon.impactEffect = null;
        g.ammo.magazine = 1;
        g.ammo.loaded = 1;
        g.ammo.reserve = 8;
        g.ammo.reloadSeconds = 1.5f;
        g.recoil.up = 3f;
        g.recoil.spreadPerShot = 0f;
        return g;
    }
}
