package dev.ember3d.demo.physics;

import dev.ember3d.core.Phase;
import dev.ember3d.ecs.EntitySystem;
import dev.ember3d.ecs.Transform;
import dev.ember3d.ecs.World;

/** Measures the systems between {@link Start} and {@link Stop}, in milliseconds per fixed step. */
final class StepTimer {

    private long started;
    private long nanos;
    private int steps;
    /** The average of the last finished stretch. */
    private float average;

    /** Ends a stretch: its average is {@link #average()} until the next one ends. */
    void finish() {
        average = steps == 0 ? 0f : nanos / 1e6f / steps;
        nanos = 0L;
        steps = 0;
    }

    float average() {
        return average;
    }

    /** Runs before the measured systems. */
    static final class Start extends EntitySystem {
        private final StepTimer timer;

        Start(World world, StepTimer timer) {
            super(Phase.FIXED, world.family(Transform.class));
            this.timer = timer;
        }

        @Override
        protected void process(int entity, float delta) {
        }

        @Override
        protected void end() {
            timer.started = System.nanoTime();
        }
    }

    /** Runs after the measured systems. */
    static final class Stop extends EntitySystem {
        private final StepTimer timer;

        Stop(World world, StepTimer timer) {
            super(Phase.FIXED, world.family(Transform.class));
            this.timer = timer;
        }

        @Override
        protected void begin() {
            timer.nanos += System.nanoTime() - timer.started;
            timer.steps++;
        }

        @Override
        protected void process(int entity, float delta) {
        }
    }
}
