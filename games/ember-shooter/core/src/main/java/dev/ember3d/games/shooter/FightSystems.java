package dev.ember3d.games.shooter;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.utils.FloatArray;
import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.app.EngineContext;
import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.Senses;
import dev.ember3d.kit.ai.Swarm;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.character.TwinStickControlSystem;
import dev.ember3d.kit.combat.ProjectileSystem;
import dev.ember3d.kit.combat.Weapon;
import dev.ember3d.kit.combat.WeaponSystem;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.HitFlashSystem;
import dev.ember3d.kit.common.Hurtbox;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.SpawnerSystem;
import dev.ember3d.kit.common.Team;
import dev.ember3d.kit.interaction.InteractionSystem;
import dev.ember3d.kit.stats.StatsSystem;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.particles.ParticleEffect;
import dev.ember3d.particles.Particles;
import dev.ember3d.render.DecalStyle;
import dev.ember3d.render.DirectionalLight;

/**
 * The fighting's systems, effects and corpses, the same in a run ({@link RunScene}) and in a map played from the editor
 * ({@link MapScene}, F3-058). It is {@code demo-arena}'s (F3-033).
 */
final class FightSystems {

    static final float NAV_CELL = 0.5f;
    static final float CORPSE_SECONDS = 1.5f;

    final HealthSystem health;
    final EnemyStates states;
    final BrainSystem brains;
    final ProjectileSystem projectiles;
    final ActorAnimation animation;

    private final EngineContext context;
    private final World world;
    private final IntArray dying = new IntArray();
    private final FloatArray dyingLeft = new FloatArray();
    private final Vector3 at = new Vector3();

    /** Adds the systems to the scene's world, in the order they run. */
    FightSystems(EngineContext context, World world) {
        this.context = context;
        this.world = world;
        defineEffects(context.particles());
        Collision collision = new Collision(world, context.events());
        health = new HealthSystem(world, context.events());
        states = new EnemyStates(health);
        brains = new BrainSystem(world);
        states.register(brains);
        projectiles = new ProjectileSystem(world, context.time(), context.prefabs(),
                context.events(), collision, health, context.renderer().decals())
                .decalStyle("scorch", new DecalStyle("texture.scorch").setSize(0.8f).setLifetime(30f, 2f))
                .particles(context.particles())
                .audio(context.audio());
        world.addSystem(ShooterStats.bind(new StatsSystem(world, context.events())));
        world.addSystem(new TwinStickControlSystem(world, context.input()));
        world.addSystem(new InteractionSystem(world, context.events(), context.input()).touchButton(true));
        world.addSystem(new PerceptionSystem(world, collision));
        world.addSystem(brains);
        // One swarm system on a placeholder grid: World takes one system per class and a NavGrid cannot move, so
        // the grid cannot follow fights across a streamed world (a finding, F3-043). Enemies steer straight at a
        // player they see (Swarm.directDistance in their prefabs) and slide along cover on collision.
        world.addSystem(new SwarmSystem(world, collision, new NavGrid(1, 1, NAV_CELL, 0f, 0f)));
        world.addSystem(new CharacterSystem(world, context.events(), collision));
        world.addSystem(new WeaponSystem(world, projectiles));
        world.addSystem(projectiles);
        world.addSystem(new SpawnerSystem(world, context.prefabs(), context.events()));
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(health);
        world.addSystem(new HitFlashSystem(world, context.events()));
        animation = new ActorAnimation(world);
        world.addSystem(animation);
    }

    /** Takes a dead enemy out of the fight and leaves its body for a moment; a broken prop goes at once. */
    void died(int e) {
        world.transforms().getWorldPosition(e, at);
        Team team = world.get(e, Team.class);
        if (team == null || team.id == 0) {
            context.particles().burst("poof", at.x, at.y + 0.4f, at.z, 0f, 1f, 0f);
            context.audio().playAt("sfx.death", at.x, at.y, at.z);
            world.destroy(e);   // a broken prop stays broken (F3-040)
            return;
        }
        if (team.id != RunScene.TEAM_ENEMY || dying.contains(e)) {
            return;
        }
        states.forget(e);
        for (Class<?> type : new Class<?>[] {Brain.class, Senses.class, Swarm.class, Weapon.class,
            Hurtbox.class, Collider.class, Mover.class}) {
            world.remove(e, type);
        }
        stop(world, e);
        world.get(e, CharacterMotor.class).takesKnockback = false;
        context.particles().burst("poof", at.x, at.y + 0.6f, at.z, 0f, 1f, 0f);
        context.audio().playAt("sfx.death", at.x, at.y, at.z);
        dying.add(e);
        dyingLeft.add(CORPSE_SECONDS);
    }

    static void stop(World world, int e) {
        Intent in = world.get(e, Intent.class);
        in.moveX = 0f;
        in.moveZ = 0f;
        in.firing = false;
    }

    void updateCorpses(float delta) {
        for (int i = dying.size - 1; i >= 0; i--) {
            float left = dyingLeft.get(i) - delta;
            if (left > 0f) {
                dyingLeft.set(i, left);
                continue;
            }
            int e = dying.get(i);
            if (world.isAlive(e)) {
                world.destroy(e);
            }
            dying.removeIndex(i);
            dyingLeft.removeIndex(i);
        }
    }

    static void addSun(World world) {
        int sun = world.create();
        Transform t = world.add(sun, new Transform());
        t.position.set(10f, 20f, 7f);
        t.lookAt(0f, 0f, 0f);
        DirectionalLight light = world.add(sun, new DirectionalLight());
        light.color.set(1f, 0.95f, 0.88f, 1f);
        light.intensity = 3f;
    }

    private static void defineEffects(Particles particles) {
        ParticleEffect muzzle = new ParticleEffect()
                .setColors(new Color(1f, 0.95f, 0.6f, 1f), new Color(1f, 0.5f, 0.1f, 0f))
                .setSizes(0.22f, 0.02f).setSpeed(2f, 4f).setLifetime(0.06f, 0.12f);
        muzzle.count = 4;
        muzzle.spread = 25f;
        particles.define("muzzle", muzzle);
        ParticleEffect sparks = new ParticleEffect()
                .setColors(new Color(1f, 0.85f, 0.4f, 1f), new Color(1f, 0.25f, 0.05f, 0f))
                .setSizes(0.1f, 0.03f).setSpeed(3f, 7f).setLifetime(0.15f, 0.35f);
        sparks.count = 7;
        sparks.spread = 70f;
        sparks.gravity = 10f;
        sparks.stretch = 0.03f;
        particles.define("sparks", sparks);
        ParticleEffect poof = new ParticleEffect()
                .setColors(new Color(0.75f, 0.7f, 0.85f, 0.8f), new Color(0.4f, 0.35f, 0.5f, 0f))
                .setSizes(0.35f, 0.9f).setSpeed(1f, 3f).setLifetime(0.4f, 0.8f);
        poof.additive = false;
        poof.count = 14;
        poof.spread = 180f;
        poof.drag = 2f;
        particles.define("poof", poof);
        ParticleEffect shield = new ParticleEffect()
                .setColors(new Color(1f, 1f, 1f, 1f), new Color(1f, 0.2f, 0.3f, 0f))
                .setSizes(0.5f, 0.1f).setSpeed(5f, 11f).setLifetime(0.4f, 0.9f);
        shield.count = 48;
        shield.spread = 180f;
        shield.drag = 2f;
        particles.define("shield", shield);
    }
}
