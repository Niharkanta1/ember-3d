package dev.ember3d.demo.fpshd;

/** When the program began, for the time that loading takes. */
public final class FpsHdStart {

    static long NANOS = System.nanoTime();

    private FpsHdStart() {
    }

    /** Called first by a launcher. */
    public static void now() {
        NANOS = System.nanoTime();
    }
}
