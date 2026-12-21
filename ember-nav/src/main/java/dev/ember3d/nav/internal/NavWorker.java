package dev.ember3d.nav.internal;

import java.util.ArrayDeque;

/**
 * The nav worker: one daemon thread that builds tiles in the order they are asked for (CODING_GUIDELINES.md, Android
 * safety). It touches only the inputs handed to it: no GL, no entities, no logging.
 */
public final class NavWorker {

    /** A finished request; {@code tile} is null when nothing there can be walked or the build failed. */
    public record Result(BuiltTile tile, int tileX, int tileZ, int requestId, Throwable error) {
    }

    private record Job(InputData input, int tileX, int tileZ, int requestId) {
    }

    private final TileBuild build;
    /** Guards everything below. */
    private final Object lock = new Object();
    private final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private final ArrayDeque<Result> results = new ArrayDeque<>();
    private int pending;
    private boolean stopped;

    public NavWorker(TileBuild build) {
        this.build = build;
        Thread thread = new Thread(this::run, "ember-nav");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY + 1);   // the frame comes first on a phone with few free cores
        thread.start();
    }

    public void request(InputData input, int tileX, int tileZ, int requestId) {
        synchronized (lock) {
            jobs.add(new Job(input, tileX, tileZ, requestId));
            pending++;
            lock.notifyAll();
        }
    }

    /** The oldest finished request, or null. */
    public Result poll() {
        synchronized (lock) {
            Result result = results.poll();
            if (result != null) {
                pending--;
            }
            return result;
        }
    }

    /** Requests not polled yet. */
    public int pending() {
        synchronized (lock) {
            return pending;
        }
    }

    /** Drops what waits. A tile under way is finished first and then dropped; this does not wait for it. */
    public void stop() {
        synchronized (lock) {
            stopped = true;
            jobs.clear();
            results.clear();
            pending = 0;
            lock.notifyAll();
        }
    }

    private void run() {
        while (true) {
            Job job;
            synchronized (lock) {
                while (jobs.isEmpty() && !stopped) {
                    try {
                        lock.wait();
                    } catch (InterruptedException e) {
                        return;   // nobody here interrupts it: the process is ending
                    }
                }
                if (stopped) {
                    return;
                }
                job = jobs.remove();
            }
            Result result = build(job);
            synchronized (lock) {
                if (!stopped) {
                    results.add(result);
                }
            }
        }
    }

    /** Whatever goes wrong goes back with the tile, or its request would wait for ever. */
    private Result build(Job job) {
        BuiltTile tile = null;
        Throwable error = null;
        try {
            tile = build.tile(job.input, job.tileX, job.tileZ);
        } catch (RuntimeException | Error e) {
            error = e;
        }
        return new Result(tile, job.tileX, job.tileZ, job.requestId, error);
    }
}
