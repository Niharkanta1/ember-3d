package dev.ember3d.games.tumble.weapon;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.HealthSystem;
import java.util.Objects;

/** Burns the grenades' fuses (F3-093): at the end of one the grenade loses its health, so it explodes (F3-088). */
public final class GrenadeSystem extends EntitySystem {

    private final HealthSystem health;

    public GrenadeSystem(World world, HealthSystem health) {
        super(Phase.FIXED, world.family(Grenade.class));
        this.health = Objects.requireNonNull(health, "health");
    }

    @Override
    protected void process(int entity, float delta) {
        Grenade g = world().get(entity, Grenade.class);
        g.age += delta;
        if (g.age >= g.fuse) {
            health.kill(entity, World.NONE);
        }
    }
}
