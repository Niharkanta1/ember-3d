package dev.ember3d.games.tumble;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.games.tumble.boss.Foreman;
import dev.ember3d.games.tumble.enemy.Bomb;
import dev.ember3d.games.tumble.enemy.Enemy;
import dev.ember3d.games.tumble.ui.Workbench;
import dev.ember3d.games.tumble.weapon.Grenade;
import dev.ember3d.kit.ai.AiKit;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.interaction.InteractionKit;
import dev.ember3d.kit.inventory.InventoryKit;
import dev.ember3d.kit.physics.PhysicsKit;
import dev.ember3d.kit.stats.StatsKit;
import dev.ember3d.physics.PhysicsComponents;

/**
 * Every component the game's prefabs and places create: the physics module's, the kits' characters, health and
 * weapons, breakable props, senses and brains, inventories, pickups, stats and stations, and the game's enemies,
 * bombs, boss, grenades and workbench. The Android release build keeps exactly these through R8.
 */
public final class TumbleComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        CharacterKit.register(registry);
        CommonKit.register(registry);
        CombatKit.register(registry);
        PhysicsKit.register(registry);
        AiKit.register(registry);
        registry.register(Enemy.class, Enemy::new);
        registry.register(Bomb.class, Bomb::new);
        registry.register(Foreman.class, Foreman::new);
        InventoryKit.register(registry);
        StatsKit.register(registry);
        InteractionKit.register(registry);
        registry.register(Grenade.class, Grenade::new);
        registry.register(Workbench.class, Workbench::new);
    }
}
