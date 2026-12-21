package dev.ember3d.demo.navmesh;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.ai.AiKit;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.nav.NavKit;

/** The demo's components: the engine's, the kits' characters and AI, and the navmesh's agents, obstacles and word. */
public final class NavMeshDemoComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        CharacterKit.register(registry);
        CommonKit.register(registry);
        AiKit.register(registry);
        NavKit.register(registry);
    }
}
