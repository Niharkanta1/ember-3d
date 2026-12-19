package dev.ember3d.demo.ground;

import com.badlogic.gdx.utils.FloatArray;
import java.util.Arrays;
import java.util.Locale;

/**
 * The measured run of F3-078 and F3-079 (criterion 5 of both): {@value #ROUNDS} rounds, each from the camp 20 areas'
 * length along +X at {@value #SPEED} m/s, while the streamer makes the areas ahead. Records every build step's time, and how long each
 * frame was, apart for frames with and without a step.
 */
final class GroundRun {

    static final int ROUNDS = 3;
    static final float SPEED = 8f;
    static final float LENGTH = 20 * 32f;
    /** The first frames of a round are not counted: the camera settles. */
    private static final float SETTLE = 1f;

    final float startX;
    final float startZ;
    private int round;
    private float travelled;
    private int frameSteps;
    private final FloatArray steps = new FloatArray();
    private final FloatArray framesWith = new FloatArray();
    private final FloatArray framesWithout = new FloatArray();
    /** The step kinds of {@code GroundBuilder}, in order, with each kind's worst time this round. */
    private static final String[] KINDS = {"heights", "cover", "mesh", "upload", "collision", "fields", "ground check",
        "plan", "check", "spawn", "grass", "trees", "entity"};
    /** The first of the scatter and cover kinds, reported on the round's second line. */
    private static final int SCATTER = 5;
    private final float[] worst = new float[KINDS.length];
    private int areas;
    private final StringBuilder report = new StringBuilder();
    private float overallWorst;

    GroundRun(float startX, float startZ) {
        this.startX = startX;
        this.startZ = startZ;
    }

    /** A build step finished. */
    void stepped(String name, long nanos) {
        float ms = nanos / 1e6f;
        if (travelled < SETTLE * SPEED) {
            return;
        }
        steps.add(ms);
        frameSteps++;
        if ("entity".equals(name)) {
            areas++;
        }
        for (int k = 0; k < KINDS.length; k++) {
            if (KINDS[k].equals(name)) {
                worst[k] = Math.max(worst[k], ms);
            }
        }
    }

    /** Where the run is now. */
    float x() {
        return startX + travelled;
    }

    int round() {
        return round;
    }

    boolean finished() {
        return round >= ROUNDS;
    }

    /**
     * Ends a frame of {@code frameMillis}, then moves on by {@code delta} seconds. Returns true when the round is over; the round's line is in {@link #report()}.
     */
    boolean frame(float delta, float frameMillis) {
        if (travelled >= SETTLE * SPEED) {
            if (frameSteps > 0) {
                framesWith.add(frameMillis);
            } else {
                framesWithout.add(frameMillis);
            }
        }
        frameSteps = 0;
        travelled += SPEED * delta;
        if (travelled < LENGTH) {
            return false;
        }
        StringBuilder ground = new StringBuilder();
        StringBuilder scatter = new StringBuilder();
        for (int k = 0; k < KINDS.length; k++) {
            overallWorst = Math.max(overallWorst, worst[k]);
            StringBuilder line = k >= SCATTER && k < KINDS.length - 1 ? scatter : ground;
            line.append(line.length() == 0 ? "" : ", ").append(KINDS[k].replace("ground check", "walk"))
                    .append(String.format(Locale.ROOT, " %.2f", worst[k]));
        }
        report.append(String.format(Locale.ROOT, "Round %d: %d areas, %d steps, %d > 2 ms | worst: %s%n"
                        + "  %s | median frame %.1f ms with steps, %.1f without%n",
                round + 1, areas, steps.size, over(steps, 2f), ground, scatter, median(framesWith),
                median(framesWithout)));
        round++;
        travelled = 0f;
        steps.clear();
        framesWith.clear();
        framesWithout.clear();
        Arrays.fill(worst, 0f);
        areas = 0;
        return true;
    }

    /** Every finished round's line, and the worst step of all once the run is over. */
    String report() {
        return finished() ? report + String.format(Locale.ROOT, "Worst step of the run: %.2f ms", overallWorst)
                : report.toString();
    }

    private static int over(FloatArray values, float limit) {
        int n = 0;
        for (int i = 0; i < values.size; i++) {
            n += values.get(i) > limit ? 1 : 0;
        }
        return n;
    }

    private static float median(FloatArray values) {
        return percentile(values, 50);
    }

    private static float percentile(FloatArray values, int percent) {
        if (values.size == 0) {
            return Float.NaN;
        }
        float[] sorted = Arrays.copyOf(values.items, values.size);
        Arrays.sort(sorted);
        return sorted[(sorted.length - 1) * percent / 100];
    }
}
