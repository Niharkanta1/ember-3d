package dev.ember3d.kit.ai;

import static org.assertj.core.api.Assertions.assertThat;

import dev.ember3d.collision.Collider;
import dev.ember3d.collision.Collision;
import dev.ember3d.collision.CollisionSystem;
import dev.ember3d.collision.Mover;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.character.CharacterMotor;
import dev.ember3d.kit.character.CharacterSystem;
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.Intent;
import dev.ember3d.kit.common.Team;
import dev.ember3d.navgrid.NavGrid;
import dev.ember3d.navgrid.NavGridBuilder;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 60 swarmers looking every 0.1 s hunt a moving player in a walled 32 x 32 m room on a 64 x 64 grid (F3-030,
 * criterion 6). The AI systems' share of a fixed step must stay under 0.5 ms on desktop, best of five batches; the
 * whole step (with the motors and collision) is printed for reference.
 */
class AiBenchmarkTest {

    static final float DT = 1f / 60f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Collision collision = new Collision(world, events);
    final NavGrid grid = new NavGrid(64, 64, 0.5f, -16f, -16f);
    final PerceptionSystem perception = new PerceptionSystem(world, collision);
    final SwarmSystem swarm = new SwarmSystem(world, collision, grid);
    int player;
    int steps;
    long aiStart;
    long aiTime;

    /** Marks the one entity the stopwatch systems run over. */
    static final class Clock {
    }

    /** Reads the clock before the AI systems. */
    final class StartClock extends EntitySystem {
        StartClock() {
            super(Phase.FIXED, world.family(Clock.class));
        }

        @Override
        protected void process(int entity, float delta) {
            aiStart = System.nanoTime();
        }
    }

    /** Adds the time since {@link StartClock} after the AI systems. */
    final class StopClock extends EntitySystem {
        StopClock() {
            super(Phase.FIXED, world.family(Clock.class));
        }

        @Override
        protected void process(int entity, float delta) {
            aiTime += System.nanoTime() - aiStart;
        }
    }

    @Test
    @Tag("timing")
    void sixtySwarmersStayUnderHalfAMillisecond() {
        wall(16.5f, 0f, 0.5f, 17f);
        wall(-16.5f, 0f, 0.5f, 17f);
        wall(0f, 16.5f, 17f, 0.5f);
        wall(0f, -16.5f, 17f, 0.5f);
        wall(-6f, 0f, 6f, 0.3f);   // two walls to go around
        wall(8f, 6f, 0.3f, 5f);
        collision.step();
        new NavGridBuilder(collision, world).agentRadius(0.4f).build(grid);
        world.addSystem(new StartClock());
        world.addSystem(perception);
        world.addSystem(swarm);
        world.addSystem(new StopClock());
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new CollisionSystem(world, collision));

        player = actor(0f, 8f, 1);
        world.add(player, new Clock());
        for (int i = 0; i < 60; i++) {
            int e = actor(-14f + (i % 12) * 2.4f, -14f + (i / 12) * 2f, 2);
            Senses s = world.add(e, new Senses());
            s.range = 40f;
            s.memorySeconds = 100f;
            world.add(e, new Swarm());
            world.add(e, new Intent());
            CharacterMotor m = world.add(e, new CharacterMotor());
            m.speed = 3f;
        }
        for (int i = 0; i < 600; i++) {
            step();
        }

        long bestAi = Long.MAX_VALUE;
        long bestAll = Long.MAX_VALUE;
        for (int batch = 0; batch < 5; batch++) {
            aiTime = 0;
            long start = System.nanoTime();
            for (int i = 0; i < 300; i++) {
                step();
            }
            bestAll = Math.min(bestAll, (System.nanoTime() - start) / 300);
            bestAi = Math.min(bestAi, aiTime / 300);
        }
        System.out.printf("AI systems: %.3f ms per step; whole fixed step: %.3f ms (60 swarmers, best of 5)%n",
                bestAi / 1e6, bestAll / 1e6);
        assertThat(swarm.fields()).isEqualTo(1);
        assertThat(bestAi).as("nanoseconds per step").isLessThan(500_000L);
    }

    /** One fixed step with the player walking a 10 m square. */
    private void step() {
        steps++;
        float s = (steps % 800) / 200f;   // 0-4 along the square's sides
        int side = (int) s;
        float f = s - side;
        float x = switch (side) { case 0 -> -5f + 10f * f; case 1 -> 5f; case 2 -> 5f - 10f * f; default -> -5f; };
        float z = switch (side) { case 0 -> 3f; case 1 -> 3f + 10f * f; case 2 -> 13f; default -> 13f - 10f * f; };
        world.get(player, Transform.class).position.set(x, 0f, z);
        world.runPhase(Phase.FIXED, time);
        events.flush();
    }

    private void wall(float x, float z, float halfX, float halfZ) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        Collider c = world.add(e, new Collider());
        c.shape = Collider.Shape.BOX;
        c.halfX = halfX;
        c.halfZ = halfZ;
    }

    private int actor(float x, float z, int team) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Collider()).radius = 0.4f;
        world.add(e, new Mover());
        world.add(e, new Team()).id = team;
        world.add(e, new Health()).max = 3;
        return e;
    }
}
