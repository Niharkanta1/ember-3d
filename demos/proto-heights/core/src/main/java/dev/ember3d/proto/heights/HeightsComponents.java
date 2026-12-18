package dev.ember3d.proto.heights;

import dev.ember3d.data.ComponentRegistry;
import dev.ember3d.data.ComponentSetup;
import dev.ember3d.kit.character.CharacterKit;
import dev.ember3d.physics.PhysicsComponents;
import dev.ember3d.proto.heights.component.LedgeEdge;
import dev.ember3d.proto.heights.component.Shot;
import dev.ember3d.proto.heights.component.Target;

/** The physics module's components, the character kit's and the prototype's own. */
public final class HeightsComponents implements ComponentSetup {

    @Override
    public void register(ComponentRegistry registry) {
        new PhysicsComponents().register(registry);
        CharacterKit.register(registry);
        registry.register(Target.class, Target::new)
                .register(LedgeEdge.class, LedgeEdge::new)
                .register(Shot.class, Shot::new);
    }
}
