package dev.ember3d.games.tumble.enemy;

import dev.ember3d.data.PrefabLibrary;
import dev.ember3d.ecs.World;
import dev.ember3d.event.EventBus;
import dev.ember3d.games.tumble.world.ValleyWorld;
import dev.ember3d.kit.ai.Brain;
import dev.ember3d.kit.ai.BrainSystem;
import dev.ember3d.kit.ai.PerceptionSystem;
import dev.ember3d.kit.ai.SenseQueries;
import dev.ember3d.kit.ai.SwarmSystem;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.physics.PhysicsSenses;
import dev.ember3d.kit.procgen.GroundNav;
import dev.ember3d.navgrid.NavAgent;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavObstacles;
import dev.ember3d.physics.Physics;

/**
 * The enemies' systems for a playing scene (F3-092): senses (F3-085), brains, the walking grid that follows the player
 * over the valley (F3-086) with the props on it, swarm movement, the Bruisers' armour and stuns, the bombs, hard
 * landings, ragdolls and the areas' fights. Make it before the {@code CharacterControllerSystem} is added, so that the
 * brains steer in the same step; call {@link #update} each frame after the valley's.
 */
public final class ValleyEnemies {

    /** World cells (32 m) along a side of the walking grid: 96 m around the player. */
    private static final int GRID_CELLS = 3;
    /** The highest edge the enemies that jump get up, metres (the Lobber's {@code Jump} reaches a little higher). */
    private static final float JUMP_HEIGHT = 1.05f;

    private final World world;
    private final GroundNav nav;
    private final NavAgent agent;
    private final EnemyData data;
    private final EnemyRagdolls ragdolls;
    private final AreaFights fights;
    private final BruiserCharge bruisers;

    public ValleyEnemies(World world, EventBus events, Physics physics, PrefabLibrary prefabs, EnemyData data,
            ValleyWorld valley, HealthSystem health, AreaFights.Sight sight) {
        this.world = world;
        this.data = data;
        agent = new NavAgent();
        agent.jumpHeight = JUMP_HEIGHT;
        nav = new GroundNav(valley.ground(), agent, GRID_CELLS);
        SenseQueries senses = new PhysicsSenses(physics);
        EnemyBrains brains = new EnemyBrains(data, health);
        bruisers = new BruiserCharge(world, events, data, brains, physics);
        BrainSystem brainSystem = new BrainSystem(world);
        brains.register(brainSystem);
        new LobberStates(data, prefabs, nav.grid()).register(brainSystem);
        bruisers.register(brainSystem);
        world.addSystem(new PerceptionSystem(world, senses, events));
        world.addSystem(new NavObstacles(world, nav.grid(), agent.radius));
        SolidGround feet = new SolidGround(physics, valley.ground()::heightAt);   // the places' boxes are ground too
        world.addSystem(new SwarmSystem(world, senses, nav.grid(), feet));
        // the brains after the swarm, not before as in F3-030: a Swarm that is off still stops its mover, so the
        // states that move by themselves (a charge, a climb) must have the last word; one switched on moves next step
        world.addSystem(brainSystem);
        world.addSystem(bruisers);
        world.addSystem(new BombSystem(world, health));
        new HardLandings(world, events, data, health);
        ragdolls = new EnemyRagdolls(world, events);
        fights = new AreaFights(world, events, valley, data, prefabs, nav.grid(), ragdolls, sight);
    }

    /** Marks all the walking grid around (x, z) at once: behind the loading screen. */
    public void prime(float x, float z) {
        nav.updateAll(x, z);
    }

    /** Each frame, after the valley's update: the grid follows the player, fights start and end. */
    public void update(float playerX, float playerZ) {
        nav.update(playerX, playerZ);
        fights.update();
    }

    public void setPlayer(int player) {
        fights.setPlayer(player);
        bruisers.setPlayer(player);
    }

    public AreaFights fights() {
        return fights;
    }

    public EnemyData data() {
        return data;
    }

    /** The enemies' walking size, step and jump on the grid. */
    public NavAgent agent() {
        return agent;
    }

    public NavGrid grid() {
        return nav.grid();
    }

    public EnemyRagdolls ragdolls() {
        return ragdolls;
    }

    /**
     * A heavy blow knocks the enemy over (F3-093's rail): a kind that can be stunned is, for its stun's seconds, from
     * any side. Returns whether it was.
     */
    public boolean knockOver(int enemy) {
        if (!world.isAlive(enemy) || !world.has(enemy, Enemy.class)) {
            return false;
        }
        EnemyKind kind = data.kind(world.get(enemy, Enemy.class).kind);
        Brain brain = world.get(enemy, Brain.class);
        if (kind == null || kind.stun() == null || brain == null) {
            return false;
        }
        EnemyBrains.stun(world, enemy, kind.stun().seconds(), brain);
        return true;
    }
}
