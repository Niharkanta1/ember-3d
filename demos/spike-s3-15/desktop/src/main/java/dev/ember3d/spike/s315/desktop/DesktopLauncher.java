package dev.ember3d.spike.s315.desktop;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.core.Log;
import dev.ember3d.spike.s315.SpikeDemo;
import dev.ember3d.desktop.CrashLog;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.desktop.DesktopLogging;
import dev.ember3d.desktop.DesktopWindow;
import dev.ember3d.desktop.StartupHelper;
import java.util.function.Consumer;
import java.util.function.Function;

/** Launches spike S3-15 on desktop (LWJGL3, OpenGL 3.3 core). */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    public static void main(String[] args) {
        launch(config -> { }, game -> game);
    }

    /**
     * Starts the demo. In a dev run {@code devSetup} may change the config (the dev launcher adds hot reload) and
     * {@code devWrap} may wrap the game (the dev launcher adds the dev tools).
     */
    static void launch(Consumer<EngineConfig> devSetup, Function<EmberGame, ApplicationListener> devWrap) {
        if (StartupHelper.startNewJvmIfRequired()) {
            return; // macOS needs -XstartOnFirstThread; also works around non-ASCII user paths on Windows.
        }
        SpikeDemo.shots = System.getProperty("spike.shots", "");
        SpikeDemo.run = System.getProperty("spike.run", SpikeDemo.run);
        SpikeDemo.budget = Float.parseFloat(System.getProperty("spike.budget", "2"));
        SpikeDemo.reach = Float.parseFloat(System.getProperty("spike.reach", "160"));
        SpikeDemo.seconds = Float.parseFloat(System.getProperty("spike.seconds", "30"));
        SpikeDemo.nativeBytes = () -> ((com.sun.management.OperatingSystemMXBean)
                java.lang.management.ManagementFactory.getOperatingSystemMXBean()).getCommittedVirtualMemorySize();
        SpikeDemo.allocatedBytes = () -> ((com.sun.management.ThreadMXBean)
                java.lang.management.ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
        boolean devMode = DesktopLogging.devModeFromSystemProperty();
        DesktopLogging.configure(devMode, SpikeDemo.NAME);
        String version = version();
        if (!devMode) {
            CrashLog.install(SpikeDemo.NAME, version);
        }
        Log.get("launcher").info("Ember3D Spike S3-15 " + version + (devMode ? " (dev mode)" : ""));
        try {
            EngineConfig config = SpikeDemo.config(devMode);
            if (devMode) {
                devSetup.accept(config);
            }
            Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
            window.setTitle("Ember3D Spike S3-15 " + version);
            DesktopWindow.setIcons(window);                // the app icon (F3-054)
            window.useVsync(false);
            window.setWindowedMode(1280, 720);
            DesktopGraphics.configure(window, config);   // GL 3.3 core, 24-bit depth, 8-bit stencil (F3-005)
            EmberGame game = new EmberGame(config);
            window.setWindowListener(DesktopWindow.focusListener(game));
            new Lwjgl3Application(devMode ? devWrap.apply(game) : game, window);
        } finally {
            Log.get("launcher").info("Exited");
            DesktopLogging.shutdown();
        }
    }

    /** The Gradle version written into the jar manifest, or "dev" when running from compiled classes. */
    private static String version() {
        String version = DesktopLauncher.class.getPackage().getImplementationVersion();
        return version != null ? version : "dev";
    }
}
