package dev.ember3d.demo.strategy.desktop;

import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import java.nio.file.Path;

/**
 * Dev launcher ({@code gradlew :demos:demo-strategy:desktop:run}): the desktop launcher plus hot reload and the dev
 * tools (F3-006, F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (set by Gradle's
 * {@code run} task) and watches it. Not part of release builds.
 */
public final class DevLauncher {

    private DevLauncher() {
    }

    public static void main(String[] args) {
        DesktopLauncher.launch(config -> {
            String dir = System.getProperty("ember.assetsDir");
            if (dir != null && !dir.isBlank()) {
                config.assetsDir = dir;
                config.assetWatcher = DevTools.watch(new DirectoryWatcher(Path.of(dir)));
            }
        }, game -> Shots.wrap(DevTools.wrap(game)));
    }
}
