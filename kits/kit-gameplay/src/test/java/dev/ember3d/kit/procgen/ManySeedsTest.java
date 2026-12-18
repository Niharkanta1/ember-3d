package dev.ember3d.kit.procgen;

import static org.assertj.core.api.Assertions.assertThat;

import com.badlogic.gdx.utils.Array;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Scattering over 1,000 world seeds of 12 areas each, as the builder does it (F3-079 criterion 3). */
class ManySeedsTest {

    static final int SEEDS = 1000;
    static final int AREAS = 12;

    @Test
    void everyAreaPassesItsChecksWithinEightAttemptsAndFewNeedASecond() {
        Themes themes = TestGround.themes();
        ScatterRules rules = TestScatter.forest();
        AtomicInteger areas = new AtomicInteger();
        AtomicInteger retried = new AtomicInteger();
        AtomicInteger worst = new AtomicInteger();
        ConcurrentLinkedQueue<String> failures = new ConcurrentLinkedQueue<>();
        IntStream.range(0, SEEDS).parallel().forEach(i -> {
            long seed = 1000L + i;
            GroundRule rule = new GroundRule(seed, themes);
            SectorLayout layout = TestGround.generator().generate(seed, 0, 0);   // a generator is single-threaded
            Scatterer scatterer = new Scatterer(TestScatter.FOOTPRINTS);
            AreaChecks checks = new AreaChecks();
            CheckReport report = new CheckReport();
            Array<Scattered> out = new Array<>();
            for (int r = 0; r < Math.min(AREAS, layout.roomCount()); r++) {
                AreaGround a = TestScatter.area(rule, layout, r);
                if (checks.checkGround(a, report) != AreaChecks.Failure.NONE) {
                    failures.add("seed " + seed + ", " + a.plan().name() + ": the bare ground: " + report);
                    continue;
                }
                int attempt = TestScatter.scatter(scatterer, checks, report, seed, a, rules, out);
                areas.incrementAndGet();
                worst.accumulateAndGet(attempt, Math::max);
                if (attempt > 0) {
                    retried.incrementAndGet();
                }
                if (attempt > GroundBuilder.MAX_ATTEMPT) {
                    failures.add("seed " + seed + ", " + a.plan().name() + ": " + report);
                }
            }
        });
        System.out.println("ManySeedsTest: " + areas + " areas, " + retried + " needed a second attempt, the most "
                + worst);
        assertThat(failures).isEmpty();
        assertThat(areas.get()).isGreaterThanOrEqualTo(SEEDS * 9);
        assertThat(retried.get()).as("areas needing a second attempt").isLessThanOrEqualTo(areas.get() / 20);
    }
}
