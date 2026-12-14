package dev.ember3d.games.shooter;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.ai.AiKit;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.interaction.InteractionKit;
import dev.ember3d.kit.inventory.InventoryKit;
import dev.ember3d.kit.stats.StatsKit;

/**
 * The kits' components (F3-044), so the game's prefabs and rooms can use them; also the Android build's keep rules
 * and the component schema the Blender add-on checks the rooms against ({@code worldRooms}).
 */
public final class ShooterComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        CommonKit.register(registry);
        CharacterKit.register(registry);
        CombatKit.register(registry);
        AiKit.register(registry);
        StatsKit.register(registry);
        InventoryKit.register(registry);
        InteractionKit.register(registry);
    }
}
