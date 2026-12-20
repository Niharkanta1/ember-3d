package dev.ember3d.games.tumble.enemy;

import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.character.Landed;
import dev.ember3d.kit.common.HealthSystem;

/**
 * Enemies that land hard are hurt (F3-092): knocked off a ledge, thrown by a blast or dropped into a hollow, an enemy
 * landing faster than its kind's {@code landing.safeSpeed} loses health by how much faster. The enemies' own drops
 * (at most {@code Swarm.maxDrop}, 1.5 m: about 5.4 m/s) are safe.
 */
public final class HardLandings {

    private final World world;
    private final EnemyData data;
    private final HealthSystem health;

    public HardLandings(World world, EventBus events, EnemyData data, HealthSystem health) {
        this.world = world;
        this.data = data;
        this.health = health;
        events.on(Landed.class, this::landed);
    }

    private void landed(Landed l) {
        if (!world.isAlive(l.entity())) {
            return;
        }
        Enemy en = world.get(l.entity(), Enemy.class);
        EnemyKind kind = en == null ? null : data.kind(en.kind);
        if (kind == null) {
            return;
        }
        int damage = kind.landing().damage(l.speed());
        if (damage > 0) {
            health.damage(l.entity(), damage, World.NONE, 0f, 0f, 0f);
        }
    }
}
