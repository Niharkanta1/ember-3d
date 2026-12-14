package dev.ember3d.demo.world;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.ai.AiKit;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.combat.CombatKit;
import dev.ember3d.kit.common.CommonKit;

/**
 * The kits' components (F3-043), so the demo's prefabs and rooms can use them; also the Android build's keep rules
 * and the component schema the Blender add-on checks the rooms against ({@code worldRooms}).
 */
public final class WorldComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        CommonKit.register(registry);
        CharacterKit.register(registry);
        CombatKit.register(registry);
        AiKit.register(registry);
    }
}
