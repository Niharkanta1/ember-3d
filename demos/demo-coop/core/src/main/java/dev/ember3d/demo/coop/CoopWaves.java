package dev.ember3d.demo.coop;

import com.badlogic.gdx.utils.IntArray;
import com.badlogic.gdx.utils.JsonValue;

/**
 * The waves of {@code data.waves} (F3-182), without the world: how many of each kind for one person, times the factor
 * for how many play. They come in groups at one gate after the other, faster for more people, and never more at once
 * than the file says for one person times the same factor.
 */
final class CoopWaves {

    static final String[] KINDS = {"prefab.chaser", "prefab.shooter", "prefab.spreader", "prefab.boss"};
    static final int BOSS = 3;
    /** The spec's phone budget is for 30, the desktop's for 40. */
    static final int MOST_ALIVE = 40;
    private static final int GROUP = 4;
    static final float PAUSE_SECONDS = 6f;

    /** Where the game puts an enemy; {@code slot} is its place in the group. */
    interface Spawn {
        void spawn(int kind, int gate, int slot);
    }

    private final JsonValue waves;
    private final float[] factors;
    private final int mostForOne;
    private final float groupSeconds;
    private float between;
    private final int gates;
    private final IntArray pending = new IntArray();
    private int next;
    private int wave;
    private int gate;
    private int most;
    private float wait = PAUSE_SECONDS / 2f;
    private boolean on;

    CoopWaves(JsonValue data, int gates) {
        waves = data.get("waves");
        factors = data.get("factors").asFloatArray();
        mostForOne = data.getInt("mostAlive");
        groupSeconds = data.getFloat("groupSeconds");
        this.gates = gates;
    }

    float factor(int people) {
        return factors[Math.max(0, Math.min(factors.length, people) - 1)];
    }

    int count() {
        return waves.size;
    }

    /** The wave that is on or was last, from 1; 0 before the first. */
    int wave() {
        return wave;
    }

    boolean on() {
        return on;
    }

    /** Whether the last wave is over. */
    boolean over() {
        return !on && wave == waves.size;
    }

    boolean isLast() {
        return wave == waves.size;
    }

    float untilNext() {
        return on ? 0f : wait;
    }

    int left(int alive) {
        return pending.size - next + alive;
    }

    /**
     * @param people how many play, for the next wave's size
     * @return whether a wave begins now
     */
    boolean update(float delta, int alive, int people, Spawn spawn) {
        if (!on) {
            if (over()) {
                return false;
            }
            wait -= delta;
            if (wait > 0f) {
                return false;
            }
            begin(people);
            return true;
        }
        if (next == pending.size) {
            if (alive == 0) {
                on = false;
                wait = PAUSE_SECONDS;
            }
            return false;
        }
        wait -= delta;
        int n = Math.min(Math.min(GROUP, most - alive), pending.size - next);
        if (wait > 0f || n <= 0) {
            return false;
        }
        for (int slot = 0; slot < n; slot++) {
            spawn.spawn(pending.get(next++), gate, slot);
        }
        gate = (gate + 1) % gates;
        wait = between;
        return false;
    }

    private void begin(int people) {
        JsonValue w = waves.get(wave++);
        float factor = factor(people);
        most = Math.min(MOST_ALIVE, Math.round(mostForOne * factor));
        between = groupSeconds / factor;   // more people do not play longer
        pending.clear();
        next = 0;
        if (w.getBoolean("boss", false)) {
            pending.add(BOSS);
        }
        int[] counts = {Math.round(w.getInt("chasers") * factor), Math.round(w.getInt("shooters") * factor),
            Math.round(w.getInt("spreaders") * factor)};
        int total = counts[0] + counts[1] + counts[2];
        for (int i = 0; i < total; i++) {   // mixed evenly
            int kind = 0;
            float behind = Float.NEGATIVE_INFINITY;
            for (int k = 0; k < counts.length; k++) {
                float due = counts[k] * (i + 1f) / total - given(k);
                if (counts[k] > given(k) && due > behind) {
                    behind = due;
                    kind = k;
                }
            }
            pending.add(kind);
        }
        on = true;
        wait = 0f;
    }

    private int given(int kind) {
        int n = 0;
        for (int i = 0; i < pending.size; i++) {
            n += pending.get(i) == kind ? 1 : 0;
        }
        return n;
    }
}
