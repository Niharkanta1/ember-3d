package dev.ember3d.spike.s304.desktop;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.core.Log;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.desktop.DesktopLogging;
import dev.ember3d.desktop.DesktopWindow;
import dev.ember3d.desktop.StartupHelper;
import dev.ember3d.spike.s304.Headless;
import dev.ember3d.spike.s304.SpikeDemo;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.Function;

/** Launches spike S3-04 on desktop: {@code --headless} runs it without a window, at full speed. */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    public static void main(String[] args) {
        if (Arrays.asList(args).contains("--headless")) {
            measures();
            Headless.run(System.out::println);
            return;
        }
        launch(config -> { }, game -> game);
    }

    private static void measures() {
        SpikeDemo.allocatedBytes = () -> ((com.sun.management.ThreadMXBean)
                ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes();
        SpikeDemo.gcCount = () -> ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(GarbageCollectorMXBean::getCollectionCount).sum();
        SpikeDemo.gcMillis = () -> ManagementFactory.getGarbageCollectorMXBeans().stream()
                .mapToLong(GarbageCollectorMXBean::getCollectionTime).sum();
    }

    static void launch(Consumer<EngineConfig> devSetup, Function<EmberGame, ApplicationListener> devWrap) {
        if (StartupHelper.startNewJvmIfRequired()) {
            return;
        }
        measures();
        boolean devMode = DesktopLogging.devModeFromSystemProperty();
        DesktopLogging.configure(devMode, SpikeDemo.NAME);
        try {
            EngineConfig config = SpikeDemo.config(devMode);
            if (devMode) {
                devSetup.accept(config);
            }
            Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
            window.setTitle("Ember3D Spike S3-04");
            DesktopWindow.setIcons(window);
            window.useVsync(true);
            window.setForegroundFPS(Lwjgl3ApplicationConfiguration.getDisplayMode().refreshRate + 1);
            window.setWindowedMode(1280, 720);
            DesktopGraphics.configure(window, config);
            EmberGame game = new EmberGame(config);
            window.setWindowListener(DesktopWindow.focusListener(game));
            new Lwjgl3Application(devMode ? devWrap.apply(game) : game, window);
        } finally {
            Log.get("launcher").info("Exited");
            DesktopLogging.shutdown();
        }
    }
}
