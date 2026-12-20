package dev.ember3d.spike.s304;

import java.util.function.Consumer;

/** Runs the whole spike without a window, frames as fast as the work allows (desktop numbers only). */
public final class Headless {

    private Headless() {
    }

    public static void run(Consumer<String> report) {
        Runs runs = new Runs(report);
        long last = System.nanoTime();
        while (!runs.done()) {
            long now = System.nanoTime();
            runs.frame((now - last) / 1e6);
            last = now;
        }
    }
}
