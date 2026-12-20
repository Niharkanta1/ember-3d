package dev.ember3d.games.tumble.item;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.Health;

/** Counts shields down (F3-093) and sets the shielded health's damage multiplier; at the end it is 1 again. */
public final class ShieldSystem extends EntitySystem {

    public ShieldSystem(World world) {
        super(Phase.FIXED, world.family(Shield.class, Health.class));
    }

    @Override
    protected void process(int entity, float delta) {
        Shield s = world().get(entity, Shield.class);
        Health h = world().get(entity, Health.class);
        s.secondsLeft -= delta;
        if (s.secondsLeft > 0f) {
            h.damageMultiplier = s.armour;
        } else {
            h.damageMultiplier = 1;
            world().remove(entity, Shield.class);
        }
    }
}
