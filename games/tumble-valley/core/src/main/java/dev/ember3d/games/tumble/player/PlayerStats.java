package dev.ember3d.games.tumble.player;

import dev.ember3d.ecs.World;
import dev.ember3d.kit.character.CharacterController;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.stats.StatBinding;
import dev.ember3d.kit.stats.Stats;
import dev.ember3d.kit.stats.StatsSystem;
import java.util.List;

/**
 * The salvager's attributes (F3-045) that the upgrades (F3-093) change, and the fields they drive. The weapon attributes
 * are read again from the {@code Weapon} whenever another weapon is taken ({@link #rebaseWeapon}); more health heals the
 * difference, so a new point comes full. {@link #AMMO_CAPACITY} drives no field: the arsenal multiplies each weapon's
 * ammo by it.
 */
public final class PlayerStats {

    public static final String HEALTH_MAX = "health.max";
    public static final String MOVE_SPEED = "move.speed";
    public static final String WEAPON_DAMAGE = "weapon.damage";
    public static final String WEAPON_RATE = "weapon.rate";
    public static final String WEAPON_PUSH = "weapon.push";
    public static final String AMMO_CAPACITY = "ammo.capacity";
    /** The attributes read from the held weapon. */
    public static final List<String> WEAPON = List.of(WEAPON_DAMAGE, WEAPON_RATE, WEAPON_PUSH);

    private PlayerStats() {
    }

    /** Binds every attribute on the system. */
    public static StatsSystem bind(StatsSystem stats) {
        return stats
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
                            h.current += max - h.max;
                        }
                        h.max = max;
                        h.current = Math.min(h.current, max);
                    }
                })
                .bind(MOVE_SPEED, new StatBinding() {
                    @Override
                    public float read(World world, int entity) {
                        CharacterController c = world.get(entity, CharacterController.class);
                        return c == null ? Float.NaN : c.speed;
                    }

                    @Override
                    public void write(World world, int entity, float value) {
                        world.get(entity, CharacterController.class).speed = value;
                    }
                })
                .bind(WEAPON_DAMAGE, weapon((w, v) -> w.damage = Math.max(0, Math.round(v)), w -> w.damage))
                .bind(WEAPON_RATE, weapon((w, v) -> w.rate = Math.max(0.1f, v), w -> w.rate))
                .bind(WEAPON_PUSH, weapon((w, v) -> w.push = Math.max(0f, v), w -> w.push));
    }

    /** Gives a new salvager's stats the bases that no field holds. */
    public static void prepare(Stats stats) {
        if (!stats.has(AMMO_CAPACITY) || Float.isNaN(stats.base(AMMO_CAPACITY))) {
            stats.setBase(AMMO_CAPACITY, 1f);
        }
    }

    /** The held weapon's fields were replaced: read the weapon attributes' bases from them again. */
    public static void rebaseWeapon(Stats stats) {
        for (String a : WEAPON) {
            stats.rebase(a);
        }
    }

    /** The share of each weapon's ammo the salvager carries: 1, more with upgrades. */
    public static float ammoCapacity(Stats stats) {
        float v = stats == null ? Float.NaN : stats.value(AMMO_CAPACITY);
        return Float.isNaN(v) ? 1f : v;
    }

    private interface Set {
        void set(Weapon weapon, float value);
    }

    private interface Get {
        float get(Weapon weapon);
    }

    private static StatBinding weapon(Set set, Get get) {
        return new StatBinding() {
            @Override
            public float read(World world, int entity) {
                Weapon w = world.get(entity, Weapon.class);
                return w == null ? Float.NaN : get.get(w);
            }

            @Override
            public void write(World world, int entity, float value) {
                set.set(world.get(entity, Weapon.class), value);
            }
        };
    }
}
