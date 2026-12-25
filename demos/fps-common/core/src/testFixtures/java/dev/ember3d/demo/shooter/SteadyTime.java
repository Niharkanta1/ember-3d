package dev.ember3d.demo.shooter;

import dev.ember3d.core.Time;

/** Every frame and every step takes a sixtieth of a second. */
public final class SteadyTime implements Time {

    private static final float STEP = 1f / 60f;

    @Override
    public float delta() {
        return STEP;
    }

    @Override
    public float unscaledDelta() {
        return STEP;
    }

    @Override
    public float fixedDelta() {
        return STEP;
    }

    @Override
    public float alpha() {
        return 1f;
    }

    @Override
    public double elapsed() {
        return 0.0;
    }

    @Override
    public double unscaledElapsed() {
        return 0.0;
    }

    @Override
    public long fixedTick() {
        return 0L;
    }

    @Override
    public float timeScale() {
        return 1f;
    }

    @Override
    public void setTimeScale(float scale) {
    }

    @Override
    public boolean paused() {
        return false;
    }

    @Override
    public void setPaused(boolean paused) {
    }

    @Override
    public void step() {
    }

    @Override
    public long droppedFixedSteps() {
        return 0L;
    }
}
