package dev.ember3d.demo.physics.desktop;

import dev.ember3d.demo.physics.PhysicsDemo;
import dev.ember3d.devtools.DevTools;
import dev.ember3d.devtools.DirectoryWatcher;
import dev.ember3d.devtools.EditorOptions;
import java.nio.file.Path;

/**
 * Dev launcher ({@code gradlew :demos:demo-physics:desktop:run}): the desktop launcher plus hot reload and the dev
 * tools (F3-006, F1). Reads the assets from the folder in the {@code ember.assetsDir} system property (set by the Gradle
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
        }, game -> {
            EditorOptions editor = new EditorOptions();
            editor.mapScene = PhysicsDemo::mapScene;   // F5 in the editor plays the map (F3-062)
            return DevTools.wrap(game, editor);
        });
    }
}
