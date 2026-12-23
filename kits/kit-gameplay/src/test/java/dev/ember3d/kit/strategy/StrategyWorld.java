package dev.ember3d.kit.strategy;

import com.badlogic.gdx.utils.IntArray;
import dev.ember3d.core.Phase;
import dev.ember3d.core.internal.GameLoop;
import dev.ember3d.core.internal.TimeState;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;
import dev.ember3d.event.internal.DefaultEventBus;
import dev.ember3d.kit.selection.OrderDone;
import dev.ember3d.kit.selection.OrderFailed;
import dev.ember3d.kit.selection.OrderQueue;
import dev.ember3d.kit.selection.Orders;
import dev.ember3d.navgrid.NavGrid;

/** A map with a border, orders and walking, one fixed step a frame: what the tests of this package share. */
class StrategyWorld {

    static final float DT = 1f / 60f;

    final World world = new World(false);
    final DefaultEventBus events = new DefaultEventBus(false);
    final TimeState time = new TimeState(DT);
    final NavGrid grid;
    final Orders orders = new Orders(world, events);
    final GroupMoveSystem moving;
    final IntArray done = new IntArray();
    final IntArray failed = new IntArray();
    private final GameLoop loop = new GameLoop(() -> 16_666_668L, time, this::run, 5);

    StrategyWorld(int size) {
        grid = new NavGrid(size, size, 1f, 0f, 0f);
        grid.fill(true);
        for (int i = 0; i < size; i++) {
            grid.setWalkable(i, 0, false);
            grid.setWalkable(i, size - 1, false);
            grid.setWalkable(0, i, false);
            grid.setWalkable(size - 1, i, false);
        }
        world.addSystem(orders);
        moving = new GroupMoveSystem(world, grid, orders);
        events.on(OrderDone.class, e -> done.add(e.entity()));
        events.on(OrderFailed.class, e -> failed.add(e.entity()));
    }

    /** Adds the walking after what the test puts before it. */
    StrategyWorld ready() {
        world.addSystem(moving);
        return this;
    }

    private void run(Phase phase) {
        world.runPhase(phase, time);
        if (phase == Phase.FIXED) {
            events.flush();
        }
    }

    /** Steps of the simulation, whatever the speed; frames of the loop are cut as needed. */
    void ticks(long n) {
        long to = time.fixedTick() + n;
        while (time.fixedTick() < to) {
            loop.frame();
        }
    }

    void steps(int n) {
        for (int i = 0; i < n; i++) {
            loop.frame();
        }
    }

    void wall(int x0, int z0, int x1, int z1) {
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                grid.setWalkable(x, z, false);
            }
        }
    }

    int unit(float x, float z) {
        int e = world.create();
        world.add(e, new Transform()).teleport(x, 0f, z);
        world.add(e, new Unit());
        world.add(e, new OrderQueue());
        return e;
    }

    float x(int e) {
        return world.get(e, Transform.class).position.x;
    }

    float z(int e) {
        return world.get(e, Transform.class).position.z;
    }

    Unit u(int e) {
        return world.get(e, Unit.class);
    }

    float distance(int e, float x, float z) {
        return (float) Math.hypot(x(e) - x, z(e) - z);
    }
}
