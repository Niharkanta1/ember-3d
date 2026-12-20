package dev.ember3d.spike.s304;

import java.util.Arrays;
import java.util.function.Consumer;

/**
 * The whole spike in order: {@link Bench}'s steps, then three crowd runs (24 and 50 agents with medium avoidance, 50
 * with low), one call a frame. Frame times are measured by the caller and reported with each crowd run.
 */
final class Runs {

    private final Consumer<String> report;
    private final Bench bench;
    private CrowdRun crowd;
    private int crowds;
    private final double[] frames = new double[60 * 60 + 1];
    private int frameCount;

    Runs(Consumer<String> report) {
        this.report = report;
        bench = new Bench(report);
    }

    boolean done() {
        return bench.done() && crowds == 3 && crowd == null;
    }

    /** One frame's work; {@code frameMillis} is the time since the last frame. */
    void frame(double frameMillis) {
        if (!bench.done()) {
            bench.step();
            return;
        }
        if (crowd == null) {
            crowd = switch (crowds) {
                case 0 -> new CrowdRun("medium avoidance", bench.mesh, 24, 1, 60f, report);
                case 1 -> new CrowdRun("medium avoidance", bench.mesh, 50, 1, 60f, report);
                default -> new CrowdRun("low avoidance", bench.mesh, 50, 0, 30f, report);
            };
            frameCount = -1;   // the frame that made the crowd is not counted
            return;
        }
        if (frameCount >= 0 && frameCount < frames.length) {
            frames[frameCount] = frameMillis;
        }
        frameCount++;
        crowd.step();
        if (crowd.done()) {
            double[] measured = Arrays.copyOf(frames, Math.min(frameCount, frames.length));
            int over = 0;
            for (double f : measured) {
                if (f > 20.0) {
                    over++;
                }
            }
            report.accept(String.format("   frames during it: %s ms, %.1f%% over 20 ms", Bench.stats(measured),
                    over * 100f / Math.max(1, measured.length)));
            crowd = null;
            crowds++;
            if (done()) {
                report.accept("Done.");
            }
        }
    }

    CrowdRun crowd() {
        return crowd;
    }
}
