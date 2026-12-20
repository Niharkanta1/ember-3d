package dev.ember3d.games.tumble.enemy;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.common.HealthSystem;

/**
 * Burns the fuses of the Lobbers' bombs (F3-092): a bomb whose {@link Bomb#fuse} is over loses its one point of
 * health, so that, as an {@code Explosive}, it goes off (F3-088). A shot does the same sooner.
 */
public final class BombSystem extends EntitySystem {

    private final HealthSystem health;

    public BombSystem(World world, HealthSystem health) {
        super(Phase.FIXED, world.family(Bomb.class));
        this.health = health;
    }

    @Override
    protected void process(int entity, float delta) {
        Bomb b = world().get(entity, Bomb.class);
        b.age += delta;
        if (b.age >= b.fuse) {
            health.kill(entity, World.NONE);
        }
    }
}
