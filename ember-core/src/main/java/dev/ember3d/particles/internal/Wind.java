package dev.ember3d.particles.internal;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector3;
import dev.ember3d.render.internal.SmoothNoise;

/** The wind (F3-074): what is asked for, and what blows now, with gusts. Both in metres per second. */
final class Wind {

    /** Gusts in a second, about. */
    private static final float PACE = 0.45f;
    /** The most degrees that gusts of 1 turn the wind to either side. */
    private static final float TURN = 25f;

    /** Without gusts; the game may write it. */
    final Vector3 steady = new Vector3();
    /** How far gusts change the speed, as a share of it, 0 to 1. */
    float gusts = 0.3f;
    /** What blows now. */
    final Vector3 now = new Vector3();
    private double time;

    void advance(float delta) {
        time += delta * PACE;
        if (steady.isZero()) {
            now.setZero();
            return;
        }
        // a slow swell and something quicker on it, from -1 to 1 together
        float swell = 1.4f * SmoothNoise.at(1, time) + 0.6f * SmoothNoise.at(2, time * 3.1) - 1f;
        float turn = (2f * SmoothNoise.at(3, time * 0.7) - 1f) * TURN * gusts;
        float strength = 1f + gusts * swell;
        float cos = MathUtils.cosDeg(turn) * strength;
        float sin = MathUtils.sinDeg(turn) * strength;
        now.set(steady.x * cos + steady.z * sin, steady.y * strength, steady.z * cos - steady.x * sin);
    }
}
