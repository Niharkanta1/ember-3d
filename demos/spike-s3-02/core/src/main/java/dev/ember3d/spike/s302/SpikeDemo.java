package dev.ember3d.spike.s302;

import dev.ember3d.app.EngineConfig;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/** Spike S3-02's setup (throwaway), shared by the desktop and Android launchers. */
public final class SpikeDemo {

    /** The name used for log files and the app-data folder. */
    public static final String NAME = "spike-s3-02";

    private SpikeDemo() {
    }

    /** Run only the test of contact callbacks from worker threads, which may crash. */
    public static boolean threadedContacts = Boolean.getBoolean("s302.threadedContacts");

    /** Native memory in use, set by the launchers. */
    public static LongSupplier nativeBytes = () -> 0L;

    /** Java memory allocated so far by the process or thread, set by the launchers. */
    public static LongSupplier allocatedBytes = () -> 0L;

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
