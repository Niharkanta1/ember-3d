package dev.ember3d.demo.arena;

import com.badlogic.gdx.utils.IntArray;

/**
 * The wave rules (F3-033), without the world: wave {@code n} has {@code 2 + n} chasers, {@code n / 2} shooters and
 * {@code (n - 1) / 2} spreaders. They come in groups of up to {@link #GROUP} at one gate, {@link #GROUP_SECONDS}
 * apart, gates taken in turn, never more than {@link #MAX_ALIVE} alive. The first wave starts {@link #FIRST_SECONDS}
 * after the start; the next one {@link #PAUSE_SECONDS} after the last enemy of a wave dies.
 */
final class Waves {

    /** Archetypes, in spawn order within a wave. */
    static final String[] ARCHETYPES = {"prefab.chaser", "prefab.shooter", "prefab.spreader"};
    static final int CHASER = 0;
    static final int SHOOTER = 1;
    static final int SPREADER = 2;
    static final int MAX_ALIVE = 24;
    static final int GROUP = 3;
    static final float GROUP_SECONDS = 0.6f;
    static final float FIRST_SECONDS = 3f;
    static final float PAUSE_SECONDS = 3f;

    /** Where the scene puts an enemy: an archetype index, a gate index and its place in the group. */
    interface Spawn {
        void spawn(int archetype, int gate, int slot);
    }

    private final int gates;
    private final IntArray pending = new IntArray();
    private int next;
    private int wave;
    private int gate;
    private float wait = FIRST_SECONDS;
    private int alive;

    Waves(int gates) {
        if (gates < 1) {
            throw new IllegalArgumentException("gates must be > 0");
        }
        this.gates = gates;
    }

    static int chasers(int wave) {
        return 2 + wave;
    }

    static int shooters(int wave) {
        return wave / 2;
    }

    static int spreaders(int wave) {
        return (wave - 1) / 2;
    }

    /** Advances by the game's delta with this many enemies alive, spawning through {@code spawn}. */
    void update(float delta, int aliveNow, Spawn spawn) {
        alive = aliveNow;
        if (next < pending.size) {
            wait -= delta;
            if (wait > 0f || alive >= MAX_ALIVE) {
                return;
            }
            int n = Math.min(GROUP, Math.min(MAX_ALIVE - alive, pending.size - next));
            for (int slot = 0; slot < n; slot++) {
                spawn.spawn(pending.get(next++), gate, slot);
            }
            alive += n;
            gate = (gate + 1) % gates;
            wait = next < pending.size ? GROUP_SECONDS : PAUSE_SECONDS;
            return;
        }
        if (alive > 0) {
            wait = PAUSE_SECONDS;   // the pause starts when the last one dies
            return;
        }
        wait -= delta;
        if (wait <= 0f) {
            start(wave + 1);
        }
    }

    private void start(int number) {
        wave = number;
        pending.clear();
        next = 0;
        add(CHASER, chasers(number));
        add(SHOOTER, shooters(number));
        add(SPREADER, spreaders(number));
        wait = 0f;
    }

    private void add(int archetype, int count) {
        for (int i = 0; i < count; i++) {
            pending.add(archetype);
        }
    }

    /** The current wave, 0 before the first. */
    int wave() {
        return wave;
    }

    /** Enemies of this wave still to spawn or alive. */
    int left() {
        return pending.size - next + alive;
    }

    /** Seconds until the next wave starts, or 0 while one is on. */
    float untilNext() {
        return next < pending.size || alive > 0 ? 0f : Math.max(0f, wait);
    }
}
