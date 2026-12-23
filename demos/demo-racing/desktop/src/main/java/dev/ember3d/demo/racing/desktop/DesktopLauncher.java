package dev.ember3d.demo.racing.desktop;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import dev.ember3d.app.EmberGame;
import dev.ember3d.app.EngineConfig;
import dev.ember3d.core.Log;
import dev.ember3d.demo.racing.RacingDemo;
import dev.ember3d.desktop.CrashLog;
import dev.ember3d.desktop.DesktopGraphics;
import dev.ember3d.desktop.DesktopLogging;
import dev.ember3d.desktop.DesktopWindow;
import dev.ember3d.desktop.StartupHelper;
import java.util.function.Consumer;
import java.util.function.Function;

/** Launches the racing demo on desktop (LWJGL3, OpenGL 3.3 core; F3-142). */
public final class DesktopLauncher {

    private DesktopLauncher() {
    }

    /** {@code --run harbour|pass|crowd}: a script plays, and the log has the frame times. */
    public static void main(String[] args) {
        if (args.length == 2 && args[0].equals("--run")) {
            RacingDemo.run = args[1];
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
        DesktopLogging.configure(devMode, RacingDemo.NAME);
        String version = version();
        if (!devMode) {
            CrashLog.install(RacingDemo.NAME, version);
        }
        Log.get("launcher").info("Ember3D Racing Demo " + version + (devMode ? " (dev mode)" : ""));
        RacingDemo.run = RacingDemo.run != null ? RacingDemo.run : System.getProperty("run");
        RacingDemo.out = Log.get("budgets")::info;
        try {
            EngineConfig config = RacingDemo.config(devMode);
            if (devMode) {
                devSetup.accept(config);
            }
            Lwjgl3ApplicationConfiguration window = new Lwjgl3ApplicationConfiguration();
            window.setTitle("Ember3D Racing Demo " + version);
            DesktopWindow.setIcons(window);                // the app icon (F3-054)
            window.useVsync(true);
            window.setForegroundFPS(Lwjgl3ApplicationConfiguration.getDisplayMode().refreshRate + 1);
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
