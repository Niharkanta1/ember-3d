package dev.ember3d.demo.fpshd.desktop;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.core.Log;
import dev.ember3d.demo.shooter.GpuTimes;
import dev.ember3d.demo.fpshd.FpsHdDemo;
import dev.ember3d.demo.fpshd.FpsHdStart;
import dev.ember3d.desktop.CrashLog;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.desktop.DesktopLogging;
import dev.ember3d.desktop.DesktopWindow;
import dev.ember3d.desktop.StartupHelper;
import dev.ember3d.render.GraphicsLevel;
import java.util.function.Consumer;
import java.util.function.Function;

/** Launches the semirealistic first-person demo on desktop (LWJGL3, OpenGL 3.3 core; F3-165). */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    /** {@code --run range|fight|walk}: a script plays, and the log has the frame times. */
    public static void main(String[] args) {
        FpsHdStart.now();
        if (args.length == 2 && args[0].equals("--run")) {
            FpsHdDemo.run = args[1];
        }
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
        boolean devMode = DesktopLogging.devModeFromSystemProperty();
        DesktopLogging.configure(devMode, FpsHdDemo.NAME);
        String version = version();
        if (!devMode) {
            CrashLog.install(FpsHdDemo.NAME, version);
        }
        Log.get("launcher").info("Ember3D First-Person Demo HD " + version + (devMode ? " (dev mode)" : ""));
        FpsHdDemo.run = FpsHdDemo.run != null ? FpsHdDemo.run : System.getProperty("run");
        FpsHdDemo.out = Log.get("budgets")::info;
        try {
            EngineConfig config = FpsHdDemo.config(devMode);
            if (devMode) {
                devSetup.accept(config);
            }
            Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
            window.setTitle("Ember3D First-Person Demo HD " + version);
            DesktopWindow.setIcons(window);                // the app icon (F3-054)
            window.useVsync(FpsHdDemo.run == null);   // a run measures how long a frame takes
            window.setForegroundFPS(FpsHdDemo.run != null ? 0
                    : Lwjgl3ApplicationConfiguration.getDisplayMode().refreshRate + 1);
            String[] size = System.getProperty("size", "1600x900").split("x");
            window.setWindowedMode(Integer.parseInt(size[0]), Integer.parseInt(size[1]));
            window.setDecorated(FpsHdDemo.run == null);
            String level = System.getProperty("level");
            if (level != null) {
                config.graphicsLevel = GraphicsLevel.valueOf(level);
            }
            DesktopGraphics.configure(window, config);   // GL 3.3 core, 24-bit depth, 8-bit stencil (F3-005)
            EmberGame game = new EmberGame(config);
            window.setWindowListener(DesktopWindow.focusListener(game));
            ApplicationListener shown = devMode ? devWrap.apply(game) : game;
            if (FpsHdDemo.run != null) {
                FpsHdDemo.gpu = new GpuTimes(shown);
                shown = FpsHdDemo.gpu;
            }
            new Lwjgl3Application(shown, window);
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
