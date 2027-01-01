package dev.ember3d.testing;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;

/** Measures what work leaves to the garbage collector (F3-175). */
public final class Garbage {

    private Garbage() {
    }

    /**
     * The bytes this thread allocates in the batch with the fewest. The JVM charges the thread some hundred bytes now
     * and then when it swaps compiled code; what the work itself allocates is in every batch.
     *
     * <pre>{@code
     * assertThat(Garbage.fewest(4, 1_000, this::step)).as("bytes in 1,000 steps").isZero();
     * }</pre>
     */
    public static long fewest(int batches, int calls, Runnable work) {
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long fewest = Long.MAX_VALUE;
        for (int batch = 0; batch < batches; batch++) {
            long before = threads.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < calls; i++) {
                work.run();
            }
            fewest = Math.min(fewest, threads.getCurrentThreadAllocatedBytes() - before);
        }
        return fewest;
    }
}
