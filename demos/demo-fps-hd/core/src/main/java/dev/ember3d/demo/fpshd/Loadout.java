package dev.ember3d.demo.fpshd;

import dev.ember3d.camera.ViewSight;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.demo.shooter.Gun;
import dev.ember3d.demo.shooter.LevelPlay;
import dev.ember3d.demo.shooter.WeaponInHands;
import dev.ember3d.ecs.World;

/** The player's three weapons, and the sight on the rifle (F3-165). */
final class Loadout {

    /** The sights for the rifle, as in the prefabs' names. */
    static final String[] SIGHTS = {"iron", "dot", "scope"};
    static final int PISTOL = 0;
    static final int RIFLE = 1;
    static final int MARKSMAN = 2;
    private static final String[] NAMES = {"pistol", "rifle", "marksman"};
    /** The view around the sights when aimed, degrees. */
    private static final float NEARER = 55f;
    private static final float BESIDE_SCOPE = 50f;

    final Gun[] guns = new Gun[NAMES.length];
    private final WeaponInHands[] rifles = new WeaponInHands[SIGHTS.length];
    private final WeaponInHands[] held = new WeaponInHands[NAMES.length];
    private int sight;

    /**
     * @param layer the renderer's near layer
     * @param sight one of {@link #SIGHTS}
     */
    Loadout(World world, PrefabLibrary prefabs, int layer, int sight) {
        for (int i = 0; i < rifles.length; i++) {
            rifles[i] = new WeaponInHands(world, prefabs, "prefab.held-rifle-" + SIGHTS[i], layer);
        }
        held[PISTOL] = new WeaponInHands(world, prefabs, "prefab.held-pistol-iron", layer);
        held[MARKSMAN] = new WeaponInHands(world, prefabs, "prefab.held-marksman-scope", layer);
        guns[PISTOL] = gun(PISTOL);
        guns[MARKSMAN] = gun(MARKSMAN);
        mount(sight);
    }

    private Gun gun(int index) {
        WeaponInHands w = held[index];
        Gun g = new Gun(NAMES[index], w.weapon, w.ammo, w.recoil, w.steps);
        g.zoom = w.sight.kind == ViewSight.Kind.SCOPE ? BESIDE_SCOPE : NEARER;
        return g;
    }

    /** Puts this sight on the rifle, which comes with full magazines. */
    void mount(int index) {
        sight = index;
        held[RIFLE] = rifles[index];
        guns[RIFLE] = gun(RIFLE);
    }

    int sight() {
        return sight;
    }

    /** The rifle with this sight. */
    WeaponInHands rifle(int sight) {
        return rifles[sight];
    }

    WeaponInHands held(int index) {
        return held[index];
    }

    /** With the rifle in hand, as in demo-fps. */
    LevelPlay.Cast cast() {
        return new LevelPlay.Cast(guns, RIFLE, "prefab.depot-player", null, null);
    }
}
