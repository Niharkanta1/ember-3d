package dev.ember3d.collision;

import dev.ember3d.core.Phase;
import dev.ember3d.core.PublicApi;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import java.util.Objects;

/**
 * The fixed-step work of a {@link Collision} (F3-023): re-syncs its grid with colliders created, destroyed, moved or
 * changed outside {@link Collision#move}, then updates triggers and queues {@link TriggerEntered} and
 * {@link TriggerExited}. Add it after the game's movement systems.
 */
@PublicApi
public final class CollisionSystem extends EntitySystem {

    private final Collision collision;

    public CollisionSystem(World world, Collision collision) {
        super(Phase.FIXED, world.family(Transform.class, Collider.class));
        this.collision = Objects.requireNonNull(collision, "collision");
    }

    @Override
    protected void process(int entity, float delta) {
        // all work is done once per step in end()
    }

    @Override
    protected void end() {
        collision.step();
    }
}
