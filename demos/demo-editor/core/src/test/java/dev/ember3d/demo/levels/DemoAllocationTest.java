package dev.ember3d.demo.levels;

import static org.assertj.core.api.Assertions.assertThat;

import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A running level makes no garbage but in the library's path searches (F3-117, EQ-07). */
class DemoAllocationTest extends PlayedLevel {

    DemoAllocationTest() throws Exception {
    }

    @ParameterizedTest
    @ValueSource(strings = {LevelsDemo.HOUSE, LevelsDemo.CRYPT, LevelsDemo.VALLEY})
    void guardsWalkingAllocateLittle(String level) throws InterruptedException {
        begin(level, null);
        play.makePeace();
        for (int i = 0; i < 1200; i++) {   // warm: caches, pools, the JIT
            step();
        }
        ThreadMXBean threads = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        long[] bytes = new long[600];
        for (int i = 0; i < bytes.length; i++) {
            long before = threads.getThreadAllocatedBytes(id);
            step();
            bytes[i] = threads.getThreadAllocatedBytes(id) - before;
        }
        assertThat(Arrays.stream(bytes).average().orElse(0)).as("bytes a frame, with the guards' path searches")
                .isLessThan(8192.0);
        Arrays.sort(bytes);
        assertThat(bytes[bytes.length / 2]).as("bytes of an ordinary frame").isLessThan(64L);
    }
}
