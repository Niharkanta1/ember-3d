package dev.ember3d.testing;

/**
 * A stopwatch for tests with the tag {@code timing} (F3-175): the best of several batches, since whatever else the
 * computer does only ever makes a batch slower.
 */
public final class Timing {

    private Timing() {
    }

    /**
     * Milliseconds for one call, in the best of {@code batches} batches of {@code calls} calls. One more batch goes
     * before them to warm up.
     */
    public static double best(int batches, int calls, Runnable work) {
        if (batches < 1 || calls < 1) {
            throw new IllegalArgumentException("Timing needs a batch and a call at least, not " + batches + " batches of "
                    + calls);
        }
        long best = Long.MAX_VALUE;
        for (int batch = 0; batch <= batches; batch++) {
            long start = System.nanoTime();
            for (int i = 0; i < calls; i++) {
                work.run();
            }
            long took = System.nanoTime() - start;
            if (batch > 0) {
                best = Math.min(best, took);
            }
        }
        return best / 1e6 / calls;
    }
}
