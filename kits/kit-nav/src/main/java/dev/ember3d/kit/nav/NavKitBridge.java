package dev.ember3d.kit.nav;

import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.ai.WalkerSystem;
import dev.ember3d.nav.CrowdAgent;
import dev.ember3d.nav.CrowdSystem;

/**
 * Adds what kit.ai's walkers need on a navmesh (F3-100). Their components are registered by {@code AiKit} and
 * {@code NavKit}.
 */
@PublicApi
public final class NavKitBridge {

    private NavKitBridge() {
    }

    /**
     * Adds the walkers' system and, if the backend has a crowd, the crowd's two, in their order. Call it after adding
     * the brains and before the system that moves characters.
     *
     * <p>The crowd's {@code handleLinks} is off, so that walkers jump by themselves. Agents of the same crowd without a
     * {@code Walker} then wait at links for the game's {@code NavCrowd.finishLink}.
     */
    public static void addSystems(World world, EventBus events, NavMeshBackend backend) {
        WalkerSystem walkers = new WalkerSystem(world, backend, events);
        world.addSystem(walkers);
        if (backend.crowd() != null) {
            walkers.leaveTo(CrowdAgent.class);
            CrowdSystem crowd = new CrowdSystem(world, backend.crowd(), events);
            crowd.handleLinks = false;
            world.addSystem(crowd);
            world.addSystem(new CrowdWalkerSystem(world, backend, events));
        }
    }
}
