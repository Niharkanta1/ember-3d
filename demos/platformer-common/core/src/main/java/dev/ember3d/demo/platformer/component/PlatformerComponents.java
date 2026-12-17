package dev.ember3d.demo.platformer.component;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.physics.PhysicsComponents;

/** The components of both platformer demos: the physics module's, the character kit's and those of this package. */
public final class PlatformerComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        CharacterKit.register(registry);
        registry.register(Checkpoint.class, Checkpoint::new)
                .register(Hazard.class, Hazard::new)
                .register(Coin.class, Coin::new)
                .register(Crystal.class, Crystal::new)
                .register(CrystalGate.class, CrystalGate::new)
                .register(NarrowBoard.class, NarrowBoard::new)
                .register(Goal.class, Goal::new)
                .register(SpringPad.class, SpringPad::new)
                .register(LiftCall.class, LiftCall::new)
                .register(EnvironmentZone.class, EnvironmentZone::new);
    }
}
