package dev.ember3d.testing;

/**
 * The engine's threads in tests (F3-175). A test plays a second of a game in some milliseconds, and other tests keep the
 * computer busy: a worker of low priority, which has the rest of each frame in a real game, may then come to nothing.
 */
public final class Workers {

    private Workers() {
    }

    /** Lets the workers that build navmeshes go before everything else. Call it when they are there. */
    public static void first() {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if (thread.getName().equals("ember-nav")) {
                thread.setPriority(Thread.MAX_PRIORITY);
            }
        }
    }
}
