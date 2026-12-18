package dev.ember3d.demo.ground;

import com.badlogic.gdx.utils.FloatArray;
import java.util.Arrays;
import java.util.Locale;

/**
 * The measured run of F3-078 (criterion 5): {@value #ROUNDS} rounds, each from the camp 20 areas' length along +X at
 * {@value #SPEED} m/s, while the streamer makes the areas ahead. Records every build step's time, and per frame how
 * long streaming took and how long the frame was, apart for frames with and without a step.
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
    private final FloatArray streamWith = new FloatArray();
    private final FloatArray framesWith = new FloatArray();
    private final FloatArray framesWithout = new FloatArray();
    /** The step kinds of {@code GroundBuilder}, in order, with each kind's worst time this round. */
    private static final String[] KINDS = {"heights", "mesh", "upload", "collision", "entity"};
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
     * Ends a frame of {@code frameMillis} in which streaming took {@code streamMillis}, then moves on by
     * {@code delta} seconds. Returns true when the round is over; the round's line is in {@link #report()}.
     */
    boolean frame(float delta, float frameMillis, float streamMillis) {
        if (travelled >= SETTLE * SPEED) {
            if (frameSteps > 0) {
                framesWith.add(frameMillis);
                streamWith.add(streamMillis);
            } else {
                framesWithout.add(frameMillis);
            }
        }
        frameSteps = 0;
        travelled += SPEED * delta;
        if (travelled < LENGTH) {
            return false;
        }
        StringBuilder kinds = new StringBuilder();
        for (int k = 0; k < KINDS.length; k++) {
            overallWorst = Math.max(overallWorst, worst[k]);
            kinds.append(k == 0 ? "" : ", ").append(KINDS[k]).append(String.format(Locale.ROOT, " %.2f", worst[k]));
        }
        report.append(String.format(Locale.ROOT, "Round %d: %d areas, %d steps, %d over 2 ms; worst ms: %s%n"
                        + "  median frame %.1f ms with steps, %.1f without; streaming in frames with steps: median %.2f,"
                        + " 90%% %.2f%n",
                round + 1, areas, steps.size, over(steps, 2f), kinds, median(framesWith), median(framesWithout),
                median(streamWith), percentile(streamWith, 90)));
        round++;
        travelled = 0f;
        steps.clear();
        streamWith.clear();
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
