package dev.ember3d.games.shooter;

import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.stats.StatBinding;
import dev.ember3d.kit.stats.StatsSystem;

/**
 * The game's attributes (F3-045) and the fields they drive: what upgrades (F3-048) change. Max health growing heals
 * the difference, so a Vitality upgrade gives the new heart at once.
 */
final class ShooterStats {

    static final String MOVE_SPEED = "move.speed";
    static final String DODGE_COOLDOWN = "dodge.cooldown";
    static final String HEALTH_MAX = "health.max";
    static final String WEAPON_RATE = "weapon.rate";
    static final String WEAPON_DAMAGE = "weapon.damage";
    static final String WEAPON_SPEED = "weapon.speed";
    static final String WEAPON_RANGE = "weapon.range";
    static final String WEAPON_PIERCE = "weapon.pierce";
    static final String WEAPON_COUNT = "weapon.count";
    static final String WEAPON_ARC = "weapon.arc";

    /** The weapon attributes, re-based when the player takes another weapon. */
    static final String[] WEAPON = {WEAPON_RATE, WEAPON_DAMAGE, WEAPON_SPEED, WEAPON_RANGE, WEAPON_PIERCE,
        WEAPON_COUNT, WEAPON_ARC};

    private ShooterStats() {
    }

    /** Binds every attribute on the system. */
    static StatsSystem bind(StatsSystem stats) {
        return stats
                .bind(MOVE_SPEED, motor((m, v) -> m.speed = v, m -> m.speed))
                .bind(DODGE_COOLDOWN, motor((m, v) -> m.dodgeCooldown = Math.max(0f, v), m -> m.dodgeCooldown))
                .bind(HEALTH_MAX, new StatBinding() {
                    @Override
                    public float read(World world, int entity) {
                        Health h = world.get(entity, Health.class);
                        return h == null ? Float.NaN : h.max;
                    }

                    @Override
                    public void write(World world, int entity, float value) {
                        Health h = world.get(entity, Health.class);
                        int max = Math.max(1, Math.round(value));
                        if (max > h.max && !h.dead) {
                            h.current += max - h.max;   // the new hearts come full
                        }
                        h.max = max;
                        h.current = Math.min(h.current, max);
                    }
                })
                .bind(WEAPON_RATE, weapon((w, v) -> w.rate = Math.max(0.1f, v), w -> w.rate))
                .bind(WEAPON_DAMAGE, weapon((w, v) -> w.damage = Math.max(1, Math.round(v)), w -> w.damage))
                .bind(WEAPON_SPEED, weapon((w, v) -> w.speed = v, w -> w.speed))
                .bind(WEAPON_RANGE, weapon((w, v) -> w.range = v, w -> w.range))
                .bind(WEAPON_PIERCE, weapon((w, v) -> w.pierce = Math.max(0, Math.round(v)), w -> w.pierce))
                .bind(WEAPON_COUNT, weapon((w, v) -> w.count = Math.max(1, Math.round(v)), w -> w.count))
                .bind(WEAPON_ARC, weapon((w, v) -> w.arc = v, w -> w.arc));
    }

    interface Set<T> {
        void set(T component, float value);
    }

    interface Get<T> {
        float get(T component);
    }

    static StatBinding motor(Set<CharacterMotor> set, Get<CharacterMotor> get) {
        return binding(CharacterMotor.class, set, get);
    }

    static StatBinding weapon(Set<Weapon> set, Get<Weapon> get) {
        return binding(Weapon.class, set, get);
    }

    static <T> StatBinding binding(Class<T> type, Set<T> set, Get<T> get) {
        return new StatBinding() {
            @Override
            public float read(World world, int entity) {
                T c = world.get(entity, type);
                return c == null ? Float.NaN : get.get(c);
            }

            @Override
            public void write(World world, int entity, float value) {
                set.set(world.get(entity, type), value);
            }
        };
    }
}
