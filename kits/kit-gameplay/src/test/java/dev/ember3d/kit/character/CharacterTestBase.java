package dev.ember3d.kit.character;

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
import dev.ember3d.kit.common.Health;
import dev.ember3d.kit.common.HealthSystem;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared set-up for the character kit tests (F3-028): a 10 x 10 m room of wall boxes (inside x and z from -5 to 5),
 * planar collision and a fixed-step loop of one 1/60 s step per frame.
 */
abstract class CharacterTestBase {

    static final float DT = 1f / 60f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final Collision collision = new Collision(world, events);
    final HealthSystem health = new HealthSystem(world, events);
    final List<Object> seen = new ArrayList<>();
    final GameLoop loop = new GameLoop(() -> 16_666_668L, time, phase -> {
        beforePhase(phase);
        world.runPhase(phase, time);
        if (phase == Phase.FIXED || phase == Phase.UPDATE) {
            events.flush();
        }
    }, 5);

    CharacterTestBase() {
        wall(5.5f, 0f, 0.5f, 6f);
        wall(-5.5f, 0f, 0.5f, 6f);
        wall(0f, 5.5f, 6f, 0.5f);
        wall(0f, -5.5f, 6f, 0.5f);
        world.addSystem(new CharacterSystem(world, events, collision));
        world.addSystem(new CollisionSystem(world, collision));
        world.addSystem(health);
        events.onGlobal(DodgeStarted.class, seen::add);
    }

    /** Called before each phase runs (the control tests begin the input frame here). */
    void beforePhase(Phase phase) {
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

    /** A character with a motor, a 0.4 m mover collider and health. */
    int character(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Collider()).radius = 0.4f;
        world.add(e, new Mover());
        world.add(e, new CharacterMotor());
        Health h = world.add(e, new Health());
        h.max = 6;
        return e;
    }

    CharacterMotor motor(int e) {
        return world.get(e, CharacterMotor.class);
    }

    Transform transform(int e) {
        return world.get(e, Transform.class);
    }

    long count(Class<?> type) {
        return seen.stream().filter(type::isInstance).count();
    }
}
