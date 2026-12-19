package dev.ember3d.demo.ground;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.World;

/**
 * Times the systems added between {@link #start()} and {@link #stop()} in {@code FIXED}: here the physics step, for
 * the phone's budget with many pieces about (F3-087). Keeps the worst step since {@link #restart()}.
 */
final class StepTimer {

    /** A marker no entity has: the timing systems run their {@code begin} only. */
    static final class Mark {
    }

    private final World world;
    private long started;
    private float last;
    private float worst;

    StepTimer(World world) {
        this.world = world;
    }

    /** The system to add before the timed ones. */
    EntitySystem start() {
        return new EntitySystem(Phase.FIXED, world.family(Mark.class)) {
            @Override
            protected void begin() {
                started = System.nanoTime();
            }

            @Override
            protected void process(int entity, float delta) {
            }
        };
    }

    /** The system to add after the timed ones. */
    EntitySystem stop() {
        return new EntitySystem(Phase.FIXED, world.family(Mark.class)) {
            @Override
            protected void begin() {
                last = (System.nanoTime() - started) / 1e6f;
                worst = Math.max(worst, last);
            }

            @Override
            protected void process(int entity, float delta) {
            }
        };
    }

    void restart() {
        worst = 0f;
    }

    float worst() {
        return worst;
    }
}
