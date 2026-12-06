package dev.ember3d.kit.ai;

import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Team;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavGridBuilder;

/**
 * Shared set-up for the AI kit tests (F3-030): a walled 20 x 20 m room (inside x and z from -10 to 10) on a 40 x 40
 * navigation grid of 0.5 m cells, planar collision, and perception, brains, swarm steering and character motors run at
 * one 1/60 s fixed step per frame. Tests add walls, then call {@link #buildGrid()}, then add actors.
 */
abstract class AiTestBase {

    static final float DT = 1f / 60f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Collision collision = new Collision(world, events);
    final HealthSystem health = new HealthSystem(world, events);
    final NavGrid grid = new NavGrid(40, 40, 0.5f, -10f, -10f);
    final PerceptionSystem perception = new PerceptionSystem(world, collision);
    final BrainSystem brains = new BrainSystem(world);
    final SwarmSystem swarm = new SwarmSystem(world, collision, grid);
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        world.runPhase(phase, time);
        if (phase == Phase.FIXED || phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);

    AiTestBase() {
        wall(10.5f, 0f, 0.5f, 11f);
        wall(-10.5f, 0f, 0.5f, 11f);
        wall(0f, 10.5f, 11f, 0.5f);
        wall(0f, -10.5f, 11f, 0.5f);
        addSystems();
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(health);
    }

    /** The AI systems, in order; the worked example adds the weapon systems after them. */
    void addSystems() {
        world.addSystem(perception);
        world.addSystem(brains);
        world.addSystem(swarm);
    }

    void frames(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    final int wall(float x, float z, float halfX, float halfZ) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = halfX;
        c.halfZ = halfZ;
        return e;
    }

    /** Marks the cells the walls cover (with a 0.4 m agent radius) as blocked. */
    void buildGrid() {
        collision.step();
        new NavGridBuilder(collision, world).agentRadius(0.4f).build(grid);
    }

    /** A standing actor of a team: a 0.4 m mover with 3 health. */
    int actor(float x, float z, int team) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Collider()).radius = 0.4f;
        world.add(e, new Mover());
        world.add(e, new Team()).id = team;
        Health h = world.add(e, new Health());
        h.max = 3;
        return e;
    }

    /** The player: team 1. */
    int player(float x, float z) {
        return actor(x, z, 1);
    }

    /** A looker of team 2 with senses (and nothing that moves it). */
    int looker(float x, float z) {
        int e = actor(x, z, 2);
        world.add(e, new Senses());
        return e;
    }

    /** A swarmer of team 2: senses, a swarm, an intent and a motor (4 m/s, no easing). */
    int swarmer(float x, float z) {
        int e = looker(x, z);
        world.add(e, new Swarm());
        world.add(e, new Intent());
        CharacterMotor m = world.add(e, new CharacterMotor());
        m.speed = 4f;
        m.acceleration = 0f;
        return e;
    }

    Senses senses(int e) {
        return world.get(e, Senses.class);
    }

    Intent intent(int e) {
        return world.get(e, Intent.class);
    }

    Transform transform(int e) {
        return world.get(e, Transform.class);
    }

    float distance(int a, int b) {
        Transform ta = transform(a);
        Transform tb = transform(b);
        float dx = ta.position.x - tb.position.x;
        float dz = ta.position.z - tb.position.z;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }
}
