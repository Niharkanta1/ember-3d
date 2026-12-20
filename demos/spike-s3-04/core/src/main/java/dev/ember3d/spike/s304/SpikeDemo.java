package dev.ember3d.spike.s304;

import dev.ember3d.app.EngineConfig;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Spike S3-04's setup (throwaway), shared by the desktop and Android launchers. */
public final class SpikeDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "spike-s3-04";

    private SpikeDemo() {
    }

    /** Java memory allocated so far by the calling thread (desktop) or process (Android), set by the launchers. */
    public static LongSupplier allocatedBytes = () -> 0L;

    /** Memory of the process, set by the launchers (unused here, kept for the shared launcher code). */
    public static LongSupplier nativeBytes = () -> 0L;

    /** Garbage collections so far, and their time, set by the launchers. */
    public static LongSupplier gcCount = () -> 0L;
    public static LongSupplier gcMillis = () -> 0L;
    /** Time of collections that stopped the app's threads (Android only), milliseconds. */
    public static LongSupplier blockingGcMillis = () -> 0L;

    /** The device, for the results. */
    public static String device = System.getProperty("os.name") + ", Java " + System.getProperty("java.version");

    /** Where the results also go, one line per call; set on Android, where logcat may hide them. */
    public static Consumer<String> out = line -> { };

    /** The configuration both launchers use. */
    public static EngineConfig config(boolean devMode) {
        EngineConfig config = new EngineConfig();
        config.devMode = devMode;
        config.backgroundColor.set(0.16f, 0.18f, 0.22f, 1f);
        config.debugOverlayVisibleAtStart = devMode;
        config.components = new SpikeComponents();
        config.firstScene = SpikeScene::new;
        return config;
    }
}
