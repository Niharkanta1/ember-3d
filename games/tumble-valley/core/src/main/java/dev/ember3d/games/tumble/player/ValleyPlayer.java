package dev.ember3d.games.tumble.player;

import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.physics.CapsuleBody;

/** Puts the salvager into the world from {@code prefab.player}. */
public final class ValleyPlayer {

    public static final String PREFAB = "prefab.player";
    /** Spawned this far above the ground, metres. */
    private static final float CLEARANCE = 0.05f;

    private ValleyPlayer() {
    }

    /**
     * The player on the ground at (x, y, z): it walks through the pieces of broken props, and its shots pass them
     * (F3-087).
     */
    public static int spawn(World world, PrefabLibrary prefabs, float x, float y, float z) {
        int player = prefabs.spawn(world, PREFAB, x, y + CLEARANCE, z);
        world.setName(player, "player");
        world.get(player, CapsuleBody.class).mask = PieceSettings.withoutDebris(~0);
        world.get(player, Weapon.class).mask = PieceSettings.withoutDebris(~0);
        return player;
    }
}
