package dev.ember3d.demo.coop;

import java.util.Arrays;
import java.util.Locale;

/** The time from frame to frame over a while, after a moment to settle. */
final class FrameTimes {

    private static final long SETTLE = 3_000_000_000L;
    private static final float LONG_MILLIS = 20f;

    private final float[] millis = new float[60 * 60 * 4];
    private final long lasts;
    private final long start = System.nanoTime();
    private final float[] work = new float[millis.length];
    private int count;
    private long before;

    FrameTimes(float seconds) {
        lasts = (long) (seconds * 1e9);
    }

    /** Each frame; true when there are enough. */
    boolean add(float workMillis) {
        long now = System.nanoTime();
        if (now - start > SETTLE && before != 0L && count < millis.length) {
            work[count] = workMillis;
            millis[count++] = (now - before) / 1e6f;
        }
        before = now;
        return now - start > SETTLE + lasts || count == millis.length;
    }

    /** From when to when, on the system's clock, which a phone's display uses for its pictures too. */
    String window(String what) {
        return "window " + what + " " + (start + SETTLE) + " " + before;
    }

    String line(String what) {
        Arrays.sort(millis, 0, count);
        Arrays.sort(work, 0, count);
        int missed = 0;
        for (int i = 0; i < count; i++) {
            missed += Math.max(0, Math.round(millis[i] * 60f / 1000f) - 1);
        }
        int late = 0;
        while (late < count && millis[count - 1 - late] > LONG_MILLIS) {
            late++;
        }
        return String.format(Locale.ROOT, "%s: median %.1f ms, 99%% below %.1f ms, longest %.1f ms, %.2f%% over 20 ms "
                + "(%d frames, %d of 60 Hz missed; own work: median %.1f ms, 99%% below %.1f ms)", what,
                millis[count / 2], millis[Math.min(count - 1, count * 99 / 100)],
                millis[count - 1], late * 100f / count, count, missed, work[count / 2],
                work[Math.min(count - 1, count * 99 / 100)]);
    }
}
