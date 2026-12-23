package dev.ember3d.demo.racing;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.common.CommonKit;
import dev.ember3d.kit.vehicle.VehicleKit;
import dev.ember3d.physics.PhysicsComponents;

/** The demo's components: the engine's, the physics' and the vehicles'. */
public final class RacingComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        CommonKit.register(registry);
        VehicleKit.register(registry);
    }
}
