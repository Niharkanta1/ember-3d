package dev.ember3d.games.tumble.weapon;

import dev.ember3d.assets.Assets;
import dev.ember3d.audio.Audio;
import dev.ember3d.core.Time;
import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.HitFlashSystem;
import dev.ember3d.kit.physics.Effects;
import dev.ember3d.kit.physics.Explosions;
import dev.ember3d.kit.physics.PhysicsShots;
import dev.ember3d.kit.physics.PieceSettings;
import dev.ember3d.kit.physics.PropBreakSystem;
import dev.ember3d.kit.procgen.LootRoller;
import dev.ember3d.particles.Particles;
import dev.ember3d.physics.Physics;

/**
 * The systems that make shots count: health, the projectiles over the physics, weapons, crates and barrels that break
 * into pieces (F3-087) and barrels that explode and set each other off (F3-088). Make it before the
 * {@code PhysicsSystem} and add {@link #explosions()} after it, as they read the bodies where its step left them.
 */
public final class ValleyCombat {

    /** Pieces of each kind made ahead, so the first breaks make no entities. */
    private static final int WARM_PIECES = 16;
    /** Explosions in one step, on every device (F3-088). */
    private static final int BLASTS_A_STEP = 4;

    private final HealthSystem health;
    private final WeaponSystem weapons;
    private final PropBreakSystem breaks;
    private final Explosions explosions;

    public ValleyCombat(World world, EventBus events, Time time, Assets assets, PrefabLibrary prefabs,
            Physics physics, Particles particles, Audio audio, LootRoller loot) {
        health = new HealthSystem(world, events);
        ProjectileSystem projectiles = new ProjectileSystem(world, time, prefabs, events, new PhysicsShots(physics),
                health, null);
        weapons = new WeaponSystem(world, projectiles);
        world.addSystem(weapons);
        world.addSystem(projectiles);
        world.addSystem(health);
        PieceSettings pieces = new PieceSettings();
        pieces.warm = WARM_PIECES;
        breaks = new PropBreakSystem(world, physics, prefabs, events, health, pieces).particles(particles)
                .audio(audio).drops(loot);
        world.addSystem(breaks);
        explosions = new Explosions(world, physics, events, health, Effects.of(particles, audio, world),
                BLASTS_A_STEP);
        explosions.defineAll(assets);
        world.addSystem(new HitFlashSystem(world, events));
    }

    public HealthSystem health() {
        return health;
    }

    public WeaponSystem weapons() {
        return weapons;
    }

    public PropBreakSystem breaks() {
        return breaks;
    }

    /** The explosions, to add after the {@code PhysicsSystem}. */
    public Explosions explosions() {
        return explosions;
    }
}
