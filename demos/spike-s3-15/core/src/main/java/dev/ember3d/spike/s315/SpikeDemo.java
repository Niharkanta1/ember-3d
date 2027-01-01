package dev.ember3d.spike.s315;

import dev.ember3d.app.EngineConfig;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Spike S3-15's setup (throwaway), shared by the desktop and Android launchers. */
public final class SpikeDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "spike-s3-15";

    private SpikeDemo() {
    }

    /** Memory of the process, set by the launchers: resident on Android, committed on desktop. */
    public static LongSupplier nativeBytes = () -> 0L;

    /** Java memory allocated so far by the process or thread, set by the launchers. */
    public static LongSupplier allocatedBytes = () -> 0L;

    /** CPU time of the calling thread in nanoseconds, set by the launchers. */
    public static LongSupplier cpuNanos = System::nanoTime;

    /** What to measure: read, drive-LAND-PIECE[-FAR][-bare], far-LAND-SPACING, memory-LAND-PIECE or tremble. */
    public static String run = "drive-1024-128";
    public static float seconds = 30f;
    /** An absolute folder for pictures, or empty. */
    public static String shots = "";
    /** Where the made lands are kept. */
    public static java.io.File folder = new java.io.File("build/spike-s3-15");
    /** Milliseconds a frame for making pieces. */
    public static float budget = 3f;
    /** Metres round the player in which every piece is loaded. */
    public static float reach = 160f;

    /** Where the results also go, one line per call; set on Android, where logcat may hide them. */
    public static Consumer<String> out = line -> { };

    /** The configuration both launchers use; {@code devMode} shows the debug overlay at start. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.16f, 0.18f, 0.22f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new SpikeComponents();
        config.defaultShader = "ember.toon";
        config.firstScene = SpikeScene::new;
        return config;
    }
}
