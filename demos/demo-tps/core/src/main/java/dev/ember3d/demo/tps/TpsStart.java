package dev.ember3d.demo.tps;

/** When the program began, for the time that loading takes. */
public final class TpsStart {

    static long NANOS = System.nanoTime();

    private TpsStart() {
    }

    /** Called first by a launcher. */
    public static void now() {
        NANOS = System.nanoTime();
    }
}
